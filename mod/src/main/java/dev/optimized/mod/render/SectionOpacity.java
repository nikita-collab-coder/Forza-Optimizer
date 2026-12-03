package dev.optimized.mod.render;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Which blocks of each section are full opaque blocks ({@code isSolidRender}), as seen by the last section compile.
 * Section compile threads write it, the occlusion culling thread reads it; nobody reads the live world from another
 * thread. The bits come from the copy of the world the compiler meshes (the same data VisGraph uses), so the culler
 * sees exactly what the drawn chunk meshes show.
 *
 * <p>Results of an older compile never replace those of a newer one (ordered by compile task start time), and
 * {@link #clear()} rejects results of compiles that started before it (level change, F3+A).
 */
public final class SectionOpacity {
    /** All 4096 blocks opaque. */
    public static final long[] FULL = new long[0];
    /** No opaque block. */
    public static final long[] NONE = new long[0];

    private static final ConcurrentHashMap<Long, Entry> SECTIONS = new ConcurrentHashMap<>();
    private static volatile long epoch = Long.MIN_VALUE;

    private record Entry(long compileStart, long[] bits) {
    }

    private SectionOpacity() {
    }

    /**
     * Records the opacity of a compiled section. {@code bits} is the 4096-bit set indexed like VisGraph
     * ({@code x | z << 4 | y << 8}), or {@link #FULL} / {@link #NONE}.
     */
    public static void put(long sectionNode, long compileStart, long[] bits) {
        if (compileStart < epoch) {
            return;
        }
        Entry entry = new Entry(compileStart, bits);
        SECTIONS.merge(sectionNode, entry, (old, now) -> old.compileStart > now.compileStart ? old : now);
    }

    /** Opacity bits of a section, or null if it was never compiled (treated as transparent). */
    public static long @Nullable [] get(long sectionNode) {
        Entry entry = SECTIONS.get(sectionNode);
        return entry != null ? entry.bits : null;
    }

    public static void clear() {
        epoch = Util.getNanos();
        SECTIONS.clear();
    }

    /** Whether the block at section-local coordinates is opaque in the given bits. */
    public static boolean isOpaque(long @Nullable [] bits, int localX, int localY, int localZ) {
        if (bits == null || bits == NONE) {
            return false;
        }
        if (bits == FULL) {
            return true;
        }
        int index = localX | localZ << 4 | localY << 8;
        int word = index >>> 6;
        return word < bits.length && (bits[word] & (1L << index)) != 0;
    }
}
