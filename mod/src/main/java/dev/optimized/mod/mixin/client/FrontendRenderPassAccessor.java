package dev.optimized.mod.mixin.client;

import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.HashMap;

@Mixin(FrontendRenderPass.class)
public interface FrontendRenderPassAccessor {
    @Accessor("backend")
    RenderPassBackend optimized$backend();

    @Accessor("uniforms")
    HashMap<String, Object> optimized$uniforms();
}
