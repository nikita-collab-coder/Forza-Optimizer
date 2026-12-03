package dev.optimized.mod.lod;

/**
 * Feature {@code lod} (idea from Voxy, own implementation): one chunk simplified to 8×8 columns of 2×2 blocks. Each
 * column is a list of vertical runs {@code (minY, maxY, state id, tint)}, top to bottom; air is not stored. A column's
 * block at a height is the most common non-air block of its 4 blocks, if at least {@value #MIN_FILLED} are not air.
 * {@code tint} is the biome colour (grass, foliage or water) the block is tinted with, or {@link #NO_TINT}.
 * Immutable once built.
 */
public final class LodChunk {
    public static final int CELL = 2;
    public static final int CELLS = 16 / CELL;
    public static final int STRIDE = 4;
    public static final int NO_TINT = -1;
    static final int MIN_FILLED = 2;

    /** Per column (index {@code cx + cz * CELLS}): runs packed as {@code minY, maxY, stateId, tint}. */
    final int[][] runs;

    LodChunk(int[][] runs) {
        this.runs = runs;
    }

    /** Same columns (the same runs in every cell). */
    boolean sameAs(LodChunk other) {
        return java.util.Arrays.deepEquals(this.runs, other.runs);
    }
}
