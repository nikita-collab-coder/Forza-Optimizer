package dev.optimized.mod.chest;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feature {@code baked_chests}: chests that must be drawn by the block entity renderer right now (lid opening, open or
 * closing, or being broken). Section compiles leave them out of the chunk mesh and keep them in the section's block
 * entity list; all other chests are baked into the mesh. Whether a chest is drawn as a block entity is decided by the
 * mesh currently on screen, so a chest is never drawn twice nor skipped while its section is being rebuilt.
 * Written on the client thread, read by compile threads.
 */
public final class AnimatedChests {
    private static final Set<Long> ANIMATED = ConcurrentHashMap.newKeySet();

    private AnimatedChests() {
    }

    public static boolean isAnimated(BlockPos pos) {
        return ANIMATED.contains(pos.asLong());
    }

    /** Client thread: records whether the chest needs the block entity renderer; rebuilds its section on change. */
    public static void update(BlockPos pos, boolean animated) {
        boolean changed = animated ? ANIMATED.add(pos.asLong()) : ANIMATED.remove(pos.asLong());
        if (changed) {
            Minecraft.getInstance().levelExtractor.setSectionDirty(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getY()), SectionPos.blockToSectionCoord(pos.getZ()));
        }
    }

    public static void forget(BlockPos pos) {
        ANIMATED.remove(pos.asLong());
    }

    public static void clear() {
        ANIMATED.clear();
    }
}
