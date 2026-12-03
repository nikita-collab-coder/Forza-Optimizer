package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.config.Feature;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;

/**
 * Feature {@code chunk_saving}: saving a chunk re-encodes every block and biome container into a fresh palette that
 * holds only the values in use. Vanilla unpacks all entries and looks each run up in the new hash palette; for a
 * uniform container (all air, one biome) it unpacks 4096 zeros to learn a single value. Here a uniform container adds
 * its one value directly, and the others map old ids through a small array, asking the new palette once per distinct
 * id in first-seen order. The new palette and the contents are the same as vanilla's.
 */
@Mixin(PalettedContainer.class)
abstract class PalettedContainerPackMixin {
    /** Linear and hash palettes have at most 256 entries; larger (global) palettes use the vanilla loop. */
    @Unique
    private static final int MAX_REMAP = 256;
    /** {@code -Doptimized.debug.verifyChunkSaving}: compare every result with the vanilla re-encoding. */
    @Unique
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyChunkSaving");
    @Unique
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    @WrapOperation(method = "pack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/PalettedContainer;reencodeContents(Lnet/minecraft/util/BitStorage;Lnet/minecraft/world/level/chunk/Palette;Lnet/minecraft/world/level/chunk/Palette;)[I"))
    private int[] optimized$fastReencode(BitStorage storage, Palette<?> oldPalette, Palette<?> newPalette, Operation<int[]> original) {
        if (!Feature.CHUNK_SAVING.enabled() || (storage.getBits() != 0 && oldPalette.getSize() > MAX_REMAP)) {
            return original.call(storage, oldPalette, newPalette);
        }
        int[] contents = optimized$reencode(storage, oldPalette, newPalette);
        if (VERIFY) {
            int size = newPalette.getSize();
            // Every value is already in the new palette, so the vanilla pass returns the same ids without adding any.
            int[] expected = original.call(storage, oldPalette, newPalette);
            if (!Arrays.equals(contents, expected) || size != newPalette.getSize()) {
                LOGGER.error("Chunk saving re-encoding differs from vanilla ({} entries, palette {})", contents.length, size);
            }
        }
        return contents;
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static <T> int[] optimized$reencode(BitStorage storage, Palette<?> from, Palette<?> to) {
        Palette<T> oldPalette = (Palette<T>) from;
        Palette<T> newPalette = (Palette<T>) to;
        PaletteResize<T> noResize = PaletteResize.noResizeExpected();
        int[] buffer = new int[storage.getSize()];
        if (storage.getBits() == 0) {
            // Zero-bit storage holds id 0 everywhere.
            int id = newPalette.idFor(oldPalette.valueFor(0), noResize);
            if (id != 0) {
                Arrays.fill(buffer, id);
            }
            return buffer;
        }
        storage.unpack(buffer);
        int[] remap = new int[oldPalette.getSize()];
        Arrays.fill(remap, -1);
        for (int index = 0; index < buffer.length; index++) {
            int id = buffer[index];
            int mapped;
            if (id < remap.length) {
                mapped = remap[id];
                if (mapped < 0) {
                    mapped = newPalette.idFor(oldPalette.valueFor(id), noResize);
                    remap[id] = mapped;
                }
            } else {
                // Not a valid id: let the palette fail exactly as vanilla does.
                mapped = newPalette.idFor(oldPalette.valueFor(id), noResize);
            }
            buffer[index] = mapped;
        }
        return buffer;
    }
}
