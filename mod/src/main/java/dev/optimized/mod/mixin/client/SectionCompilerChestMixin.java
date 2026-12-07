package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.optimized.mod.chest.AnimatedChests;
import dev.optimized.mod.chest.ChestMeshes;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Feature {@code baked_chests}: a closed chest or shulker box is written into the section's cutout geometry (flat-lit with block face
 * shading, like a block model) instead of being listed as a block entity of the section. Animated ones
 * ({@link AnimatedChests}) and chests whose texture is not available stay block entities.
 */
@Mixin(SectionCompiler.class)
abstract class SectionCompilerChestMixin {
    @Shadow
    private BufferBuilder getOrBeginLayer(Map<ChunkSectionLayer, BufferBuilder> startedLayers, SectionBufferBuilderPack buffers,
                                          ChunkSectionLayer layer) {
        throw new AssertionError("shadowed");
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void optimized$rebuildChestMeshes(CallbackInfo ci) {
        if (Feature.BAKED_CHESTS.enabled()) {
            ChestMeshes.rebuild(); // the compiler is recreated on the render thread after every resource reload
        }
    }

    @WrapOperation(method = "compile", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionCompiler;handleBlockEntity(Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"))
    private void optimized$bakeChest(SectionCompiler compiler, SectionCompiler.Results results, BlockEntity blockEntity,
                                     Operation<Void> original, @Local(argsOnly = true) RenderSectionRegion region,
                                     @Local(argsOnly = true) SectionBufferBuilderPack builders,
                                     @Local Map<ChunkSectionLayer, BufferBuilder> startedLayers, @Local BlockState blockState) {
        if (!Feature.BAKED_CHESTS.enabled() || !this.optimized$bake(blockEntity, blockState, region, builders, startedLayers)) {
            original.call(compiler, results, blockEntity);
        }
    }

    @Unique
    private boolean optimized$bake(BlockEntity blockEntity, BlockState state, RenderSectionRegion region, SectionBufferBuilderPack builders,
                                   Map<ChunkSectionLayer, BufferBuilder> startedLayers) {
        ChestMeshes meshes = ChestMeshes.current();
        BlockPos pos = blockEntity.getBlockPos();
        if (meshes == null || AnimatedChests.isAnimated(pos)) {
            return false;
        }
        ChestMeshes.Quad[] quads;
        if (blockEntity instanceof ShulkerBoxBlockEntity shulker && state.getBlock() instanceof ShulkerBoxBlock) {
            quads = meshes.shulker(shulker.getColor(), state.getValueOrElse(ShulkerBoxBlock.FACING, Direction.UP));
        } else {
            ChestRenderState.ChestMaterialType material = optimized$material(blockEntity, state);
            if (material == null || !state.hasProperty(ChestBlock.FACING)) {
                return false;
            }
            ChestType type = state.hasProperty(ChestBlock.TYPE) ? state.getValue(ChestBlock.TYPE) : ChestType.SINGLE;
            quads = meshes.mesh(material, type, state.getValue(ChestBlock.FACING));
        }
        if (quads == null) {
            return false;
        }
        BufferBuilder builder = this.getOrBeginLayer(startedLayers, builders, ChunkSectionLayer.CUTOUT);
        float ox = SectionPos.sectionRelative(pos.getX());
        float oy = SectionPos.sectionRelative(pos.getY());
        float oz = SectionPos.sectionRelative(pos.getZ());
        int light = LightCoordsUtil.getLightCoords(region, pos);
        for (ChestMeshes.Quad quad : quads) {
            int color = ARGB.gray(region.cardinalLighting().byFace(quad.face()));
            float[] v = quad.vertices();
            for (int i = 0; i < 4; i++) {
                int o = i * 5;
                builder.addVertex(ox + v[o], oy + v[o + 1], oz + v[o + 2], color, v[o + 3], v[o + 4], OverlayTexture.NO_OVERLAY, light,
                        0.0F, 1.0F, 0.0F);
            }
        }
        return true;
    }

    /** Same choice as {@code ChestRenderer.getChestMaterial}; null for block entities that are not chests. */
    @Unique
    private static ChestRenderState.@Nullable ChestMaterialType optimized$material(BlockEntity entity, BlockState state) {
        if (state.getBlock() instanceof CopperChestBlock copper) {
            return switch (copper.getState()) {
                case UNAFFECTED -> ChestRenderState.ChestMaterialType.COPPER_UNAFFECTED;
                case EXPOSED -> ChestRenderState.ChestMaterialType.COPPER_EXPOSED;
                case WEATHERED -> ChestRenderState.ChestMaterialType.COPPER_WEATHERED;
                case OXIDIZED -> ChestRenderState.ChestMaterialType.COPPER_OXIDIZED;
            };
        }
        if (entity instanceof EnderChestBlockEntity && state.getBlock() instanceof EnderChestBlock) {
            return ChestRenderState.ChestMaterialType.ENDER_CHEST;
        }
        if (entity instanceof ChestBlockEntity && state.getBlock() instanceof ChestBlock) {
            if (ChestRenderer.xmasTextures()) {
                return ChestRenderState.ChestMaterialType.CHRISTMAS;
            }
            return entity instanceof TrappedChestBlockEntity ? ChestRenderState.ChestMaterialType.TRAPPED : ChestRenderState.ChestMaterialType.REGULAR;
        }
        return null;
    }
}
