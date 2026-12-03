package dev.optimized.mod.explosion;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.access.BlockChangeCounter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Feature {@code explosions}: explosion exposure ({@code ServerExplosion.getSeenPercent}, 27 block ray casts for a
 * primed TNT) remembered for the last few (center, box) pairs. In a stack of N primed TNT every explosion asks it for
 * all N others, which all have the same box — N² × 27 ray casts per tick in vanilla.
 *
 * <p>The answer only depends on the center, the entity's box and collision context, and the blocks in between. It is
 * reused only for primed TNT (their collision context is the same for equal boxes), only within the same game tick,
 * and only while no block of the level has changed since ({@link BlockChangeCounter}). Server thread only.
 */
public final class ExposureCache {
    public static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyExplosions");
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final int SIZE = 8;

    private static final Entry[] ENTRIES = new Entry[SIZE];
    private static int next;
    private static long hits;
    private static long misses;
    private static long mismatches;

    private record Entry(Level level, long gameTime, long blockChanges, double cx, double cy, double cz,
                         double minX, double minY, double minZ, double maxX, double maxY, double maxZ, float value) {
        boolean matches(Level level, long gameTime, long blockChanges, Vec3 c, AABB b) {
            return this.level == level && this.gameTime == gameTime && this.blockChanges == blockChanges
                    && this.cx == c.x && this.cy == c.y && this.cz == c.z
                    && this.minX == b.minX && this.minY == b.minY && this.minZ == b.minZ
                    && this.maxX == b.maxX && this.maxY == b.maxY && this.maxZ == b.maxZ;
        }
    }

    private ExposureCache() {
    }

    public static float seenPercent(Vec3 center, Entity entity, Operation<Float> original) {
        if (entity.getClass() != PrimedTnt.class) {
            return original.call(center, entity);
        }
        Level level = entity.level();
        long gameTime = level.getGameTime();
        long changes = ((BlockChangeCounter) level).optimized$blockChanges();
        AABB box = entity.getBoundingBox();
        for (Entry entry : ENTRIES) {
            if (entry != null && entry.matches(level, gameTime, changes, center, box)) {
                hits++;
                if (VERIFY) {
                    verify(entry.value, center, entity, original);
                }
                return entry.value;
            }
        }
        misses++;
        float value = original.call(center, entity);
        ENTRIES[next] = new Entry(level, gameTime, changes, center.x, center.y, center.z,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, value);
        next = (next + 1) % SIZE;
        return value;
    }

    private static void verify(float cached, Vec3 center, Entity entity, Operation<Float> original) {
        float vanilla = original.call(center, entity);
        if (Float.compare(vanilla, cached) != 0) {
            mismatches++;
            LOGGER.error("Explosion exposure cache mismatch: cached {} vs vanilla {} for {}", cached, vanilla, entity);
        }
        if ((hits & 4095) == 0) {
            LOGGER.info("Explosion exposure cache: {} hits, {} misses, {} mismatches", hits, misses, mismatches);
        }
    }
}
