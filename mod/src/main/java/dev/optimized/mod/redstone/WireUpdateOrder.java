package dev.optimized.mod.redstone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The order in which vanilla's {@code DefaultRedstoneWireEvaluator.updatePowerStrength} notifies the wire position and
 * its six neighbours. Vanilla puts the seven positions into a fresh {@code HashSet} and iterates it, so the order is
 * that of a 16-bucket {@code HashMap}: by bucket ({@code (h ^ h >>> 16) & 15} of {@code BlockPos.hashCode()}), and
 * within a bucket by insertion (wire first, then {@code Direction.values()} order). Contraptions depend on this
 * order, so it is reproduced exactly — only without building the set.
 */
public final class WireUpdateOrder {
    private static final Direction[] DIRECTIONS = Direction.values();

    private WireUpdateOrder() {
    }

    /** Fills {@code out} (length 7) with the positions in vanilla's iteration order. */
    public static void fill(BlockPos pos, BlockPos[] out) {
        int[] buckets = new int[7];
        out[0] = pos;
        buckets[0] = bucket(pos);
        for (int i = 0; i < 6; i++) {
            BlockPos neighbor = pos.relative(DIRECTIONS[i]);
            int b = bucket(neighbor);
            // stable insertion sort by bucket
            int j = i + 1;
            while (j > 0 && buckets[j - 1] > b) {
                out[j] = out[j - 1];
                buckets[j] = buckets[j - 1];
                j--;
            }
            out[j] = neighbor;
            buckets[j] = b;
        }
    }

    static int bucket(BlockPos pos) {
        int h = pos.hashCode();
        return (h ^ (h >>> 16)) & 15;
    }
}
