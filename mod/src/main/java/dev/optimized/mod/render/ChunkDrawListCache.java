package dev.optimized.mod.render;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Frame-to-frame cache of the chunk draw lists built by {@code LevelRenderer.extractSectionDrawGroups}.
 *
 * <p>The idea, as used by Sodium's render lists: the list of draws only depends on which sections are visible (and
 * in which order), their meshes, and where those meshes live in the GPU buffers. While none of that changes —
 * standing still, or moving inside the same frustum membership — the previous frame's lists are reused instead of
 * walking every section and layer again. The per-section fade-in value is the one time-dependent input; it is
 * recomputed every frame. Render thread only (called under the section dispatcher's copy lock).
 */
public final class ChunkDrawListCache {
    private boolean valid;
    private boolean respectTranslucentOrder;
    private long generation;
    private long cameraKey;
    /** Incremented on every successful capture: identifies the exact lists held. */
    private long version;
    private SectionRenderDispatcher.RenderSection[] sections = new SectionRenderDispatcher.RenderSection[0];
    private SectionMesh[] meshes = new SectionMesh[0];
    private long[] nodes = new long[0];
    private int sectionCount;
    private final List<List<Object>> groupsPerLayer = new ArrayList<>();
    private final List<DynamicGpuData.ChunkSectionInfo> infos = new ArrayList<>();
    private final List<SectionRenderDispatcher.RenderSection> infoSections = new ArrayList<>();
    private int largestIndexCount;

    /** Debug: when set, cache hits are rebuilt by vanilla and compared ({@code -Doptimized.debug.verifyDrawLists=true}). */
    public static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyDrawLists");
    private long verifiedHits;
    private long mismatches;

    /**
     * Part of the key that depends on the camera: with {@code face_culling} the lists contain only the facing groups
     * visible from the camera's block, so they are valid for that block only; without it, the camera does not matter.
     */
    public static long cameraKey(Vec3 camera) {
        return Feature.FACE_CULLING.enabled() ? BlockPos.asLong(Mth.floor(camera.x), Mth.floor(camera.y), Mth.floor(camera.z)) : Long.MIN_VALUE;
    }

    public void invalidate() {
        this.valid = false;
    }

    /** Version of the held lists, or -1 if nothing valid is held. */
    public long version() {
        return this.valid ? this.version : -1L;
    }

    /** Debug statistics (only collected with {@link #VERIFY}): why the cache missed. */
    public final long[] missReasons = new long[7];
    public static final String[] MISS_REASONS = {"invalid", "flag", "generation", "count", "section/order", "mesh/node", "camera"};

    /** True if the lists captured last time are exactly what vanilla would build now. */
    public boolean matches(boolean respectTranslucentOrder, ObjectArrayList<SectionRenderDispatcher.RenderSection> visible, long generation,
                           long cameraKey) {
        int reason = -1;
        if (!this.valid) {
            reason = 0;
        } else if (this.respectTranslucentOrder != respectTranslucentOrder) {
            reason = 1;
        } else if (this.generation != generation) {
            reason = 2;
        } else if (this.sectionCount != visible.size()) {
            reason = 3;
        } else if (this.cameraKey != cameraKey) {
            reason = 6;
        } else {
            Object[] current = visible.elements(); // backing array is Object[] (list created with a capacity)
            for (int i = 0; i < this.sectionCount; i++) {
                SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) current[i];
                if (section != this.sections[i]) {
                    reason = 4;
                    break;
                }
                if (section.getSectionMesh() != this.meshes[i] || section.getSectionNode() != this.nodes[i]) {
                    reason = 5;
                    break;
                }
            }
        }
        if (reason >= 0 && VERIFY) {
            this.missReasons[reason]++;
        }
        return reason < 0;
    }

    /** Fills the caller's (empty) output collections from the cache; refreshes fade-in values. */
    public int fill(List<DynamicGpuData.ChunkSectionInfo> sectionInfos, Map<ChunkSectionLayer, List<Object>> drawGroups,
                    long now, long fadeDuration) {
        for (int k = 0; k < this.infos.size(); k++) {
            DynamicGpuData.ChunkSectionInfo info = this.infos.get(k);
            float visibility = this.infoSections.get(k).getVisibility(now, fadeDuration);
            if (visibility != info.visibility()) {
                this.infos.set(k, new DynamicGpuData.ChunkSectionInfo(info.x(), info.y(), info.z(), visibility));
            }
        }
        sectionInfos.addAll(this.infos);
        for (int l = 0; l < Layers.all().length; l++) {
            drawGroups.get(Layers.all()[l]).addAll(this.groupsPerLayer.get(l));
        }
        return this.largestIndexCount;
    }

    /**
     * Debug verification: compares what vanilla just built with what the cache would have returned (call before
     * {@link #capture}). Returns a description of the first difference, or null.
     */
    public String verify(List<DynamicGpuData.ChunkSectionInfo> sectionInfos, Map<ChunkSectionLayer, List<Object>> drawGroups,
                         int largestIndexCount, long now, long fadeDuration) {
        List<DynamicGpuData.ChunkSectionInfo> expectedInfos = new ArrayList<>();
        java.util.EnumMap<ChunkSectionLayer, List<Object>> expectedGroups = new java.util.EnumMap<>(ChunkSectionLayer.class);
        for (ChunkSectionLayer layer : Layers.all()) {
            expectedGroups.put(layer, new ArrayList<>());
        }
        int expectedLargest = fill(expectedInfos, expectedGroups, now, fadeDuration);
        String problem = null;
        if (expectedLargest != largestIndexCount) {
            problem = "largestIndexCount " + expectedLargest + " != " + largestIndexCount;
        } else if (expectedInfos.size() != sectionInfos.size()) {
            problem = "section info count " + expectedInfos.size() + " != " + sectionInfos.size();
        } else if (!expectedInfos.equals(sectionInfos)) {
            for (int i = 0; i < expectedInfos.size() && problem == null; i++) {
                DynamicGpuData.ChunkSectionInfo e = expectedInfos.get(i);
                DynamicGpuData.ChunkSectionInfo a = sectionInfos.get(i);
                boolean samePosition = e.x() == a.x() && e.y() == a.y() && e.z() == a.z();
                // Fade-in values depend on the exact millisecond of the two computations; a fading section may
                // differ slightly. Anything else is a real mismatch.
                boolean fadeTiming = samePosition && (e.visibility() < 1.0F || a.visibility() < 1.0F)
                        && Math.abs(e.visibility() - a.visibility()) < 0.05F;
                if (!samePosition || (!fadeTiming && e.visibility() != a.visibility())) {
                    problem = "section info #" + i + " differs: cached " + e + " vs vanilla " + a;
                }
            }
        } else {
            for (ChunkSectionLayer layer : Layers.all()) {
                if (!expectedGroups.get(layer).equals(drawGroups.get(layer))) {
                    problem = "draw groups of " + layer + " differ";
                    break;
                }
            }
        }
        this.verifiedHits++;
        if (problem != null) {
            this.mismatches++;
        }
        return problem;
    }

    public long verifiedHits() {
        return verifiedHits;
    }

    public long mismatches() {
        return mismatches;
    }

    /**
     * Records what vanilla just built. Not cached (left invalid) if the buffers changed while it was building or the
     * section-to-info mapping cannot be reconstructed.
     */
    public void capture(boolean respectTranslucentOrder, ObjectArrayList<SectionRenderDispatcher.RenderSection> visible,
                        long generationBefore, long cameraKey, long generationAfter, List<DynamicGpuData.ChunkSectionInfo> sectionInfos,
                        Map<ChunkSectionLayer, List<Object>> drawGroups, int largestIndexCount) {
        this.valid = false;
        if (generationBefore != generationAfter) {
            return;
        }
        int n = visible.size();
        if (this.sections.length < n) {
            int capacity = Math.max(n, this.sections.length * 2);
            this.sections = new SectionRenderDispatcher.RenderSection[capacity];
            this.meshes = new SectionMesh[capacity];
            this.nodes = new long[capacity];
        }
        this.infoSections.clear();
        Object[] current = visible.elements(); // backing array is Object[] (list created with a capacity)
        int k = 0;
        for (int i = 0; i < n; i++) {
            SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) current[i];
            this.sections[i] = section;
            this.meshes[i] = section.getSectionMesh();
            this.nodes[i] = section.getSectionNode();
            if (k < sectionInfos.size()) {
                DynamicGpuData.ChunkSectionInfo info = sectionInfos.get(k);
                BlockPos origin = section.getRenderOrigin();
                if (info.x() == origin.getX() && info.y() == origin.getY() && info.z() == origin.getZ()) {
                    this.infoSections.add(section);
                    k++;
                }
            }
        }
        for (int i = n; i < this.sectionCount; i++) {
            this.sections[i] = null;
            this.meshes[i] = null;
        }
        if (k != sectionInfos.size()) {
            return; // could not map every info back to its section
        }
        this.sectionCount = n;
        this.infos.clear();
        this.infos.addAll(sectionInfos);
        this.groupsPerLayer.clear();
        for (ChunkSectionLayer layer : Layers.all()) {
            this.groupsPerLayer.add(new ArrayList<>(drawGroups.get(layer)));
        }
        this.largestIndexCount = largestIndexCount;
        this.respectTranslucentOrder = respectTranslucentOrder;
        this.generation = generationBefore;
        this.cameraKey = cameraKey;
        this.version++;
        this.valid = true;
    }
}
