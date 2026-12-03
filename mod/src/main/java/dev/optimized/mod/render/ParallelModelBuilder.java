package dev.optimized.mod.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.optimized.mod.mixin.client.ByteBufferBuilderAccessor;
import dev.optimized.mod.mixin.client.ModelPartAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Feature {@code parallel_models}: builds the vertices of entity models on several threads.
 *
 * <p>Vanilla prepares every model submit on the render thread: pose the model ({@code setupAnim}), walk its part
 * tree, and transform and write every vertex of every cube — the last step is most of the cost. Models are shared
 * between all entities of a type and posing mutates them, so only the posing must stay sequential. Here:
 * <ol>
 *   <li>render thread, in submit order: pose the model and record, for each part that vanilla would draw, its cube
 *       list and its final pose matrix (the same tree walk as {@code ModelPart.render});</li>
 *   <li>worker threads and the render thread, each on a contiguous slice of submits with its own byte buffer: compile
 *       the recorded cubes with the recorded poses into one mesh per submit (cubes are immutable after baking);</li>
 *   <li>render thread, in submit order: hand each mesh to the draw vanilla's own selection logic picks for the
 *       submit's render type.</li>
 * </ol>
 * The draws end up with exactly vanilla's vertex bytes in vanilla's order (checked with
 * {@code -Doptimized.debug.verifyModels=true}). Groups with connected primitives (strips) are left to vanilla.
 */
public final class ParallelModelBuilder {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    /**
     * Helper threads: the cores left after the render thread, the integrated server thread and one more for chunk
     * building and the system (4 on a 6-core/12-thread CPU, 1 on a 4-core one), at most 4.
     */
    private static final int HELPERS = Math.clamp(Integer.getInteger("optimized.modelThreads",
            Runtime.getRuntime().availableProcessors() - 3), 1, 8);
    private static final int SLICES = HELPERS + 1;
    /**
     * With a single helper the hand-off costs about as much as it saves (measured on a 4-core machine), so the
     * feature only runs where at least two cores are free, unless the thread count is set explicitly.
     */
    private static final boolean AVAILABLE = HELPERS >= 2 || Integer.getInteger("optimized.modelThreads") != null;
    /** Below this many recorded parts the hand-off costs more than it saves. */
    private static final int MIN_PARTS = 48;
    private static final int INITIAL_BUFFER = 256 * 1024;
    public static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyModels");

    private static @Nullable ParallelModelBuilder instance;

    private final ForkJoinPool pool;
    private final ByteBufferBuilder[] buffers = new ByteBufferBuilder[SLICES];
    private final PoseStack poseStack = new PoseStack();
    private PoseStack.Pose[] poses = new PoseStack.Pose[0];
    private Object[] cubes = new Object[0];
    private int parts;
    private int[] firstPart = new int[0];
    private MeshData[] meshes = new MeshData[0];
    private boolean[] runEnd = new boolean[0];
    private long groups;
    private long verified;
    private long mismatches;

    private ParallelModelBuilder() {
        AtomicInteger counter = new AtomicInteger();
        this.pool = new ForkJoinPool(HELPERS, p -> {
            ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
            thread.setName("Optimized-Models-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }, null, false);
        for (int i = 0; i < SLICES; i++) {
            this.buffers[i] = new ByteBufferBuilder(INITIAL_BUFFER);
        }
    }

    /** Whether this machine has enough free cores for the parallel path. */
    public static boolean available() {
        return AVAILABLE;
    }

    /** Render thread only. */
    public static ParallelModelBuilder get() {
        ParallelModelBuilder builder = instance;
        if (builder == null) {
            builder = new ParallelModelBuilder();
            instance = builder;
            LOGGER.info("Parallel model building with {} helper threads", HELPERS);
        }
        return builder;
    }

    /**
     * Poses and builds all submits of a group. Returns false (nothing done, models untouched) if the group is not
     * suitable; otherwise {@link #mesh(int)} holds the geometry of each submit until {@link #release()}.
     */
    public boolean build(List<ModelFeatureRenderer.Submit<?>> submits) {
        int count = submits.size();
        for (ModelFeatureRenderer.Submit<?> submit : submits) {
            if (submit.renderType().primitiveTopology().connectedPrimitives) {
                return false;
            }
        }
        if (this.firstPart.length < count + 1) {
            this.firstPart = new int[Math.max(count + 1, this.firstPart.length * 2)];
            this.meshes = new MeshData[this.firstPart.length];
            this.runEnd = new boolean[this.firstPart.length];
        }
        if (DebugTimings.ENABLED && ++this.groups % 20 == 0) {
            StringBuilder line = new StringBuilder("Parallel model buffers:");
            for (ByteBufferBuilder buffer : this.buffers) {
                ByteBufferBuilderAccessor accessor = (ByteBufferBuilderAccessor) (Object) buffer;
                line.append(' ').append(accessor.optimized$capacity() / 1024).append("K/").append(accessor.optimized$resultCount());
            }
            line.append(" slices ").append(this.sliceNanos.getAndSet(0) / 1000 / 20).append(" µs/group, ")
                    .append(this.sliceVertices.getAndSet(0) / 20).append(" vertices/group");
            LOGGER.info(line.toString());
        }
        this.parts = 0;
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.MODEL_POSE);
        }
        for (int i = 0; i < count; i++) {
            this.firstPart[i] = this.parts;
            this.record(submits.get(i));
        }
        this.firstPart[count] = this.parts;
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.MODEL_POSE);
            DebugTimings.begin(DebugTimings.Phase.MODEL_COMPILE);
        }

        if (this.parts < MIN_PARTS) {
            // Too small to be worth it, but the models are already posed: compile on this thread.
            this.compileSlice(submits, 0, count, 0);
        } else {
            this.compileInParallel(submits, count);
        }
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.MODEL_COMPILE);
        }
        if (VERIFY && ++this.groups % 50 == 0) {
            this.verify(submits);
        }
        return true;
    }

    public @Nullable MeshData mesh(int submit) {
        return this.meshes[submit];
    }

    /** Drops the references to the meshes (they now belong to the draws, which free them after upload). */
    public void release(int count) {
        Arrays.fill(this.meshes, 0, count, null);
        Arrays.fill(this.cubes, 0, this.parts, null);
    }

    private <S> void record(ModelFeatureRenderer.Submit<S> submit) {
        this.poseStack.last().set(submit.pose());
        submit.model().setupAnim(submit.state());
        this.walk(submit.model().root());
    }

    /** Same traversal and conditions as {@code ModelPart.render}, recording instead of compiling. */
    private void walk(ModelPart part) {
        if (!part.visible) {
            return;
        }
        ModelPartAccessor accessor = (ModelPartAccessor) (Object) part;
        List<ModelPart.Cube> partCubes = accessor.optimized$cubes();
        java.util.Map<String, ModelPart> children = accessor.optimized$children();
        if (partCubes.isEmpty() && children.isEmpty()) {
            return;
        }
        this.poseStack.pushPose();
        part.translateAndRotate(this.poseStack);
        if (!part.skipDraw && !partCubes.isEmpty()) {
            this.addPart(partCubes, this.poseStack.last());
        }
        for (ModelPart child : children.values()) {
            this.walk(child);
        }
        this.poseStack.popPose();
    }

    private void addPart(List<ModelPart.Cube> partCubes, PoseStack.Pose pose) {
        int index = this.parts++;
        if (index == this.poses.length) {
            int capacity = Math.max(256, this.poses.length * 2);
            this.poses = Arrays.copyOf(this.poses, capacity);
            this.cubes = Arrays.copyOf(this.cubes, capacity);
        }
        PoseStack.Pose slot = this.poses[index];
        if (slot == null) {
            this.poses[index] = pose.copy();
        } else {
            slot.set(pose);
        }
        this.cubes[index] = partCubes;
    }

    private void compileInParallel(List<ModelFeatureRenderer.Submit<?>> submits, int count) {
        // Contiguous slices with about the same number of parts each.
        int[] sliceStart = new int[SLICES + 1];
        int submit = 0;
        for (int slice = 1; slice < SLICES; slice++) {
            int targetParts = (int) ((long) this.parts * slice / SLICES);
            while (submit < count && this.firstPart[submit] < targetParts) {
                submit++;
            }
            sliceStart[slice] = submit;
        }
        sliceStart[SLICES] = count;
        ForkJoinTask<?>[] tasks = new ForkJoinTask<?>[SLICES];
        for (int slice = 1; slice < SLICES; slice++) {
            int from = sliceStart[slice];
            int to = sliceStart[slice + 1];
            if (from < to) {
                int buffer = slice;
                tasks[slice] = this.pool.submit(() -> this.compileSlice(submits, from, to, buffer));
            }
        }
        this.compileSlice(submits, sliceStart[0], sliceStart[1], 0);
        for (int slice = 1; slice < SLICES; slice++) {
            if (tasks[slice] != null) {
                tasks[slice].join(); // rethrows a worker's failure on the render thread
            }
        }
    }

    private final java.util.concurrent.atomic.AtomicLong sliceNanos = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong sliceVertices = new java.util.concurrent.atomic.AtomicLong();

    /**
     * Compiles submits {@code from..to-1} into the given buffer. Consecutive submits with the same render type that
     * vanilla would write into the same draw (consolidatable types) share one mesh, stored at the last submit of the
     * run; the other submits of the run get no mesh. The draw content is the same, with far fewer pieces to copy.
     */
    private void compileSlice(List<ModelFeatureRenderer.Submit<?>> submits, int from, int to, int bufferIndex) {
        long sliceStart = DebugTimings.ENABLED ? System.nanoTime() : 0L;
        ByteBufferBuilder buffer = this.buffers[bufferIndex];
        BufferBuilder builder = null;
        RenderType runType = null;
        for (int i = from; i < to; i++) {
            ModelFeatureRenderer.Submit<?> submit = submits.get(i);
            RenderType renderType = submit.renderType();
            if (builder != null && (renderType != runType || !renderType.canConsolidateConsecutiveGeometry())) {
                this.finishRun(builder, i - 1);
                builder = null;
            }
            if (builder == null) {
                builder = new BufferBuilder(buffer, renderType.primitiveTopology(), renderType.format());
                runType = renderType;
            }
            this.meshes[i] = null;
            this.runEnd[i] = false;
            VertexConsumer consumer = wrap(builder, submit);
            int light = submit.lightCoords();
            int overlay = submit.overlayCoords();
            int color = submit.tintedColor();
            for (int part = this.firstPart[i]; part < this.firstPart[i + 1]; part++) {
                PoseStack.Pose pose = this.poses[part];
                @SuppressWarnings("unchecked")
                List<ModelPart.Cube> partCubes = (List<ModelPart.Cube>) this.cubes[part];
                for (ModelPart.Cube cube : partCubes) {
                    cube.compile(pose, consumer, light, overlay, color);
                }
            }
        }
        if (builder != null) {
            this.finishRun(builder, to - 1);
        }
        if (DebugTimings.ENABLED) {
            this.sliceNanos.addAndGet(System.nanoTime() - sliceStart);
        }
    }

    private void finishRun(BufferBuilder builder, int lastSubmit) {
        MeshData mesh = builder.build();
        this.meshes[lastSubmit] = mesh;
        this.runEnd[lastSubmit] = true;
        if (DebugTimings.ENABLED && mesh != null) {
            this.sliceVertices.addAndGet(mesh.drawState().vertexCount());
        }
    }

    /** The vertex consumer vanilla's {@code ModelFeatureRenderer.prepareModel} writes through. */
    private static VertexConsumer wrap(VertexConsumer buffer, ModelFeatureRenderer.Submit<?> submit) {
        if (submit.sheetedDecalPose() != null) {
            return new SheetedDecalTextureGenerator(buffer, submit.sheetedDecalPose(), 1.0F);
        } else if (submit.uvMapping() != null) {
            return submit.uvMapping().wrap(buffer);
        }
        return buffer;
    }

    /** Debug: rebuilds each run of submits the vanilla way and compares the bytes. */
    private void verify(List<ModelFeatureRenderer.Submit<?>> submits) {
        try (ByteBufferBuilder scratch = new ByteBufferBuilder(INITIAL_BUFFER)) {
            int runStart = 0;
            for (int i = 0; i < submits.size(); i++) {
                if (!this.runEnd[i]) {
                    continue;
                }
                MeshData expected = vanilla(submits, runStart, i + 1, scratch);
                MeshData actual = this.meshes[i];
                runStart = i + 1;
                boolean same;
                String detail = "";
                if (expected == null || actual == null) {
                    same = expected == actual;
                    detail = "expected " + expected + ", actual " + actual;
                } else {
                    ByteBuffer a = expected.vertexBuffer();
                    ByteBuffer b = actual.vertexBuffer();
                    int at = mismatchIgnoringPadding(a, b, expected.drawState().format());
                    same = at < 0 && expected.drawState().equals(actual.drawState());
                    if (!same) {
                        detail = "sizes " + a.remaining() + "/" + b.remaining() + ", first difference at byte " + at
                                + ", states " + expected.drawState() + " / " + actual.drawState();
                    }
                }
                if (expected != null) {
                    expected.close();
                }
                this.verified++;
                if (!same) {
                    this.mismatches++;
                    if (this.mismatches <= 5) {
                        LOGGER.error("Parallel model mismatch for {}: {}", submits.get(i).model().getClass().getName(), detail);
                    }
                }
            }
        }
        LOGGER.info("Parallel models verified {} runs, {} mismatches", this.verified, this.mismatches);
    }

    /**
     * First differing byte, or -1. The fourth byte of an RGBA8 normal is padding that {@code BufferBuilder} never
     * writes (it keeps whatever the memory held, in vanilla too), so it is skipped.
     */
    private static int mismatchIgnoringPadding(ByteBuffer a, ByteBuffer b, com.mojang.renderpearl.api.vertex.VertexFormat format) {
        if (a.remaining() != b.remaining()) {
            return Math.min(a.remaining(), b.remaining());
        }
        com.mojang.renderpearl.api.vertex.VertexFormatElement normal = format.getElement("Normal");
        int padding = normal != null ? normal.offset() + 3 : -1;
        int vertexSize = format.getVertexSize();
        for (int i = 0; i < a.remaining(); i++) {
            if (i % vertexSize != padding && a.get(a.position() + i) != b.get(b.position() + i)) {
                return i;
            }
        }
        return -1;
    }

    /** Vanilla's {@code prepareModel} for submits {@code from..to-1}, all written into one builder. */
    private static @Nullable MeshData vanilla(List<ModelFeatureRenderer.Submit<?>> submits, int from, int to, ByteBufferBuilder scratch) {
        RenderType type = submits.get(from).renderType();
        BufferBuilder builder = new BufferBuilder(scratch, type.primitiveTopology(), type.format());
        for (int i = from; i < to; i++) {
            vanillaInto(submits.get(i), builder);
        }
        return builder.build();
    }

    private static <S> void vanillaInto(ModelFeatureRenderer.Submit<S> submit, BufferBuilder builder) {
        PoseStack stack = new PoseStack();
        stack.last().set(submit.pose());
        VertexConsumer consumer = wrap(builder, submit);
        submit.model().setupAnim(submit.state());
        submit.model().renderToBuffer(stack, consumer, submit.lightCoords(), submit.overlayCoords(), submit.tintedColor());
    }
}
