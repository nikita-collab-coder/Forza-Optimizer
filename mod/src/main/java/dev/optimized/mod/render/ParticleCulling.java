package dev.optimized.mod.render;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Feature {@code occlusion_culling}, particles: the game already skips particles outside the view frustum; here a
 * particle is also skipped when its section is not in the frame's visible section list (the cave/occlusion graph the
 * game draws terrain with, after fog culling), i.e. the terrain around it is hidden behind other terrain or fog.
 * Particles outside the sections of the level (above the build height) are always drawn.
 */
public final class ParticleCulling {
    private static final LongOpenHashSet VISIBLE = new LongOpenHashSet();
    private static boolean stale = true;
    private static boolean ready;
    private static int minSectionY;
    private static int maxSectionY;

    private ParticleCulling() {
    }

    /** The visible section list was rebuilt (render thread). */
    public static void markStale() {
        stale = true;
    }

    /** Before the particles of a frame are extracted: refreshes the visible set if the list changed. */
    public static void prepare(List<SectionRenderDispatcher.RenderSection> visibleSections, int minY, int maxY) {
        minSectionY = minY;
        maxSectionY = maxY;
        if (stale) {
            VISIBLE.clear();
            for (SectionRenderDispatcher.RenderSection section : visibleSections) {
                VISIBLE.add(section.getSectionNode());
            }
            stale = false;
        }
        ready = true;
    }

    /** No level: nothing is culled until the next {@link #prepare}. */
    public static void reset() {
        ready = false;
        stale = true;
        VISIBLE.clear();
    }

    public static boolean isHidden(double x, double y, double z) {
        if (!ready) {
            return false;
        }
        int sectionY = SectionPos.blockToSectionCoord(Mth.floor(y));
        if (sectionY < minSectionY || sectionY > maxSectionY) {
            return false;
        }
        return !VISIBLE.contains(SectionPos.asLong(SectionPos.blockToSectionCoord(Mth.floor(x)), sectionY, SectionPos.blockToSectionCoord(Mth.floor(z))));
    }
}
