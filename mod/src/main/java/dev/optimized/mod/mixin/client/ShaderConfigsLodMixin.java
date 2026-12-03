package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import dev.optimized.mod.lod.LodShaders;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Feature {@code lod}: serves the mod's own shaders, which are not part of any resource pack. */
@Mixin(ShaderManager.Configs.class)
abstract class ShaderConfigsLodMixin {
    @ModifyReturnValue(method = "getShader", at = @At("RETURN"))
    private String optimized$modShader(String original, Identifier id, ShaderType type) {
        return original != null ? original : LodShaders.source(id, type);
    }
}
