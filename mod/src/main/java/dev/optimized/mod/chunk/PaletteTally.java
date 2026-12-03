package dev.optimized.mod.chunk;

import java.util.function.IntConsumer;

/**
 * Feature {@code chunk_saving}: counts the palette ids of a container read in storage order, and remembers where each
 * id occurs first, so its value can be read back through the container.
 */
public final class PaletteTally implements IntConsumer {
    private final int[] counts;
    private final int[] first;
    private int index;

    /** {@code ids} must exceed every id the storage can hold ({@code 1 << bits}). */
    public PaletteTally(int ids) {
        this.counts = new int[ids];
        this.first = new int[ids];
    }

    @Override
    public void accept(int id) {
        if (this.counts[id]++ == 0) {
            this.first[id] = this.index;
        }
        this.index++;
    }

    public int ids() {
        return this.counts.length;
    }

    public int count(int id) {
        return this.counts[id];
    }

    /** Storage index of the first entry holding {@code id}; meaningful only when its count is not zero. */
    public int firstIndex(int id) {
        return this.first[id];
    }
}
