package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code ambient_particles}: every client tick {@code animateTick} picks 1334 random blocks around the player
 * for ambient particles (torch flames, drips, biome particles), with six or more draws each from the level's random
 * source. That source is thread-safe: each draw is an atomic compare-and-set (6% of the render thread while flying).
 * Here the draws inside {@code doAnimateTick} come from a single-threaded source with the same algorithm instead
 * (Sodium does the same): the picked positions are as uniformly random as before, only not the same sequence, and
 * nothing depends on the client's random sequence.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelAnimateRandomMixin {
    @Unique
    private RandomSource optimized$animateTickRandom;

    @ModifyExpressionValue(method = "doAnimateTick", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;random:Lnet/minecraft/util/RandomSource;"))
    private RandomSource optimized$singleThreadedRandom(RandomSource levelRandom) {
        if (!Feature.AMBIENT_PARTICLES.enabled()) {
            return levelRandom;
        }
        RandomSource random = this.optimized$animateTickRandom;
        if (random == null) {
            random = RandomSource.createThreadLocalInstance();
            this.optimized$animateTickRandom = random;
        }
        return random;
    }
}
