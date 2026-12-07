package dev.optimized.mod.lod;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.config.OptimizedConfig;
import dev.optimized.mod.render.FogCulling;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Feature {@code lod} (idea from Voxy, own implementation): draws the simplified terrain of {@link LodStore} beyond
 * the render distance, up to {@link OptimizedConfig#lodDistance()} chunks. Terrain is meshed per region of
 * {@value LodStore#MESH_REGION_CHUNKS}×{@value LodStore#MESH_REGION_CHUNKS} chunks on the LOD threads, coarser the
 * further away the region is ({@link LodMesher}); the render thread only uploads finished meshes and draws them.
 *
 * <p>Everything that touches GPU memory (uploads, the per-region transforms, the parameter buffer) is done in
 * {@link #prepare} before the main pass starts; {@link #draw} only records draw calls into the open pass, right after
 * the opaque terrain. The fragment shader drops LOD fragments inside the render distance, where the real chunks are,
 * and the LOD depth is biased backwards so that the real terrain wins where both overlap at the edge.
 */
public final class LodRenderer {
    public static final LodRenderer INSTANCE = new LodRenderer();

    private static final BindGroupLayout LOD_INFO = BindGroupLayout.builder().withUniform("LodInfo", UniformType.UNIFORM_BUFFER).build();
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("optimized", "core/lod");
    public static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("optimized", "pipeline/lod"))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(LOD_INFO)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true, -1.0F, -10.0F))
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    private static final Identifier TEXTURED_SHADER = Identifier.fromNamespaceAndPath("optimized", "core/lod_textured");
    /** The near detail levels: block textures from the atlas, repeated once per block. */
    public static final RenderPipeline TEXTURED_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("optimized", "pipeline/lod_textured"))
            .withVertexShader(TEXTURED_SHADER)
            .withFragmentShader(TEXTURED_SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withBindGroupLayout(LOD_INFO)
            .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true, -1.0F, -10.0F))
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();
    /** Projection scale (cot of half the vertical field of view) at the default 70°: zooming in scales distances down. */
    private static final double DEFAULT_PROJECTION_SCALE = 1.0 / Math.tan(Math.toRadians(35.0));

    /** Mesh builds in flight at most; keeps the LOD threads from queueing work for regions the camera has left. */
    private static final int MAX_PENDING = 6;
    /** {@code -Doptimized.debug.lod}: logs draws and meshes every 300 frames. */
    private static final boolean DEBUG = Boolean.getBoolean("optimized.debug.lod");
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Optimized");
    /** Coarsest quadtree level: root nodes are 8·2^MAX_LEVEL chunks wide (2048 blocks). */
    private static final int MAX_LEVEL = 4;
    /** Frames a mesh stays after it was last drawn or requested. */
    private static final long UNUSED_FRAMES = 600;
    /**
     * Mesh bytes copied to the GPU per frame at most. A finished mesh is written into its buffer in pieces over as many
     * frames as it needs while the previous mesh keeps being drawn, so a burst of large coarse meshes never stalls a frame.
     */
    private static final int UPLOAD_BYTES_PER_FRAME = 1 << 20;
    /**
     * Bytes per buffer write. The backend stages a write in its pooled 512 KiB blocks only when it fits one; anything
     * larger gets a staging allocation of its own, created and freed again for that single copy — a driver memory
     * allocation per upload, which is what made big meshes hitch.
     */
    private static final int UPLOAD_PIECE_BYTES = 256 << 10;
    private static final int LOD_INFO_SIZE = 32;
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Vector4f WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);

    /** Mesh of one quadtree node. */
    private static final class RegionMesh {
        @Nullable GpuBuffer buffer;
        int quads;
        /** Data version the mesh was built from (-1: never built). */
        long version = -1;
        /** Current data version of the node's area, and the store change count it was computed at. */
        long dataVersion;
        long dataCheckedAt = -1;
        /** Being built, or built and being uploaded: no new build is started meanwhile. */
        boolean pending;
        boolean textured;
        long lastUsedFrame;

        boolean ready() {
            return this.version >= 0;
        }
    }

    private record Built(long key, @Nullable LodStore store, long version, LodMesher.Mesh mesh) {
    }

    /** A finished mesh on its way into a GPU buffer; {@code vertices} is native memory owned by the upload. */
    private static final class Upload {
        final RegionMesh mesh;
        final GpuBuffer target;
        final ByteBuffer vertices;
        final long version;
        final int quads;
        final boolean textured;
        int written;

        Upload(RegionMesh mesh, GpuBuffer target, ByteBuffer vertices, long version, int quads, boolean textured) {
            this.mesh = mesh;
            this.target = target;
            this.vertices = vertices;
            this.version = version;
            this.quads = quads;
            this.textured = textured;
        }

        void discard() {
            this.target.close();
            MemoryUtil.memFree(this.vertices);
        }
    }

    /**
     * What the quadtree walk depends on. The choice of nodes depends on the camera only horizontally, and moving within
     * one block cannot change it visibly (detail steps start 512 blocks out; real chunks reach a chunk past the render
     * distance). The frustum test and the camera offsets are still done every frame.
     */
    private record WalkKey(LodStore store, long changes, int blockX, int blockZ, double innerRadius, double outerRadius, double zoom,
                           long meshesVersion) {
    }

    private record Selected(int level, int nx, int nz, RegionMesh mesh) {
    }

    private record Draw(GpuBuffer buffer, int quads, boolean textured) {
    }

    private final Map<Long, RegionMesh> regions = new HashMap<>();
    private final ConcurrentLinkedQueue<Built> built = new ConcurrentLinkedQueue<>();
    private final ArrayDeque<Upload> uploads = new ArrayDeque<>();
    private final List<Draw> draws = new ArrayList<>();
    private final List<DynamicGpuData.Transform> transforms = new ArrayList<>();
    private GpuBufferSlice @Nullable [] transformSlices;
    private @Nullable LodStore meshedStore;
    private @Nullable GpuBuffer infoBuffer;
    private @Nullable GpuBuffer indexBuffer;
    private @Nullable IndexType indexType;
    private int pending;
    /** Bumped whenever a mesh is replaced or dropped: a remembered walk is reused only while this stays the same. */
    private long meshesVersion;
    /** Inputs of the last complete quadtree walk, or null if it must be walked again (see {@link #prepare}). */
    private @Nullable WalkKey lastWalk;
    /** Nodes the last walk chose to draw (before the frustum test), and every mesh it kept in use. */
    private final List<Selected> selected = new ArrayList<>();
    private final List<RegionMesh> touched = new ArrayList<>();
    /** Set during a walk when a mesh is out of date: builds are still to come, so the walk is not remembered. */
    private boolean walkIncomplete;
    /** Debug counters since the last debug line. */
    private int debugBuilds;
    private long debugUploadedBytes;
    private long lastSave;
    private long frame;

    private LodRenderer() {
    }

    /** Render thread, before the main pass is executed: uploads finished meshes and decides what is drawn. */
    public void prepare(CameraRenderState camera) {
        this.draws.clear();
        this.transforms.clear();
        this.transformSlices = null;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (Feature.LOD.enabled() && level != null && (LodStore.current() == null || LodStore.current().level() != level)) {
            LodStore.switchTo(level); // the feature was switched on in game
        }
        LodStore store = LodStore.current();
        if (store != this.meshedStore) {
            this.clearMeshes();
            this.meshedStore = store;
        }
        if (!Feature.LOD.enabled() || store == null || level == null || store.level() != level) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - this.lastSave > 30_000L) {
            this.lastSave = now;
            LodWorker.submit(store::saveDirty);
        }
        this.uploadFinished(store);

        double camX = camera.pos.x;
        double camY = camera.pos.y;
        double camZ = camera.pos.z;
        int regionBlocks = LodStore.MESH_REGION_CHUNKS * 16;
        double innerRadius = minecraft.options.getEffectiveRenderDistance() * 16.0;
        double outerRadius = OptimizedConfig.lodDistance() * 16.0;
        if (outerRadius <= innerRadius) {
            return;
        }
        LodColors.ensure();
        int camChunkX = Math.floorDiv((int) Math.floor(camX), 16);
        int camChunkZ = Math.floorDiv((int) Math.floor(camZ), 16);
        int chunkRadius = OptimizedConfig.lodDistance() + LodStore.MESH_REGION_CHUNKS;
        store.keepFilesAround(camChunkX - chunkRadius, camChunkZ - chunkRadius, camChunkX + chunkRadius, camChunkZ + chunkRadius);
        this.frame++;
        Traversal t = new Traversal(store, camera, camX, camY, camZ, innerRadius, outerRadius, level.getMinY(), level.getHeight(),
                // with a spyglass (or any narrower field of view) distant terrain looks closer: detail follows the on-screen size
                Math.max(1.0, Math.abs(camera.projectionMatrix.m11()) / DEFAULT_PROJECTION_SCALE));
        WalkKey key = new WalkKey(store, t.changes, (int) Math.floor(camX), (int) Math.floor(camZ), innerRadius, outerRadius, t.zoom,
                this.meshesVersion);
        if (key.equals(this.lastWalk) && this.built.isEmpty() && this.uploads.isEmpty() && this.pending == 0) {
            // nothing the walk depends on changed: draw the same nodes again
            for (RegionMesh mesh : this.touched) {
                mesh.lastUsedFrame = this.frame;
            }
            for (Selected node : this.selected) {
                this.emit(t, node.level, node.nx, node.nz, node.mesh);
            }
        } else {
            this.selected.clear();
            this.touched.clear();
            this.walkIncomplete = false;
            int rootBlocks = regionBlocks << MAX_LEVEL;
            int r0x = Math.floorDiv((int) Math.floor(camX - outerRadius), rootBlocks);
            int r1x = Math.floorDiv((int) Math.floor(camX + outerRadius), rootBlocks);
            int r0z = Math.floorDiv((int) Math.floor(camZ - outerRadius), rootBlocks);
            int r1z = Math.floorDiv((int) Math.floor(camZ + outerRadius), rootBlocks);
            for (int nz = r0z; nz <= r1z; nz++) {
                for (int nx = r0x; nx <= r1x; nx++) {
                    this.visit(t, MAX_LEVEL, nx, nz);
                }
            }
            this.lastWalk = this.walkIncomplete ? null : key;
        }
        int maxQuads = t.maxQuads;
        this.dropUnusedMeshes();
        if (DEBUG && this.frame % 300 == 0) {
            long quads = 0;
            for (Draw draw : this.draws) {
                quads += draw.quads;
            }
            LOGGER.info("LOD: {} draws ({} quads), {} meshes kept, {} builds pending, {} uploading; {} builds and {} KiB uploaded in 300 frames",
                    this.draws.size(), quads, this.regions.size(), this.pending, this.uploads.size(), this.debugBuilds, this.debugUploadedBytes >> 10);
            this.debugBuilds = 0;
            this.debugUploadedBytes = 0;
        }
        if (FogCulling.cullDistance(camera.fogData) <= innerRadius) {
            // feature fog_culling: all distant terrain is inside opaque fog; the walk above still keeps its meshes
            this.draws.clear();
            this.transforms.clear();
        }
        if (this.draws.isEmpty()) {
            return;
        }
        this.transformSlices = RenderSystem.getDynamicUniforms().writeTransforms(this.transforms.toArray(DynamicGpuData.Transform[]::new));
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        this.indexBuffer = indices.getBuffer(maxQuads * 6);
        this.indexType = indices.type();
        double cameraSectionY = Math.floor(camY / 16.0) * 16.0;
        this.writeInfo((float) innerRadius, brightness(minecraft, level), (float) (camY - cameraSectionY), minecraft.options.getEffectiveRenderDistance());
    }

    /** Render thread, inside the main pass after the opaque terrain. */
    public void draw(RenderPass renderPass) {
        GpuBufferSlice[] slices = this.transformSlices;
        if (slices == null || this.draws.isEmpty() || this.infoBuffer == null || this.indexBuffer == null || this.indexType == null) {
            return;
        }
        CompiledRenderPipeline plain = RenderSystem.getCompiledPipelineNullable(PIPELINE);
        CompiledRenderPipeline textured = RenderSystem.getCompiledPipelineNullable(TEXTURED_PIPELINE);
        if (plain == null || textured == null) {
            return; // a shader failed to compile; the game logged it as an optional pipeline
        }
        renderPass.pushDebugGroup(() -> "Optimized LOD");
        for (int pass = 0; pass < 2; pass++) {
            boolean texturedPass = pass == 1;
            renderPass.setPipeline(texturedPass ? textured : plain);
            renderPass.setUniform("LodInfo", this.infoBuffer);
            if (texturedPass) {
                Identifier atlasId = LodColors.atlas();
                if (atlasId == null) {
                    continue;
                }
                GpuTextureView atlas = Minecraft.getInstance().getTextureManager().getTexture(atlasId).getTextureView();
                renderPass.setUniform("Sampler0", atlas, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true));
            }
            renderPass.setIndexBuffer(this.indexBuffer, this.indexType);
            for (int i = 0; i < this.draws.size(); i++) {
                Draw draw = this.draws.get(i);
                if (draw.textured != texturedPass) {
                    continue;
                }
                renderPass.setUniform("DynamicTransforms", slices[i]);
                renderPass.setVertexBuffer(0, draw.buffer.slice());
                renderPass.drawIndexed(draw.quads * 6, 1, 0, 0, 0);
            }
        }
        renderPass.popDebugGroup();
    }

    /** Per-frame inputs of the quadtree walk. */
    private static final class Traversal {
        final LodStore store;
        final CameraRenderState camera;
        final double camX;
        final double camY;
        final double camZ;
        final double innerRadius;
        final double outerRadius;
        final int minY;
        final int height;
        final double zoom;
        final long changes;
        int maxQuads;

        Traversal(LodStore store, CameraRenderState camera, double camX, double camY, double camZ, double innerRadius, double outerRadius,
                  int minY, int height, double zoom) {
            this.store = store;
            this.camera = camera;
            this.camX = camX;
            this.camY = camY;
            this.camZ = camZ;
            this.innerRadius = innerRadius;
            this.outerRadius = outerRadius;
            this.minY = minY;
            this.height = height;
            this.zoom = zoom;
            this.changes = store.changes();
        }
    }

    /**
     * Visits a quadtree node: a node of level L is split while its nearest point is closer (zoom-corrected) than the
     * distance where level L-1 ends — 512 blocks for 2-block columns with textures, 1024 for 4-block columns with
     * textures, then untextured colours, twice as coarse per doubling. A node whose finer children are not built yet
     * is drawn itself meanwhile (and the other way round), so detail changes never leave holes.
     */
    private void visit(Traversal t, int level, int nx, int nz) {
        int size = (LodStore.MESH_REGION_CHUNKS * 16) << level;
        double x0 = (double) nx * size;
        double z0 = (double) nz * size;
        double near = Math.hypot(Math.max(0.0, Math.max(x0 - t.camX, t.camX - (x0 + size))), Math.max(0.0, Math.max(z0 - t.camZ, t.camZ - (z0 + size))));
        double far = Math.hypot(Math.max(Math.abs(x0 - t.camX), Math.abs(x0 + size - t.camX)), Math.max(Math.abs(z0 - t.camZ), Math.abs(z0 + size - t.camZ)));
        if (near > t.outerRadius || far < t.innerRadius) {
            return; // entirely beyond the LOD distance, or entirely covered by real chunks
        }
        boolean split = level > 0 && near / t.zoom < (512 << (level - 1));
        if (split) {
            boolean childrenReady = true;
            for (int i = 0; i < 4; i++) {
                childrenReady &= this.nodeReady(t, level - 1, 2 * nx + (i & 1), 2 * nz + (i >> 1));
            }
            RegionMesh own = this.regions.get(key(level, nx, nz));
            if (childrenReady || own == null || !own.ready()) {
                for (int i = 0; i < 4; i++) {
                    this.visit(t, level - 1, 2 * nx + (i & 1), 2 * nz + (i >> 1));
                }
            } else {
                this.drawNode(t, level, nx, nz, own); // the finer children are still being built
            }
            return;
        }
        RegionMesh mesh = this.request(t, level, nx, nz);
        if (mesh != null && mesh.ready()) {
            this.drawNode(t, level, nx, nz, mesh);
        } else if (level > 0) {
            boolean childrenBuilt = true;
            for (int i = 0; i < 4; i++) {
                RegionMesh child = this.regions.get(key(level - 1, 2 * nx + (i & 1), 2 * nz + (i >> 1)));
                childrenBuilt &= child != null && child.ready();
            }
            if (childrenBuilt) { // coarser now, but not built yet: keep showing the finer meshes
                for (int i = 0; i < 4; i++) {
                    int cx = 2 * nx + (i & 1);
                    int cz = 2 * nz + (i >> 1);
                    this.drawNode(t, level - 1, cx, cz, this.regions.get(key(level - 1, cx, cz)));
                }
            }
        }
    }

    /** Requests the node's mesh (if it has data) and reports whether it can be drawn (built, or known to be empty). */
    private boolean nodeReady(Traversal t, int level, int nx, int nz) {
        RegionMesh mesh = this.request(t, level, nx, nz);
        return mesh == null || mesh.ready();
    }

    /** Keeps the node's mesh up to date with its data; null if the node has no data at all. */
    private @Nullable RegionMesh request(Traversal t, int level, int nx, int nz) {
        long key = key(level, nx, nz);
        RegionMesh mesh = this.regions.get(key);
        long version;
        if (mesh != null && mesh.dataCheckedAt == t.changes) {
            version = mesh.dataVersion;
        } else {
            version = this.dataVersion(t.store, level, nx, nz);
            if (version == 0L) {
                return null;
            }
            if (mesh == null) {
                mesh = new RegionMesh();
                this.regions.put(key, mesh);
            }
            mesh.dataVersion = version;
            mesh.dataCheckedAt = t.changes;
        }
        mesh.lastUsedFrame = this.frame;
        this.touched.add(mesh);
        if (mesh.version != version) {
            this.walkIncomplete = true;
        }
        if (mesh.version != version && !mesh.pending && this.pending < MAX_PENDING) {
            mesh.pending = true;
            this.pending++;
            this.debugBuilds++;
            LodStore store = t.store;
            int minY = t.minY;
            int height = t.height;
            LodWorker.submit(() -> this.built.add(new Built(key, store, version, LodMesher.build(store, nx, nz, level, minY, height))));
        }
        return mesh;
    }

    /**
     * Data version of a node: the sum of the versions of the mesh regions (8×8 chunks) it covers plus a one-region
     * border (side faces look at the neighbours). Versions only grow, so the sum changes whenever any of them does.
     */
    private long dataVersion(LodStore store, int level, int nx, int nz) {
        int n = 1 << level;
        long sum = 0;
        for (int rz = nz * n - 1; rz <= (nz + 1) * n; rz++) {
            for (int rx = nx * n - 1; rx <= (nx + 1) * n; rx++) {
                sum += store.regionVersion(rx, rz);
            }
        }
        return sum;
    }

    /** The walk chose this node: remembered for reuse, then drawn. */
    private void drawNode(Traversal t, int level, int nx, int nz, RegionMesh mesh) {
        mesh.lastUsedFrame = this.frame;
        this.touched.add(mesh);
        this.selected.add(new Selected(level, nx, nz, mesh));
        this.emit(t, level, nx, nz, mesh);
    }

    /** Adds the node's draw if it has geometry and is inside the view. */
    private void emit(Traversal t, int level, int nx, int nz, RegionMesh mesh) {
        if (mesh.buffer == null || mesh.quads == 0) {
            return;
        }
        int size = (LodStore.MESH_REGION_CHUNKS * 16) << level;
        AABB box = new AABB((double) nx * size, t.minY, (double) nz * size, (double) (nx + 1) * size, t.minY + t.height, (double) (nz + 1) * size);
        if (!t.camera.cullFrustum.isVisible(box)) {
            return;
        }
        this.draws.add(new Draw(mesh.buffer, mesh.quads, mesh.textured));
        this.transforms.add(new DynamicGpuData.Transform(t.camera.viewRotationMatrix, WHITE,
                new Vector3f((float) ((double) nx * size - t.camX), (float) -t.camY, (float) ((double) nz * size - t.camZ)), IDENTITY));
        t.maxQuads = Math.max(t.maxQuads, mesh.quads);
    }

    private static long key(int level, int nx, int nz) {
        return ((long) level << 56) | ((nx & 0x0FFFFFFFL) << 28) | (nz & 0x0FFFFFFFL);
    }

    private static float brightness(Minecraft minecraft, ClientLevel level) {
        if (!level.dimensionType().hasSkyLight()) {
            return 0.75F;
        }
        float partialTicks = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float skyFactor = minecraft.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, partialTicks);
        return 0.15F + 0.85F * skyFactor;
    }

    /**
     * LodParams: inner radius, brightness, size of one block sprite in the atlas. LodVertical: the camera's height within
     * its section and the vertical render distance in sections — real chunks are only drawn up to that many sections
     * above and below the camera's, so the LOD must not leave a hole there.
     */
    private void writeInfo(float innerRadius, float brightness, float cameraYInSection, int verticalSections) {
        if (this.infoBuffer == null) {
            this.infoBuffer = RenderSystem.getDevice().createBuffer(() -> "Optimized LOD info", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, LOD_INFO_SIZE);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, LOD_INFO_SIZE)
                    .putVec4(innerRadius, brightness, LodColors.spriteU(), LodColors.spriteV())
                    .putVec4(cameraYInSection, verticalSections, 0.0F, 0.0F)
                    .get();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.infoBuffer.slice(), data);
        }
    }

    /**
     * Continues the uploads in progress, then starts uploads for newly finished meshes, within
     * {@link #UPLOAD_BYTES_PER_FRAME}. A mesh replaces the drawn one only once it is completely in its buffer.
     */
    private void uploadFinished(LodStore store) {
        int budget = UPLOAD_BYTES_PER_FRAME;
        while (true) {
            Upload upload = this.uploads.peek();
            if (upload == null) {
                Built result = this.built.poll();
                if (result == null) {
                    return;
                }
                this.accept(result, store);
                continue;
            }
            if (budget <= 0) {
                return;
            }
            int piece = Math.min(UPLOAD_PIECE_BYTES, upload.vertices.limit() - upload.written);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(upload.target.slice(upload.written, piece),
                    upload.vertices.slice(upload.written, piece));
            upload.written += piece;
            budget -= piece;
            this.debugUploadedBytes += piece;
            if (upload.written == upload.vertices.limit()) {
                this.uploads.poll();
                MemoryUtil.memFree(upload.vertices);
                this.replace(upload.mesh, upload.version, upload.target, upload.quads, upload.textured);
            }
        }
    }

    /** A build finished: an empty mesh replaces the drawn one at once, anything else is queued for upload. */
    private void accept(Built result, LodStore store) {
        RegionMesh mesh = this.regions.get(result.key);
        ByteBuffer vertices = result.mesh.vertices();
        if (mesh == null || result.store != store) {
            this.pending--;
            MemoryUtil.memFree(vertices);
            return;
        }
        if (result.mesh.quads() == 0) {
            MemoryUtil.memFree(vertices);
            this.replace(mesh, result.version, null, 0, false);
            return;
        }
        GpuBuffer target = RenderSystem.getDevice().createBuffer(() -> "Optimized LOD region", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST,
                vertices.remaining());
        // the drawn buffer stays until this one is complete
        this.uploads.add(new Upload(mesh, target, vertices, result.version, result.mesh.quads(), result.mesh.textured()));
    }

    private void replace(RegionMesh mesh, long version, @Nullable GpuBuffer buffer, int quads, boolean textured) {
        this.pending--;
        mesh.pending = false;
        mesh.version = version;
        this.meshesVersion++;
        if (mesh.buffer != null) {
            mesh.buffer.close();
        }
        mesh.buffer = buffer;
        mesh.quads = quads;
        mesh.textured = textured;
    }

    /** Frees meshes not drawn or requested for a while (a few seconds, so moving back and forth does not rebuild). */
    private void dropUnusedMeshes() {
        Iterator<Map.Entry<Long, RegionMesh>> it = this.regions.entrySet().iterator();
        while (it.hasNext()) {
            RegionMesh mesh = it.next().getValue();
            if (!mesh.pending && this.frame - mesh.lastUsedFrame > UNUSED_FRAMES) {
                if (mesh.buffer != null) {
                    mesh.buffer.close();
                }
                it.remove();
                this.meshesVersion++;
            }
        }
    }

    private void clearMeshes() {
        for (RegionMesh mesh : this.regions.values()) {
            if (mesh.buffer != null) {
                mesh.buffer.close();
            }
        }
        this.regions.clear();
        this.meshesVersion++;
        this.lastWalk = null;
        this.selected.clear();
        this.touched.clear();
        for (Upload upload : this.uploads) {
            upload.discard();
            this.pending--;
        }
        this.uploads.clear();
        // builds still running for the old store are dropped when they arrive (store mismatch)
    }
}
