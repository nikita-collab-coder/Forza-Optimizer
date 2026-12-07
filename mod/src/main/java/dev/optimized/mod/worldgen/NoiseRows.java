package dev.optimized.mod.worldgen;

/**
 * Feature {@code fast_worldgen}: the values of one noise octave that depend only on the Y index of a density volume
 * ({@code floor(y)}, the smoothstep weight and the relative Y used in the interpolation). Vanilla's
 * {@code PerlinNoise.addToVolume} recomputes them for every X/Z column of the volume; here they are computed once per
 * call into these per-thread arrays, with the same expressions, so every sample gets the same float values.
 */
public final class NoiseRows {
    private static final ThreadLocal<NoiseRows> ROWS = ThreadLocal.withInitial(NoiseRows::new);

    public int[] floorY = new int[0];
    public float[] alphaY = new float[0];
    public float[] lerpY = new float[0];

    private NoiseRows() {
    }

    /** This thread's arrays, at least {@code size} long; the caller fills them before each use. */
    public static NoiseRows get(int size) {
        NoiseRows rows = ROWS.get();
        if (rows.floorY.length < size) {
            rows.floorY = new int[size];
            rows.alphaY = new float[size];
            rows.lerpY = new float[size];
        }
        return rows;
    }
}
