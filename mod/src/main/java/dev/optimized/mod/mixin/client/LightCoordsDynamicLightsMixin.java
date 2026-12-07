package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.optimized.mod.light.DynamicLights;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code dynamic_lights}: every light value the client draws with (chunk meshes, smooth lighting, block
 * entities) comes from this method; the block light part is raised to the dynamic light at the position.
 */
@Mixin(LightCoordsUtil.class)
abstract class LightCoordsDynamicLightsMixin {
    @ModifyReturnValue(method = "getLightCoords(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"))
    private static int optimized$addDynamicLight(int coords, LightCoordsUtil.BrightnessGetter getter, BlockAndLightGetter level, BlockState state, BlockPos pos) {
        if (!DynamicLights.active() || !(level instanceof RenderSectionRegion || level instanceof ClientLevel)) {
            return coords;
        }
        int dynamic = DynamicLights.blockLight(pos);
        return dynamic > LightCoordsUtil.block(coords) ? LightCoordsUtil.withBlock(coords, dynamic) : coords;
    }
}
