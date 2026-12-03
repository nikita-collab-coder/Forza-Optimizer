package dev.optimized.mod.nvidium;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import dev.optimized.mod.mixin.client.FrontendGpuDeviceAccessor;
import dev.optimized.mod.mixin.client.FrontendRenderPassAccessor;
import dev.optimized.mod.mixin.client.VulkanRenderPassAccessor;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.vulkan.EXTMeshShader;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import org.lwjgl.vulkan.VkPipelineColorBlendStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDepthStencilStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDynamicStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineMultisampleStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRasterizationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRenderingCreateInfoKHR;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo;
import org.lwjgl.vulkan.VkPushConstantRange;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

/**
 * Feature {@code nvidium} (experimental, idea from Nvidium, own implementation on {@code VK_EXT_mesh_shader}): draws
 * the opaque and cutout terrain layers with task and mesh shaders instead of the vertex pipeline. The input is
 * exactly what vanilla's indirect draw consumes — the chunk vertex buffers, the per-section info buffer and the draw
 * commands (already reduced to the visible facings by {@code face_culling}) — read as storage buffers; the shading is
 * vanilla's terrain shader. Each task workgroup takes one draw command and spawns one mesh workgroup per 32 quads.
 */
public final class NvidiumRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final int STAGES = EXTMeshShader.VK_SHADER_STAGE_TASK_BIT_EXT | EXTMeshShader.VK_SHADER_STAGE_MESH_BIT_EXT
            | VK12.VK_SHADER_STAGE_FRAGMENT_BIT;
    private static final int BINDINGS = 9;
    private static final int PUSH_CONSTANTS_SIZE = 12;

    private static @Nullable NvidiumRenderer instance;

    private final VulkanDevice device;
    private final long descriptorSetLayout;
    private final long pipelineLayout;
    private final long solidPipeline;
    private final long cutoutPipeline;
    private boolean loggedFirstFrame;

    private NvidiumRenderer(VulkanDevice device) {
        this.device = device;
        this.descriptorSetLayout = this.createDescriptorSetLayout();
        this.pipelineLayout = this.createPipelineLayout();
        this.solidPipeline = this.createPipeline(null);
        this.cutoutPipeline = this.createPipeline("0.5");
        LOGGER.info("Nvidium mesh shader terrain pipelines created");
    }

    /** Render thread only. */
    public static NvidiumRenderer get() {
        NvidiumRenderer renderer = instance;
        if (renderer == null) {
            Object backend = ((FrontendGpuDeviceAccessor) RenderSystem.getDevice()).optimized$backend();
            renderer = new NvidiumRenderer((VulkanDevice) backend);
            instance = renderer;
        }
        return renderer;
    }

    /** Draws a terrain layer; false if this render pass cannot be handled (vanilla draws it then). */
    public boolean render(ChunkSectionLayer layer, RenderPass renderPass, List<ChunkSectionsToRender.GpuMultiDrawIndexedIndirect> groups,
                          GpuBufferSlice sectionInfos) {
        FrontendRenderPassAccessor frontend = (FrontendRenderPassAccessor) renderPass;
        if (!(frontend.optimized$backend() instanceof VulkanRenderPass backendPass)) {
            return false;
        }
        HashMap<String, Object> uniforms = frontend.optimized$uniforms();
        Object projection = uniforms.get("Projection");
        Object globals = uniforms.get("Globals");
        Object fog = uniforms.get("Fog");
        Object terrain = uniforms.get("TerrainUniform");
        Object atlas = uniforms.get("Sampler0");
        Object lightmap = uniforms.get("Sampler2");
        if (!(projection instanceof GpuBufferSlice) || !(globals instanceof GpuBufferSlice) || !(fog instanceof GpuBufferSlice)
                || !(terrain instanceof GpuBufferSlice) || !(atlas instanceof TextureViewAndSampler)
                || !(lightmap instanceof TextureViewAndSampler)) {
            return false;
        }
        VulkanRenderPassAccessor pass = (VulkanRenderPassAccessor) backendPass;
        VkCommandBuffer commandBuffer = pass.optimized$commandBuffer();
        VK12.vkCmdBindPipeline(commandBuffer, VK12.VK_PIPELINE_BIND_POINT_GRAPHICS, layer == ChunkSectionLayer.CUTOUT ? this.cutoutPipeline : this.solidPipeline);
        int drawn = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer constants = stack.malloc(PUSH_CONSTANTS_SIZE);
            for (ChunkSectionsToRender.GpuMultiDrawIndexedIndirect group : groups) {
                if (group.drawCount() <= 0) {
                    continue;
                }
                try (MemoryStack frame = stack.push()) {
                    VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(BINDINGS, frame);
                    storage(writes, 0, group.vertexBuffer(), frame);
                    storage(writes, 1, group.indirectCommandBuffer(), frame);
                    storage(writes, 2, sectionInfos, frame);
                    uniform(writes, 3, (GpuBufferSlice) projection, frame);
                    uniform(writes, 4, (GpuBufferSlice) globals, frame);
                    uniform(writes, 5, (GpuBufferSlice) fog, frame);
                    uniform(writes, 6, (GpuBufferSlice) terrain, frame);
                    sampler(writes, 7, (TextureViewAndSampler) atlas, frame);
                    sampler(writes, 8, (TextureViewAndSampler) lightmap, frame);
                    KHRPushDescriptor.vkCmdPushDescriptorSetKHR(commandBuffer, VK12.VK_PIPELINE_BIND_POINT_GRAPHICS, this.pipelineLayout, 0, writes);
                }
                constants.clear();
                constants.putInt((int) (group.indirectCommandBuffer().offset() / 4L));
                constants.putInt((int) (sectionInfos.offset() / 16L));
                constants.putInt(group.drawCount());
                constants.flip();
                VK12.vkCmdPushConstants(commandBuffer, this.pipelineLayout, STAGES, 0, constants);
                EXTMeshShader.vkCmdDrawMeshTasksEXT(commandBuffer, group.drawCount(), 1, 1);
                drawn += group.drawCount();
            }
        }
        // Give the render pass its own pipeline back: vanilla may draw again without calling setPipeline.
        VulkanRenderPipeline previous = pass.optimized$pipeline();
        if (previous != null) {
            VK12.vkCmdBindPipeline(commandBuffer, VK12.VK_PIPELINE_BIND_POINT_GRAPHICS,
                    pass.optimized$hasDepth() ? previous.withDepthPipeline() : previous.withoutDepthPipeline());
        }
        pass.optimized$setAnyDescriptorDirty(true);
        if (!this.loggedFirstFrame) {
            this.loggedFirstFrame = true;
            LOGGER.info("Nvidium mesh shader terrain active ({} draws of layer {} in the first frame)", drawn, layer);
        }
        return true;
    }

    /** Whole buffer bound at offset 0: slice offsets are passed as push constants (storage offsets have alignment limits). */
    private static void storage(VkWriteDescriptorSet.Buffer writes, int binding, GpuBufferSlice slice, MemoryStack stack) {
        VkDescriptorBufferInfo.Buffer info = VkDescriptorBufferInfo.calloc(1, stack);
        info.buffer(((VulkanGpuBuffer) slice.buffer()).vkBuffer()).offset(0L).range(VK12.VK_WHOLE_SIZE);
        writes.get(binding).sType$Default().dstBinding(binding).descriptorCount(1)
                .descriptorType(VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).pBufferInfo(info);
    }

    private static void uniform(VkWriteDescriptorSet.Buffer writes, int binding, GpuBufferSlice slice, MemoryStack stack) {
        VkDescriptorBufferInfo.Buffer info = VkDescriptorBufferInfo.calloc(1, stack);
        info.buffer(((VulkanGpuBuffer) slice.buffer()).vkBuffer()).offset(slice.offset()).range(slice.length());
        writes.get(binding).sType$Default().dstBinding(binding).descriptorCount(1)
                .descriptorType(VK12.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER).pBufferInfo(info);
    }

    private static void sampler(VkWriteDescriptorSet.Buffer writes, int binding, TextureViewAndSampler value, MemoryStack stack) {
        VkDescriptorImageInfo.Buffer info = VkDescriptorImageInfo.calloc(1, stack);
        info.sampler(((VulkanGpuSampler) value.sampler()).vkSampler()).imageView(((VulkanGpuTextureView) value.view()).vkImageView())
                .imageLayout(VK12.VK_IMAGE_LAYOUT_GENERAL);
        writes.get(binding).sType$Default().dstBinding(binding).descriptorCount(1)
                .descriptorType(VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).pImageInfo(info);
    }

    private long createDescriptorSetLayout() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(BINDINGS, stack);
            for (int i = 0; i < BINDINGS; i++) {
                int type = i <= 2 ? VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER
                        : i <= 6 ? VK12.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER : VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
                bindings.get(i).binding(i).descriptorType(type).descriptorCount(1).stageFlags(STAGES);
            }
            VkDescriptorSetLayoutCreateInfo info = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
                    .flags(KHRPushDescriptor.VK_DESCRIPTOR_SET_LAYOUT_CREATE_PUSH_DESCRIPTOR_BIT_KHR).pBindings(bindings);
            LongBuffer handle = stack.mallocLong(1);
            check(VK12.vkCreateDescriptorSetLayout(this.device.vkDevice(), info, null, handle), "descriptor set layout");
            return handle.get(0);
        }
    }

    private long createPipelineLayout() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPushConstantRange.Buffer range = VkPushConstantRange.calloc(1, stack).stageFlags(STAGES).offset(0).size(PUSH_CONSTANTS_SIZE);
            VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(stack.longs(this.descriptorSetLayout)).pPushConstantRanges(range);
            LongBuffer handle = stack.mallocLong(1);
            check(VK12.vkCreatePipelineLayout(this.device.vkDevice(), info, null, handle), "pipeline layout");
            return handle.get(0);
        }
    }

    private long createPipeline(@Nullable String alphaCutout) {
        long task = this.module("nvidium.task", Shaderc.shaderc_task_shader, null);
        long mesh = this.module("nvidium.mesh", Shaderc.shaderc_mesh_shader, null);
        long fragment = this.module("nvidium.frag", Shaderc.shaderc_fragment_shader, alphaCutout);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer main = stack.UTF8("main");
            VkPipelineShaderStageCreateInfo.Buffer stages = VkPipelineShaderStageCreateInfo.calloc(3, stack);
            stages.get(0).sType$Default().stage(EXTMeshShader.VK_SHADER_STAGE_TASK_BIT_EXT).module(task).pName(main);
            stages.get(1).sType$Default().stage(EXTMeshShader.VK_SHADER_STAGE_MESH_BIT_EXT).module(mesh).pName(main);
            stages.get(2).sType$Default().stage(VK12.VK_SHADER_STAGE_FRAGMENT_BIT).module(fragment).pName(main);
            // Same fixed-function state as vanilla's terrain pipelines on this backend.
            VkPipelineRasterizationStateCreateInfo rasterization = VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
                    .polygonMode(VK12.VK_POLYGON_MODE_FILL).cullMode(VK12.VK_CULL_MODE_BACK_BIT).frontFace(VK12.VK_FRONT_FACE_CLOCKWISE).lineWidth(1.0F);
            DepthStencilState depth = DepthStencilState.DEFAULT;
            VkPipelineDepthStencilStateCreateInfo depthState = VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
                    .depthTestEnable(true).depthWriteEnable(depth.writeDepth()).depthCompareOp(VulkanConst.toVk(depth.depthTest()));
            ColorTargetState color = ColorTargetState.DEFAULT;
            VkPipelineColorBlendAttachmentState.Buffer blend = VkPipelineColorBlendAttachmentState.calloc(1, stack).colorWriteMask(VulkanConst.toVk(color));
            VkPipelineColorBlendStateCreateInfo blendState = VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default().pAttachments(blend);
            VkPipelineViewportStateCreateInfo viewport = VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1);
            VkPipelineMultisampleStateCreateInfo multisample = VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default()
                    .rasterizationSamples(VK12.VK_SAMPLE_COUNT_1_BIT);
            VkPipelineDynamicStateCreateInfo dynamic = VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
                    .pDynamicStates(stack.ints(VK12.VK_DYNAMIC_STATE_SCISSOR, VK12.VK_DYNAMIC_STATE_VIEWPORT));
            VkPipelineRenderingCreateInfoKHR rendering = VkPipelineRenderingCreateInfoKHR.calloc(stack).sType$Default()
                    .pColorAttachmentFormats(stack.ints(VulkanConst.toVk(color.format()))).depthAttachmentFormat(VK12.VK_FORMAT_D32_SFLOAT);
            VkGraphicsPipelineCreateInfo.Buffer info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default()
                    .pStages(stages).pRasterizationState(rasterization).pDepthStencilState(depthState).pColorBlendState(blendState)
                    .pViewportState(viewport).pMultisampleState(multisample).pDynamicState(dynamic).layout(this.pipelineLayout).pNext(rendering);
            LongBuffer handle = stack.mallocLong(1);
            check(VK12.vkCreateGraphicsPipelines(this.device.vkDevice(), 0L, info, null, handle), "mesh shader pipeline");
            return handle.get(0);
        } finally {
            VK12.vkDestroyShaderModule(this.device.vkDevice(), task, null);
            VK12.vkDestroyShaderModule(this.device.vkDevice(), mesh, null);
            VK12.vkDestroyShaderModule(this.device.vkDevice(), fragment, null);
        }
    }

    private long module(String name, int kind, @Nullable String alphaCutout) {
        String source = resource(name).replace("#include \"nvidium_common.glsl\"", resource("nvidium_common.glsl"));
        long compiler = Shaderc.shaderc_compiler_initialize();
        long options = Shaderc.shaderc_compile_options_initialize();
        try {
            Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
            Shaderc.shaderc_compile_options_set_target_spirv(options, Shaderc.shaderc_spirv_version_1_4);
            Shaderc.shaderc_compile_options_set_optimization_level(options, Shaderc.shaderc_optimization_level_performance);
            if (alphaCutout != null) {
                Shaderc.shaderc_compile_options_add_macro_definition(options, "ALPHA_CUTOUT", alphaCutout);
            }
            long result = Shaderc.shaderc_compile_into_spv(compiler, source, kind, name, "main", options);
            try {
                if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) {
                    throw new IllegalStateException("Cannot compile " + name + ": " + Shaderc.shaderc_result_get_error_message(result));
                }
                ByteBuffer spirv = Objects.requireNonNull(Shaderc.shaderc_result_get_bytes(result));
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(spirv);
                    LongBuffer handle = stack.mallocLong(1);
                    check(VK12.vkCreateShaderModule(this.device.vkDevice(), info, null, handle), "shader module " + name);
                    return handle.get(0);
                }
            } finally {
                Shaderc.shaderc_result_release(result);
            }
        } finally {
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    private static String resource(String name) {
        try (InputStream in = NvidiumRenderer.class.getResourceAsStream("/optimized/shaders/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Missing shader " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read shader " + name, e);
        }
    }

    private static void check(int result, String what) {
        if (result != VK12.VK_SUCCESS) {
            throw new IllegalStateException("Vulkan error " + result + " creating " + what);
        }
    }
}
