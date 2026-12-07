package dev.optimized.mod.lod;

import org.lwjgl.system.MemoryUtil;

import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Feature {@code lod}: builds the mesh of one node of the LOD quadtree: a node of level L is 8·2^L × 8·2^L chunks and
 * always 64 × 64 columns of 2·2^L blocks (a column merges 2^L × 2^L stored columns). Up to level 1 every stored column
 * votes; from level 2 on, four evenly spread stored columns are sampled (a full vote would cost 2^2L reads per
 * column). A merged column has a block at a height if at least a quarter of its votes do (the most common one). Faces are emitted only between filled and empty space; side faces are merged along the height.
 * Vertices: position relative to the region origin (3 floats) and the face colour — the average colour of the
 * block's texture on that face, tinted with the biome colour where the game tints it, with block-like shading.
 */
final class LodMesher {
    static final int VERTEX_SIZE = 16;
    /** Textured vertices: position, sprite corner (2 floats), colour, position in whole blocks (2 shorts). */
    static final int TEXTURED_VERTEX_SIZE = 28;
    /** Detail levels below this are drawn with block textures. */
    static final int TEXTURED_LEVELS = 2;
    private static final float[] SHADE = {0.5F, 1.0F, 0.8F, 0.8F, 0.6F, 0.6F}; // down, up, north, south, west, east

    /** Arrays for the columns of one build, per thread: a build runs on one thread and its columns do not outlive it. */
    private static final ThreadLocal<ColumnArrays> COLUMN_ARRAYS = ThreadLocal.withInitial(ColumnArrays::new);

    private LodMesher() {
    }

    record Mesh(ByteBuffer vertices, int quads, boolean textured) {
    }

    /** Columns per side of every node. */
    static final int COLUMNS = LodStore.MESH_REGION_CHUNKS * LodChunk.CELLS;
    /** From this level on, merged columns sample stored columns instead of reading them all. */
    private static final int SAMPLED_LEVEL = 2;

    /** Mesh of node ({@code nodeX}, {@code nodeZ}) of level {@code level}; positions are relative to the node origin. */
    static Mesh build(LodStore store, int nodeX, int nodeZ, int level, int minY, int height) {
        int cellBlocks = LodChunk.CELL << level;
        int columns = COLUMNS;
        int size = columns + 2; // with a border column on each side
        Column[] grid = new Column[size * size];
        ColumnArrays arrays = COLUMN_ARRAYS.get();
        arrays.reset();
        int merge = 1 << level;
        int baseCellX = nodeX * COLUMNS * merge;
        int baseCellZ = nodeZ * COLUMNS * merge;
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                grid[i + j * size] = column(store, arrays, baseCellX + (i - 1) * merge, baseCellZ + (j - 1) * merge, merge, minY, height);
            }
        }
        Writer writer = new Writer(level < TEXTURED_LEVELS);
        for (int j = 1; j <= columns; j++) {
            for (int i = 1; i <= columns; i++) {
                Column col = grid[i + j * size];
                if (col == null) {
                    continue;
                }
                float variation = writer.textured ? 1.0F : variation(baseCellX + (i - 1) * merge, baseCellZ + (j - 1) * merge);
                float x0 = (i - 1) * cellBlocks;
                float z0 = (j - 1) * cellBlocks;
                float x1 = x0 + cellBlocks;
                float z1 = z0 + cellBlocks;
                // Top faces: solid with air (or the top of the world) above; bottom faces: solid with air below. Found 64
                // heights at a time from the solid mask, emitted bottom to top, the top face of a height first.
                long[] solid = col.solid;
                for (int w = col.low >> 6; w <= col.high >> 6; w++) {
                    long here = solid[w];
                    long above = (here >>> 1) | (w + 1 < solid.length ? solid[w + 1] << 63 : 0L);
                    long below = (here << 1) | (w > 0 ? solid[w - 1] >>> 63 : 0L);
                    long tops = here & ~above;
                    long bottoms = here & ~below;
                    long faces = tops | bottoms;
                    while (faces != 0L) {
                        int bit = Long.numberOfTrailingZeros(faces);
                        long mask = 1L << bit;
                        faces &= faces - 1;
                        int y = (w << 6) + bit;
                        int state = col.state[y];
                        float wy = minY + y;
                        if ((tops & mask) != 0L) {
                            writer.quad(state, col.tint[y], 1, variation, x0, wy + 1, z0, x0, wy + 1, z1, x1, wy + 1, z1, x1, wy + 1, z0);
                        }
                        if ((bottoms & mask) != 0L) {
                            writer.quad(state, col.tint[y], 0, variation, x0, wy, z0, x1, wy, z0, x1, wy, z1, x0, wy, z1);
                        }
                    }
                }
                side(writer, col, grid[i + (j - 1) * size], 2, variation, x0, z0, x1, z1, minY);
                side(writer, col, grid[i + (j + 1) * size], 3, variation, x0, z0, x1, z1, minY);
                side(writer, col, grid[(i - 1) + j * size], 4, variation, x0, z0, x1, z1, minY);
                side(writer, col, grid[(i + 1) + j * size], 5, variation, x0, z0, x1, z1, minY);
            }
        }
        return writer.finish();
    }

    /** Side faces of a column towards a neighbour, merged along the height while the block stays the same. */
    private static void side(Writer writer, Column col, @Nullable Column neighbor, int face, float variation, float x0, float z0, float x1, float z1,
                             int minY) {
        int end = col.high + 1;
        long[] own = col.solid;
        long[] other = neighbor == null ? null : neighbor.solid;
        int y = nextExposed(own, other, col.low, end);
        while (y < end) {
            int state = col.state[y];
            int start = y;
            int tint = col.tint[y];
            y++;
            while (y < end && col.state[y] == state && col.tint[y] == tint && exposed(own, other, y)) {
                y++;
            }
            float ya = minY + start;
            float yb = minY + y;
            switch (face) {
                case 2 -> writer.quad(state, tint, face, variation, x1, ya, z0, x0, ya, z0, x0, yb, z0, x1, yb, z0); // north (-z)
                case 3 -> writer.quad(state, tint, face, variation, x0, ya, z1, x1, ya, z1, x1, yb, z1, x0, yb, z1); // south (+z)
                case 4 -> writer.quad(state, tint, face, variation, x0, ya, z0, x0, ya, z1, x0, yb, z1, x0, yb, z0); // west (-x)
                default -> writer.quad(state, tint, face, variation, x1, ya, z1, x1, ya, z0, x1, yb, z0, x1, yb, z1); // east (+x)
            }
            y = nextExposed(own, other, y, end);
        }
    }

    /** Whether height {@code y} is solid in the column and not in the neighbour (null: no neighbour column). */
    private static boolean exposed(long[] own, long @Nullable [] other, int y) {
        long mask = 1L << y;
        return (own[y >> 6] & mask) != 0L && (other == null || (other[y >> 6] & mask) == 0L);
    }

    /** The first height from {@code from} (inclusive) below {@code end} that is {@link #exposed}, or {@code end}. */
    private static int nextExposed(long[] own, long @Nullable [] other, int from, int end) {
        if (from >= end) {
            return end;
        }
        int w = from >> 6;
        long bits = (own[w] & (other == null ? -1L : ~other[w])) & (-1L << from);
        while (bits == 0L) {
            w++;
            if ((w << 6) >= end) {
                return end;
            }
            bits = own[w] & (other == null ? -1L : ~other[w]);
        }
        return Math.min(end, (w << 6) + Long.numberOfTrailingZeros(bits));
    }

    /** A pool of equal-length arrays handed out in order and taken back all at once by {@link #reset()}. */
    private static final class ColumnArrays {
        private final List<int[]> pool = new ArrayList<>();
        private int next;

        void reset() {
            this.next = 0;
        }

        int[] take(int length) {
            if (this.next == this.pool.size()) {
                this.pool.add(new int[length]);
            } else if (this.pool.get(this.next).length != length) {
                this.pool.set(this.next, new int[length]);
            }
            return this.pool.get(this.next++);
        }
    }

    /**
     * Block state id (-1 for air) and biome tint by height of one (merged) column; every height outside
     * {@code low..high} is air. {@code solid} has bit {@code y} set where {@code state[y] >= 0}.
     */
    private record Column(int[] state, int[] tint, int low, int high, long[] solid) {
        static Column of(int[] state, int[] tint, int low, int high) {
            long[] solid = new long[(state.length + 63) >> 6];
            for (int y = low; y <= high; y++) {
                if (state[y] >= 0) {
                    solid[y >> 6] |= 1L << y;
                }
            }
            return new Column(state, tint, low, high, solid);
        }
    }

    /**
     * The merged column of {@code merge}×{@code merge} stored columns, or null if it is empty or unknown. The stored
     * columns are runs of blocks, so the merge is decided once per stretch of heights where no run starts or ends
     * (all inputs are the same there) instead of once per height.
     */
    private static @Nullable Column column(LodStore store, ColumnArrays arrays, int cellX, int cellZ, int merge, int minY, int height) {
        int[] offsets = merge < (1 << SAMPLED_LEVEL) ? null : new int[]{merge / 4, merge * 3 / 4};
        int perAxis = offsets == null ? merge : offsets.length;
        int[][] inputs = new int[perAxis * perAxis][];
        int known = 0;
        for (int iz = 0; iz < perAxis; iz++) {
            for (int ix = 0; ix < perAxis; ix++) {
                int cx = cellX + (offsets == null ? ix : offsets[ix]);
                int cz = cellZ + (offsets == null ? iz : offsets[iz]);
                LodChunk chunk = store.chunk(Math.floorDiv(cx, LodChunk.CELLS), Math.floorDiv(cz, LodChunk.CELLS));
                if (chunk != null) {
                    inputs[known++] = chunk.runs[Math.floorMod(cx, LodChunk.CELLS) + Math.floorMod(cz, LodChunk.CELLS) * LodChunk.CELLS];
                }
            }
        }
        if (known == 0) {
            return null;
        }
        int[] state = arrays.take(height);
        int[] tint = arrays.take(height);
        Arrays.fill(state, -1);
        Arrays.fill(tint, 0);
        int low = height;
        int high = -1;
        if (merge == 1) {
            int[] runs = inputs[0];
            for (int r = 0; r < runs.length; r += LodChunk.STRIDE) {
                int from = Math.max(0, runs[r] - minY);
                int to = Math.min(height - 1, runs[r + 1] - minY);
                if (from <= to) {
                    Arrays.fill(state, from, to + 1, runs[r + 2]);
                    Arrays.fill(tint, from, to + 1, runs[r + 3]);
                    low = Math.min(low, from);
                    high = Math.max(high, to);
                }
            }
            return Column.of(state, tint, low, high);
        }
        // Heights where some input run starts or ends.
        int boundaryCount = 2;
        for (int k = 0; k < known; k++) {
            boundaryCount += inputs[k].length / LodChunk.STRIDE * 2;
        }
        int[] boundaries = new int[boundaryCount];
        int b = 0;
        boundaries[b++] = 0;
        boundaries[b++] = height;
        for (int k = 0; k < known; k++) {
            int[] runs = inputs[k];
            for (int r = 0; r < runs.length; r += LodChunk.STRIDE) {
                boundaries[b++] = Math.clamp(runs[r] - minY, 0, height);
                boundaries[b++] = Math.clamp(runs[r + 1] - minY + 1L, 0, height);
            }
        }
        Arrays.sort(boundaries);
        int threshold = Math.max(1, perAxis * perAxis / 4);
        int[] inputState = new int[known];
        int[] inputTint = new int[known];
        for (int i = 0; i + 1 < boundaries.length; i++) {
            int from = boundaries[i];
            int to = boundaries[i + 1];
            if (from == to) {
                continue;
            }
            for (int k = 0; k < known; k++) {
                // Last run covering the height wins, as when the runs are filled in order.
                int[] runs = inputs[k];
                int s = -1;
                int t = LodChunk.NO_TINT;
                for (int r = 0; r < runs.length; r += LodChunk.STRIDE) {
                    if (runs[r] - minY <= from && from <= runs[r + 1] - minY) {
                        s = runs[r + 2];
                        t = runs[r + 3];
                    }
                }
                inputState[k] = s;
                inputTint[k] = s < 0 ? 0 : t;
            }
            int best = -1;
            int bestCount = 0;
            int bestTint = LodChunk.NO_TINT;
            int filled = 0;
            for (int k = 0; k < known; k++) {
                int s = inputState[k];
                if (s < 0) {
                    continue;
                }
                filled++;
                int count = 0;
                for (int m = 0; m < known; m++) {
                    if (inputState[m] == s) {
                        count++;
                    }
                }
                if (count > bestCount) {
                    bestCount = count;
                    best = s;
                    bestTint = inputTint[k];
                }
            }
            int merged = filled >= threshold ? best : -1;
            Arrays.fill(state, from, to, merged);
            Arrays.fill(tint, from, to, bestTint);
            if (merged >= 0) {
                low = Math.min(low, from);
                high = Math.max(high, to - 1);
            }
        }
        return high >= 0 ? Column.of(state, tint, low, high) : null;
    }

    /**
     * Brightness variation of an untextured column (±5%, from a hash of its position): breaks up the flat look of
     * large areas of one block, as the texture detail would.
     */
    private static float variation(int cellX, int cellZ) {
        int h = cellX * 0x27D4EB2D ^ cellZ * 0x165667B1;
        h ^= h >>> 15;
        h *= 0x85EBCA77;
        h ^= h >>> 13;
        return 0.95F + (h & 0xFF) / 255.0F * 0.10F;
    }

    /** Growable vertex output in native memory (freed by the renderer after upload). */
    private static final class Writer {
        final boolean textured;
        private ByteBuffer buffer = MemoryUtil.memAlloc(64 * 1024);
        /** Vertices are written with plain memory stores (native order, like the buffer): no per-value checks. */
        private long address = MemoryUtil.memAddress0(this.buffer);
        private int offset;
        private int quads;

        Writer(boolean textured) {
            this.textured = textured;
        }

        /** {@code face}: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east. */
        void quad(int state, int tint, int face, float variation, float ax, float ay, float az, float bx, float by, float bz,
                  float cx, float cy, float cz, float dx, float dy, float dz) {
            int vertexSize = this.textured ? TEXTURED_VERTEX_SIZE : VERTEX_SIZE;
            if (this.buffer.capacity() - this.offset < 4 * vertexSize) {
                this.buffer = MemoryUtil.memRealloc(this.buffer, this.buffer.capacity() * 2);
                this.address = MemoryUtil.memAddress0(this.buffer);
            }
            int colorFace = face == 0 ? LodColors.BOTTOM : face == 1 ? LodColors.TOP : LodColors.SIDE;
            int argb;
            if (this.textured) {
                argb = LodColors.tinted(state, colorFace) && tint != LodChunk.NO_TINT ? tint : 0xFFFFFFFF;
            } else {
                argb = LodColors.color(state, colorFace, tint);
            }
            float shade = SHADE[face] * variation;
            int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * shade));
            int g = Math.min(255, (int) (((argb >> 8) & 0xFF) * shade));
            int b = Math.min(255, (int) ((argb & 0xFF) * shade));
            int abgr = 0xFF000000 | (b << 16) | (g << 8) | r; // RGBA8 bytes in memory: r, g, b, a
            if (this.textured) {
                float u = LodColors.spriteCornerU(state, colorFace);
                float v = LodColors.spriteCornerV(state, colorFace);
                texturedVertex(face, ax, ay, az, u, v, abgr);
                texturedVertex(face, bx, by, bz, u, v, abgr);
                texturedVertex(face, cx, cy, cz, u, v, abgr);
                texturedVertex(face, dx, dy, dz, u, v, abgr);
            } else {
                vertex(ax, ay, az, abgr);
                vertex(bx, by, bz, abgr);
                vertex(cx, cy, cz, abgr);
                vertex(dx, dy, dz, abgr);
            }
            this.quads++;
        }

        private void vertex(float x, float y, float z, int abgr) {
            long at = this.address + this.offset;
            MemoryUtil.memPutFloat(at, x);
            MemoryUtil.memPutFloat(at + 4, y);
            MemoryUtil.memPutFloat(at + 8, z);
            MemoryUtil.memPutInt(at + 12, abgr);
            this.offset += 16;
        }

        /** The texture repeats once per block: the vertex's position in whole blocks within the face's plane. */
        private void texturedVertex(int face, float x, float y, float z, float u, float v, int abgr) {
            int tu;
            int tv;
            switch (face) {
                case 0, 1 -> {
                    tu = Math.round(x);
                    tv = Math.round(z);
                }
                case 2, 3 -> {
                    tu = Math.round(x);
                    tv = -Math.round(y);
                }
                default -> {
                    tu = Math.round(z);
                    tv = -Math.round(y);
                }
            }
            long at = this.address + this.offset;
            MemoryUtil.memPutFloat(at, x);
            MemoryUtil.memPutFloat(at + 4, y);
            MemoryUtil.memPutFloat(at + 8, z);
            MemoryUtil.memPutFloat(at + 12, u);
            MemoryUtil.memPutFloat(at + 16, v);
            MemoryUtil.memPutInt(at + 20, abgr);
            MemoryUtil.memPutShort(at + 24, (short) tu);
            MemoryUtil.memPutShort(at + 26, (short) tv);
            this.offset += 28;
        }

        Mesh finish() {
            this.buffer.position(this.offset);
            this.buffer.flip();
            return new Mesh(this.buffer, this.quads, this.textured);
        }
    }
}
