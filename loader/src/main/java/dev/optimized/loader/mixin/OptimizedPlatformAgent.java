package dev.optimized.loader.mixin;

import org.spongepowered.asm.launch.platform.IMixinPlatformServiceAgent;
import org.spongepowered.asm.launch.platform.MixinPlatformAgentAbstract;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.util.Constants;
import org.spongepowered.asm.util.IConsumer;

import java.util.Collection;
import java.util.List;

/**
 * Platform service agent of the loader. {@code MixinServiceAbstract} asks its service agents for the side
 * (always the client here) and hands them the phase consumer through {@link #wire}.
 *
 * <p>{@code wire}/{@code unwire} are marked deprecated in Mixin 0.8.7 because the phase system is slated for
 * redesign, yet the phase consumer is still the only supported way for a non-LaunchWrapper platform to move
 * Mixin from PREINIT to DEFAULT — Mixin's own ModLauncher service does exactly this. The alternatives are
 * reflective access to the package-private {@code MixinEnvironment.gotoPhase} or skipping PREINIT, which
 * Mixin reports as an error. The suppression is therefore limited to these two overrides.
 */
public final class OptimizedPlatformAgent extends MixinPlatformAgentAbstract implements IMixinPlatformServiceAgent {
    private static volatile IConsumer<MixinEnvironment.Phase> phaseConsumer;

    /** Moves Mixin into the DEFAULT phase, where regular mixin configurations are applied. */
    static void enterDefaultPhase() {
        IConsumer<MixinEnvironment.Phase> consumer = phaseConsumer;
        if (consumer == null) {
            throw new IllegalStateException("Mixin did not wire the platform agent; the environment phase cannot advance");
        }
        consumer.accept(MixinEnvironment.Phase.DEFAULT);
    }

    @Override
    public void init() {
    }

    @Override
    public String getSideName() {
        return Constants.SIDE_CLIENT;
    }

    @Override
    public Collection<IContainerHandle> getMixinContainers() {
        return List.of();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void wire(MixinEnvironment.Phase phase, IConsumer<MixinEnvironment.Phase> consumer) {
        super.wire(phase, consumer);
        phaseConsumer = consumer;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void unwire() {
        super.unwire();
        phaseConsumer = null;
    }
}
