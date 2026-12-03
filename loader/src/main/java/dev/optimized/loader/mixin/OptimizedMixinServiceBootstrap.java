package dev.optimized.loader.mixin;

import org.spongepowered.asm.service.IMixinServiceBootstrap;

/** Tells Mixin which service class belongs to this launch environment. */
public final class OptimizedMixinServiceBootstrap implements IMixinServiceBootstrap {
    @Override
    public String getName() {
        return OptimizedMixinService.NAME;
    }

    @Override
    public String getServiceClassName() {
        return OptimizedMixinService.class.getName();
    }

    @Override
    public void bootstrap() {
        // Nothing to prepare: the launch context is set up before Mixin is initialised.
    }
}
