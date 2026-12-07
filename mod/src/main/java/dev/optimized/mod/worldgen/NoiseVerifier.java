package dev.optimized.mod.worldgen;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicLong;

/**
 * {@code -Doptimized.debug.verifyNoise}: every noise volume of feature {@code fast_worldgen} is also computed by the
 * vanilla loop; the faster result goes to a copy first ({@link #expectFrom}), vanilla then fills the real buffer and
 * {@link #compare} checks every value bit for bit.
 */
public final class NoiseVerifier {
    public static final boolean ENABLED = Boolean.getBoolean("optimized.debug.verifyNoise");
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final ThreadLocal<@Nullable DensityBuffer> EXPECTED = new ThreadLocal<>();
    private static final AtomicLong CALLS = new AtomicLong();
    private static final AtomicLong VALUES = new AtomicLong();
    private static final AtomicLong DIFFERING = new AtomicLong();
    private static final long REPORT_EVERY = 10_000;

    private NoiseVerifier() {
    }

    /** A copy of the buffer's first {@code volume.size()} values, for the faster loop to add to. */
    public static DensityBuffer expectFrom(DensityBuffer buffer, DensityVolume volume) {
        DensityBuffer copy = DensityBuffer.createUnpooled(volume.size());
        for (int i = 0; i < volume.size(); i++) {
            copy.set(i, buffer.get(i));
        }
        EXPECTED.set(copy);
        return copy;
    }

    /** Compares the buffer vanilla just filled with the copy from {@link #expectFrom}. */
    public static void compare(DensityBuffer buffer, DensityVolume volume) {
        DensityBuffer expected = EXPECTED.get();
        if (expected == null) {
            throw new IllegalStateException("No faster result to compare with");
        }
        EXPECTED.remove();
        int differing = 0;
        for (int i = 0; i < volume.size(); i++) {
            if (Float.floatToRawIntBits(buffer.get(i)) != Float.floatToRawIntBits(expected.get(i))) {
                differing++;
            }
        }
        if (differing > 0) {
            LOGGER.error("Noise volume {} differs from vanilla in {} values", volume, differing);
        }
        VALUES.addAndGet(volume.size());
        DIFFERING.addAndGet(differing);
        if (CALLS.incrementAndGet() % REPORT_EVERY == 0) {
            LOGGER.info("Noise verified: {} volumes, {} values, {} differ", CALLS.get(), VALUES.get(), DIFFERING.get());
        }
    }
}
