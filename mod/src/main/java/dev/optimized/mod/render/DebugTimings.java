package dev.optimized.mod.render;

import dev.optimized.mod.mixin.client.DebugClientLevelAccessor;
import dev.optimized.mod.mixin.client.DebugLevelRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import dev.optimized.mod.mixin.client.DebugPacketListenerAccessor;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Debug-only frame phase timers ({@code -Doptimized.debug.timing=true}): average microseconds per frame of Java-only
 * phases, logged every {@value #REPORT_EVERY} frames. Lets small CPU savings be measured precisely on machines where
 * the GPU (or a software rasterizer) dominates the frame time. Render thread only.
 */
public final class DebugTimings {
    public static final boolean ENABLED = Boolean.getBoolean("optimized.debug.timing");
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final int REPORT_EVERY = 100;
    /**
     * {@code -Doptimized.debug.chunkload=true}: every 250 ms, the loaded client chunks and the sections waiting to be
     * compiled — how long the world takes to appear after a teleport or while flying.
     */
    private static final boolean CHUNK_LOAD = Boolean.getBoolean("optimized.debug.chunkload");
    private static long lastChunkLoadReport;

    /** The {@code MODEL_*} phases are parts of {@code PREPARE_FEATURES} (feature {@code parallel_models}). */
    public enum Phase {
        EXTRACT, SUBMIT, PREPARE_FEATURES, CHUNK_LISTS, MODEL_POSE, MODEL_COMPILE, MODEL_MERGE, LOD_PREPARE,
        /** Network packets handled on the render thread (new chunks, block changes, entities). */
        PACKETS,
        /** Client ticks (20 per second): entities, particles, ambient effects. */
        CLIENT_TICK,
        /** Client light updates of the frame (pending light data of new chunks, block changes). */
        LIGHT,
        /** Finished section meshes copied to the GPU. */
        TERRAIN_UPLOAD,
        /** Part of LIGHT: queued light data of new chunks applied ({@code pollLightUpdates}). */
        LIGHT_QUEUE,
        /** Part of EXTRACT: block data of changed sections copied for their rebuild ({@code sectionUpdates}). */
        SECTION_UPDATES,
        /** Part of EXTRACT: visible entities and block entities extracted. */
        EXTRACT_ENTITIES
    }

    private static final long[] TOTAL = new long[Phase.values().length];
    private static final long[] START = new long[Phase.values().length];
    /** Time of each phase in the current frame, and the worst frame of the interval: a phase that hitches shows here. */
    private static final long[] FRAME = new long[Phase.values().length];
    private static final long[] WORST = new long[Phase.values().length];
    private static long frames;
    /** Frame-to-frame time: slow frames (stutter) are what averages hide. */
    private static long lastFrameNanos;
    private static long slowFrames;
    private static long verySlowFrames;
    private static long worstFrameNanos;
    private static long intervalNanos;
    /**
     * CPU time the render thread itself used per frame (waiting for the GPU or for a processor core excluded): the
     * work a faster graphics card does not remove.
     */
    private static final java.lang.management.ThreadMXBean THREADS = java.lang.management.ManagementFactory.getThreadMXBean();
    private static long lastCpuNanos;
    private static long intervalCpuNanos;
    private static long worstCpuNanos;
    /** Frames whose render-thread CPU time alone exceeds 16.7 / 33 ms (below 60 / 30 FPS on any graphics card). */
    private static long cpuOver16;
    private static long cpuOver33;

    private DebugTimings() {
    }

    public static void begin(Phase phase) {
        START[phase.ordinal()] = System.nanoTime();
    }

    public static void end(Phase phase) {
        long time = System.nanoTime() - START[phase.ordinal()];
        TOTAL[phase.ordinal()] += time;
        FRAME[phase.ordinal()] += time;
    }

    /** Called once per frame (end of extraction). */
    public static void frame() {
        long now = System.nanoTime();
        if (lastFrameNanos != 0L) {
            long frame = now - lastFrameNanos;
            intervalNanos += frame;
            worstFrameNanos = Math.max(worstFrameNanos, frame);
            if (frame > 100_000_000L) {
                verySlowFrames++;
            } else if (frame > 50_000_000L) {
                slowFrames++;
            }
        }
        lastFrameNanos = now;
        long cpu = THREADS.getCurrentThreadCpuTime();
        if (lastCpuNanos != 0L) {
            long frameCpu = cpu - lastCpuNanos;
            intervalCpuNanos += frameCpu;
            worstCpuNanos = Math.max(worstCpuNanos, frameCpu);
            if (frameCpu > 33_333_333L) {
                cpuOver33++;
            } else if (frameCpu > 16_666_666L) {
                cpuOver16++;
            }
        }
        lastCpuNanos = cpu;
        if (CHUNK_LOAD && now - lastChunkLoadReport > 250_000_000L) {
            lastChunkLoadReport = now;
            reportChunkLoad();
        }
        for (int i = 0; i < FRAME.length; i++) {
            WORST[i] = Math.max(WORST[i], FRAME[i]);
            FRAME[i] = 0L;
        }
        if (++frames % REPORT_EVERY == 0) {
            StringBuilder line = new StringBuilder("Frame timings (µs/frame over ").append(REPORT_EVERY).append(" frames):");
            for (Phase phase : Phase.values()) {
                line.append(' ').append(phase.name().toLowerCase()).append('=').append(TOTAL[phase.ordinal()] / 1000 / REPORT_EVERY);
                TOTAL[phase.ordinal()] = 0;
            }
            line.append(" | worst frame:");
            for (Phase phase : Phase.values()) {
                line.append(' ').append(phase.name().toLowerCase()).append('=').append(WORST[phase.ordinal()] / 1000);
                WORST[phase.ordinal()] = 0;
            }
            line.append(" | frame avg=").append(intervalNanos / 1000 / REPORT_EVERY).append("µs worst=").append(worstFrameNanos / 1000)
                    .append("µs >50ms=").append(slowFrames).append(" >100ms=").append(verySlowFrames)
                    .append(" | cpu avg=").append(intervalCpuNanos / 1000 / REPORT_EVERY).append("µs worst=").append(worstCpuNanos / 1000)
                    .append("µs >16ms=").append(cpuOver16).append(" >33ms=").append(cpuOver33);
            intervalCpuNanos = 0L;
            worstCpuNanos = 0L;
            cpuOver16 = 0L;
            cpuOver33 = 0L;
            intervalNanos = 0L;
            worstFrameNanos = 0L;
            slowFrames = 0L;
            verySlowFrames = 0L;
            LOGGER.info(line.toString());
        }
    }

    /**
     * Chunks within the render distance of the camera that the client has, of all chunks in that square, and how many
     * of the sections chosen for drawing still have no mesh (the world is there but not drawn yet).
     */
    private static void reportChunkLoad() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        int radius = minecraft.options.getEffectiveRenderDistance();
        BlockPos camera = minecraft.gameRenderer.mainCamera().blockPosition();
        int centerX = camera.getX() >> 4;
        int centerZ = camera.getZ() >> 4;
        int present = 0;
        for (int z = centerZ - radius; z <= centerZ + radius; z++) {
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
                    present++;
                }
            }
        }
        int uncompiled = 0;
        int waiting = 0;
        for (SectionRenderDispatcher.RenderSection section : minecraft.levelRenderer.visibleSections()) {
            if (section.getSectionMesh() == CompiledSectionMesh.UNCOMPILED) {
                uncompiled++;
                if (!neighborsReady(level, section.getSectionNode())) {
                    waiting++;
                }
            }
        }
        SectionRenderDispatcher dispatcher = ((DebugLevelRendererAccessor) minecraft.levelRenderer).optimized$sectionRenderDispatcher();
        int side = 2 * radius + 1;
        ClientPacketListener connection = minecraft.getConnection();
        float rate = connection == null ? 0.0F : ((DebugPacketListenerAccessor) connection).optimized$chunkBatchSizeCalculator().getDesiredChunksPerTick();
        LOGGER.info("Chunk load: chunks={}/{} uncompiled={} waiting={} queue={} light={} rate={}", present, side * side, uncompiled, waiting,
                dispatcher == null ? -1 : dispatcher.getCompileQueueSize(), ((DebugClientLevelAccessor) level).optimized$lightUpdateQueue().size(),
                String.format(java.util.Locale.ROOT, "%.2f", rate));
    }

    /** The condition vanilla compiles a new section under: the 8 neighbouring chunks are there and lit. */
    private static boolean neighborsReady(ClientLevel level, long sectionNode) {
        int x = SectionPos.x(sectionNode);
        int z = SectionPos.z(sectionNode);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx != 0 || dz != 0) && (level.getChunkSource().getChunk(x + dx, z + dz, ChunkStatus.FULL, false) == null
                        || !level.getLightEngine().lightOnInColumn(SectionPos.asLong(x + dx, 0, z + dz)))) {
                    return false;
                }
            }
        }
        return true;
    }
}
