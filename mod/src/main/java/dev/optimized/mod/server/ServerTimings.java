package dev.optimized.mod.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Debug-only server phase timers ({@code -Doptimized.debug.timing=true}): average microseconds per tick of selected
 * server work, logged every {@value #REPORT_EVERY} ticks. Server thread only; phases must not nest with themselves.
 */
public final class ServerTimings {
    public static final boolean ENABLED = Boolean.getBoolean("optimized.debug.timing");
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final int REPORT_EVERY = 100;

    public enum Phase { NEIGHBOR_UPDATES, MOB_AI, EXPLOSIONS, TICK }

    private static final long[] TOTAL = new long[Phase.values().length];
    private static final long[] START = new long[Phase.values().length];
    private static final int[] DEPTH = new int[Phase.values().length];
    private static long ticks;

    private ServerTimings() {
    }

    public static void begin(Phase phase) {
        if (DEPTH[phase.ordinal()]++ == 0) {
            START[phase.ordinal()] = System.nanoTime();
        }
    }

    public static void end(Phase phase) {
        if (--DEPTH[phase.ordinal()] == 0) {
            TOTAL[phase.ordinal()] += System.nanoTime() - START[phase.ordinal()];
        }
    }

    private static long explosionsAtLastTick;

    /** Called once per server tick. */
    public static void tick() {
        long explosions = TOTAL[Phase.EXPLOSIONS.ordinal()];
        if (explosions != explosionsAtLastTick) {
            LOGGER.info("Explosions this tick: {} µs", (explosions - explosionsAtLastTick) / 1000);
        }
        if (++ticks % REPORT_EVERY == 0) {
            StringBuilder line = new StringBuilder("Server timings (µs/tick over ").append(REPORT_EVERY).append(" ticks):");
            for (Phase phase : Phase.values()) {
                line.append(' ').append(phase.name().toLowerCase()).append('=').append(TOTAL[phase.ordinal()] / 1000 / REPORT_EVERY);
                TOTAL[phase.ordinal()] = 0;
            }
            explosions = 0;
            LOGGER.info(line.toString());
        }
        explosionsAtLastTick = explosions;
    }
}
