package dev.optimized.mod.nvidium;

import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceMeshShaderFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;

/**
 * Feature {@code nvidium} (experimental, idea from Nvidium, own implementation): the Vulkan device feature set that
 * enables {@code VK_EXT_mesh_shader} (task and mesh shaders). Offered only on NVIDIA GPUs; the debug property
 * {@code -Doptimized.nvidium.anyGpu=true} allows any GPU with the extension (used to test on Mesa lavapipe).
 */
public final class NvidiumSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final int NVIDIA_VENDOR_ID = 0x10DE;
    private static final boolean ANY_GPU = Boolean.getBoolean("optimized.nvidium.anyGpu");
    private static volatile boolean deviceSupported;
    private static FeatureSet featureSet;

    private NvidiumSupport() {
    }

    public static synchronized FeatureSet featureSet() {
        if (featureSet == null) {
            VulkanPNextStruct meshStruct = new VulkanPNextStruct(VkPhysicalDeviceMeshShaderFeaturesEXT.class);
            featureSet = new FeatureSet("Optimized: EXT mesh shader (Nvidium)", Set.of("VK_EXT_mesh_shader"),
                    Set.of(new VulkanFeature(meshStruct, "taskShader"), new VulkanFeature(meshStruct, "meshShader")),
                    NvidiumSupport::acceptDevice);
        }
        return featureSet;
    }

    private static boolean acceptDevice(VkPhysicalDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc(stack);
            VK10.vkGetPhysicalDeviceProperties(device, properties);
            boolean accepted = properties.vendorID() == NVIDIA_VENDOR_ID || ANY_GPU;
            LOGGER.info("Nvidium mesh shader terrain: {} ({}, vendor 0x{})", accepted ? "available" : "not offered, needs an NVIDIA GPU",
                    properties.deviceNameString(), Integer.toHexString(properties.vendorID()));
            deviceSupported = accepted;
            return accepted;
        }
    }

    /** True once a Vulkan device with mesh shaders enabled exists. */
    public static boolean active() {
        return deviceSupported;
    }
}
