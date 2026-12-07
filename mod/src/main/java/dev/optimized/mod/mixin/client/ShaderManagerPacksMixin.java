package dev.optimized.mod.mixin.client;

import com.google.common.collect.ImmutableMap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import dev.optimized.mod.shader.ShaderPacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChainConfig;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/**
 * Screen shaders: on every resource reload the shader packs are read again, and their include files and post effects
 * join the game's (the game's own resources keep the ids they define: {@link ShaderPacks} leaves those out). Shader
 * sources are served by {@link ShaderConfigsPacksMixin}.
 * <p>
 * When the shaders of a post effect do not compile, the game assumes a broken resource pack and recovers by turning off
 * every resource pack, or crashes if none is on. For the effects read here that recovery is wrong (the resource packs
 * are not at fault), so it is skipped: the game still logs the compiler error and does not try the effect again, and
 * the failure is shown in the settings.
 */
@Mixin(ShaderManager.class)
abstract class ShaderManagerPacksMixin {
    @WrapOperation(method = "loadConfigs", at = @At(value = "NEW",
            target = "(Ljava/util/Map;Ljava/util/Map;Ljava/util/Map;)Lnet/minecraft/client/renderer/ShaderManager$Configs;"))
    private static ShaderManager.Configs optimized$addShaderPacks(Map<?, String> shaderSources, Map<Identifier, ShaderSource.CachedIncludeSource> includeSources,
                                                                  Map<Identifier, PostChainConfig> postChains, Operation<ShaderManager.Configs> original) {
        ShaderPacks.reload(Minecraft.getInstance().gameDirectory.toPath(), postChains.keySet(), includeSources.keySet());
        ImmutableMap.Builder<Identifier, ShaderSource.CachedIncludeSource> includes = ImmutableMap.<Identifier, ShaderSource.CachedIncludeSource>builder().putAll(includeSources);
        ShaderPacks.includes().forEach((id, source) -> includes.put(id, ShaderSource.CachedIncludeSource.create(id, source)));
        ImmutableMap<Identifier, PostChainConfig> chains = ImmutableMap.<Identifier, PostChainConfig>builder()
                .putAll(postChains).putAll(ShaderPacks.postChains()).buildOrThrow();
        return original.call(shaderSources, includes.buildOrThrow(), chains);
    }

    @WrapOperation(method = "getPostChain", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderManager;tryTriggerRecovery(Ljava/lang/Exception;)V"))
    private void optimized$noRecoveryForShaderPacks(ShaderManager shaderManager, Exception exception, Operation<Void> original,
                                                    @Local(argsOnly = true) Identifier id) {
        if (ShaderPacks.isEffect(id)) {
            ShaderPacks.markFailed(id);
        } else {
            original.call(shaderManager, exception);
        }
    }
}
