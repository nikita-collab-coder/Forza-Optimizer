package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Feature {@code parallel_models}: pads {@code ByteBufferBuilder} by 128 bytes so that the per-thread vertex buffers
 * of the parallel model builder do not share cache lines. Every vertex written updates the builder's write offset;
 * with the builders next to each other in memory, the threads kept invalidating each other's cache lines (false
 * sharing) and writing a vertex took twice as long as on one thread. The fields are never read; there are only a few
 * dozen builders in the game, so the extra memory is negligible.
 */
@Mixin(ByteBufferBuilder.class)
abstract class ByteBufferBuilderPaddingMixin {
    @Unique
    private long optimized$pad0, optimized$pad1, optimized$pad2, optimized$pad3, optimized$pad4, optimized$pad5, optimized$pad6,
            optimized$pad7, optimized$pad8, optimized$pad9, optimized$pad10, optimized$pad11, optimized$pad12, optimized$pad13,
            optimized$pad14, optimized$pad15;
}
