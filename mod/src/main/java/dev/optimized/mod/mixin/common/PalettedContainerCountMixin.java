package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.chunk.PaletteTally;
import dev.optimized.mod.config.Feature;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.IntConsumer;

/**
 * Feature {@code chunk_saving}, loading side: every section read from disk or from the network counts its blocks
 * ({@code LevelChunkSection.recalcBlockCounts}), and vanilla tallies the 4096 palette ids in a hash map. Palettes of
 * up to 8 bits per entry have at most 256 ids, so here they are tallied in an array; each distinct id is then reported
 * once with its count, its value read through the container at the first place it occurs (the same
 * {@code palette.valueFor} vanilla calls, so a broken id fails the same way). Only the order of the reports differs,
 * and vanilla's order is that of a hash map; the only caller sums them. Wider (global) palettes use the vanilla loop.
 */
@Mixin(PalettedContainer.class)
abstract class PalettedContainerCountMixin<T> {
    @Unique
    private static final int MAX_BITS = 8;
    /** {@code -Doptimized.debug.verifyChunkSaving}: compare every tally with the vanilla one. */
    @Unique
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyChunkSaving");
    @Unique
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    @Shadow
    protected abstract T get(int index);

    @WrapOperation(method = "count", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/BitStorage;getAll(Ljava/util/function/IntConsumer;)V"))
    private void optimized$countInArray(BitStorage storage, IntConsumer tally, Operation<Void> original,
                                        @Local(argsOnly = true) PalettedContainer.CountConsumer<T> output) {
        int bits = storage.getBits();
        if (!Feature.CHUNK_SAVING.enabled() || bits == 0 || bits > MAX_BITS) {
            original.call(storage, tally);
            return;
        }
        PaletteTally counts = new PaletteTally(1 << bits);
        storage.getAll(counts);
        if (VERIFY) {
            Int2IntOpenHashMap expected = new Int2IntOpenHashMap();
            original.call(storage, (IntConsumer) id -> expected.addTo(id, 1));
            for (int id = 0; id < counts.ids(); id++) {
                if (counts.count(id) != expected.get(id)) {
                    LOGGER.error("Block count of palette id {} differs from vanilla: {} instead of {}", id, counts.count(id), expected.get(id));
                }
            }
        }
        // Nothing reaches vanilla's map, so its own report loop that follows finds it empty.
        for (int id = 0; id < counts.ids(); id++) {
            int count = counts.count(id);
            if (count != 0) {
                output.accept(this.get(counts.firstIndex(id)), count);
            }
        }
    }
}
