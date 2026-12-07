package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import dev.optimized.mod.shader.ShaderPacks;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Screen shaders: serves the shader sources of the built-in effects and the shader packs (the game's own win). */
@Mixin(ShaderManager.Configs.class)
abstract class ShaderConfigsPacksMixin {
    @ModifyReturnValue(method = "getShader", at = @At("RETURN"))
    private String optimized$packShader(String original, Identifier id, ShaderType type) {
        return original != null ? original : ShaderPacks.shader(id, type);
    }
}
