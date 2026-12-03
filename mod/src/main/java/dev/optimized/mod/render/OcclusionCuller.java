package dev.optimized.mod.render;

import dev.optimized.mod.access.CullState;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.LinkedBlockingQueue;

/**
 * Feature {@code occlusion_culling} (idea from the EntityCulling mod, own implementation): an object is hidden when
 * every ray from the camera to its bounding box (centre and 8 corners) is blocked by a full opaque block. Rays walk
 * the block grid with the Amanatides–Woo traversal.
 *
 * <p>The rays are cast on a dedicated thread. The render thread only reads each object's last result and queues
 * objects whose result is older than {@value #VISIBLE_RETEST} frames (visible) or {@value #HIDDEN_RETEST} frames
 * (hidden); new objects start visible. The culling thread never touches the live world: it reads the opaque-block
 * bits that the section compiler recorded ({@link SectionOpacity}), immutable snapshots of exactly what the chunk
 * meshes show. Objects closer than {@value #NEAR_DISTANCE} blocks are never culled.
 */
public final class OcclusionCuller {
    public static final OcclusionCuller INSTANCE = new OcclusionCuller();

    private static final int VISIBLE_RETEST = 8;
    private static final int HIDDEN_RETEST = 2;
    private static final double NEAR_DISTANCE = 6.0;
    private static final double MAX_DISTANCE = 256.0;

    private static final boolean DEBUG = Boolean.getBoolean("optimized.debug.culling");
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    /** Camera of the current frame, published by the render thread. */
    private record Camera(double x, double y, double z, long frame) {
    }

    private record Request(CullState state, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    }

    private final LinkedBlockingQueue<Request> queue = new LinkedBlockingQueue<>();
    private volatile @Nullable Camera camera;
    private @Nullable Thread thread;
    private long frame;
    private int hiddenThisFrame;
    private int queuedThisFrame;
    private volatile long tested;

    private OcclusionCuller() {
    }

    /** Render thread, once per frame before extraction. */
    public void beginFrame(Level level, double camX, double camY, double camZ) {
        if (DEBUG && this.frame % 100 == 0 && this.frame > 0) {
            LOGGER.info("Occlusion culling frame {}: hidden {}, queued {}, tested so far {}, backlog {}", this.frame,
                    this.hiddenThisFrame, this.queuedThisFrame, this.tested, this.queue.size());
        }
        this.hiddenThisFrame = 0;
        this.queuedThisFrame = 0;
        this.frame++;
        this.camera = new Camera(camX, camY, camZ, this.frame);
        if (this.thread == null) {
            Thread worker = new Thread(this::run, "Optimized-Culling");
            worker.setDaemon(true);
            worker.start();
            this.thread = worker;
        }
    }

    /**
     * Render thread: true if the object should be skipped this frame. {@code box} is the object's box before the
     * {@code grow} margin is added (the margin is only applied when a test is queued).
     */
    public boolean isHidden(CullState state, AABB box, double grow) {
        return this.isHidden(state, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, grow);
    }

    /** Same as {@link #isHidden(CullState, AABB, double)} for a box given by its corners (no allocation). */
    public boolean isHidden(CullState state, double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double grow) {
        Camera camera = this.camera;
        if (camera == null) {
            return false;
        }
        double dx = (minX + maxX) * 0.5 - camera.x;
        double dy = (minY + maxY) * 0.5 - camera.y;
        double dz = (minZ + maxZ) * 0.5 - camera.z;
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq < NEAR_DISTANCE * NEAR_DISTANCE || distSq > MAX_DISTANCE * MAX_DISTANCE) {
            return false;
        }
        long result = state.optimized$cullResult();
        boolean hidden = (result & 1L) != 0;
        long age = this.frame - (result >>> 1);
        if ((result == 0 || age >= (hidden ? HIDDEN_RETEST : VISIBLE_RETEST)) && !state.optimized$cullQueued()) {
            state.optimized$setCullQueued(true);
            this.queue.add(new Request(state, minX - grow, minY - grow, minZ - grow, maxX + grow, maxY + grow, maxZ + grow));
            this.queuedThisFrame++;
        }
        if (hidden) {
            this.hiddenThisFrame++;
        }
        return hidden;
    }

    private void run() {
        Rays rays = new Rays();
        while (true) {
            Request request;
            try {
                request = this.queue.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return; // daemon thread: only interrupted when the JVM shuts down
            }
            Camera camera = this.camera;
            if (camera == null) {
                request.state.optimized$setCullQueued(false);
                continue;
            }
            boolean inside = camera.x >= request.minX && camera.x <= request.maxX && camera.y >= request.minY
                    && camera.y <= request.maxY && camera.z >= request.minZ && camera.z <= request.maxZ;
            boolean hidden = !inside && !rays.anyPointVisible(camera, request);
            request.state.optimized$setCullResult(camera.frame << 1 | (hidden ? 1L : 0L));
            request.state.optimized$setCullQueued(false);
            this.tested++;
        }
    }

    /** Ray casting state of the culling thread. */
    private static final class Rays {
        private double camX;
        private double camY;
        private double camZ;
        private long cachedNode = Long.MIN_VALUE;
        private long @Nullable [] cachedBits;

        boolean anyPointVisible(Camera camera, Request box) {
            this.camX = camera.x;
            this.camY = camera.y;
            this.camZ = camera.z;
            this.cachedNode = Long.MIN_VALUE; // opacity may have changed since the last request
            double cx = (box.minX + box.maxX) * 0.5;
            double cy = (box.minY + box.maxY) * 0.5;
            double cz = (box.minZ + box.maxZ) * 0.5;
            if (this.rayClear(cx, cy, cz)) {
                return true;
            }
            // Corners pulled slightly inwards so that they lie inside the box.
            double ex = (box.maxX - box.minX) * 0.49;
            double ey = (box.maxY - box.minY) * 0.49;
            double ez = (box.maxZ - box.minZ) * 0.49;
            for (int i = 0; i < 8; i++) {
                double px = cx + ((i & 1) == 0 ? -ex : ex);
                double py = cy + ((i & 2) == 0 ? -ey : ey);
                double pz = cz + ((i & 4) == 0 ? -ez : ez);
                if (this.rayClear(px, py, pz)) {
                    return true;
                }
            }
            return false;
        }

        /** Walks the voxels between camera and target (both end voxels excluded); true if none is opaque. */
        private boolean rayClear(double tx, double ty, double tz) {
            double dx = tx - this.camX;
            double dy = ty - this.camY;
            double dz = tz - this.camZ;
            int x = floor(this.camX);
            int y = floor(this.camY);
            int z = floor(this.camZ);
            int endX = floor(tx);
            int endY = floor(ty);
            int endZ = floor(tz);
            int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
            int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
            int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
            double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
            double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
            double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
            double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : (stepX > 0 ? (x + 1 - this.camX) : (this.camX - x)) * tDeltaX;
            double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY : (stepY > 0 ? (y + 1 - this.camY) : (this.camY - y)) * tDeltaY;
            double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (stepZ > 0 ? (z + 1 - this.camZ) : (this.camZ - z)) * tDeltaZ;
            int steps = Math.abs(endX - x) + Math.abs(endY - y) + Math.abs(endZ - z);
            for (int i = 0; i < steps; i++) {
                if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                    x += stepX;
                    tMaxX += tDeltaX;
                } else if (tMaxY < tMaxZ) {
                    y += stepY;
                    tMaxY += tDeltaY;
                } else {
                    z += stepZ;
                    tMaxZ += tDeltaZ;
                }
                if (x == endX && y == endY && z == endZ) {
                    return true;
                }
                if (this.isOpaque(x, y, z)) {
                    return false;
                }
            }
            return true;
        }

        private boolean isOpaque(int x, int y, int z) {
            long node = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            if (node != this.cachedNode) {
                this.cachedNode = node;
                this.cachedBits = SectionOpacity.get(node);
            }
            return SectionOpacity.isOpaque(this.cachedBits, x & 15, y & 15, z & 15);
        }

        private static int floor(double v) {
            int i = (int) v;
            return v < i ? i - 1 : i;
        }
    }
}
