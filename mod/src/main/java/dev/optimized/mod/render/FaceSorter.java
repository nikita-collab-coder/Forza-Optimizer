package dev.optimized.mod.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;

/**
 * Groups the quads of a compiled section layer by geometric facing (Sodium's idea of per-facing chunk geometry,
 * implemented from scratch for the 26.3 mesh format), so that whole groups facing away from the camera can be left
 * out of the draw ({@link FacingRanges#visibleMask}).
 *
 * <p>The facing comes from the vertex positions, not from the model's face direction: a quad gets an axis group only
 * if all four vertices lie exactly in one axis-aligned plane and both of its triangles (the shared quad index buffer
 * draws 0-1-2 and 2-3-0) wind the same way, with the normal pointing along that axis. The front side is the
 * counter-clockwise side, which is what both backends cull against for terrain. Anything else — rotated elements,
 * cross-shaped plants, slanted fluid surfaces, degenerate quads — goes to the unassigned group and is always drawn.
 *
 * <p>Reordering quads inside a layer is invisible for the opaque and cutout layers: they are depth-tested without
 * blending, and the reorder keeps the relative order within each group. Translucent layers are not touched.
 */
public final class FaceSorter {
    private static final ThreadLocal<byte[]> SCRATCH = ThreadLocal.withInitial(() -> new byte[0]);
    private static final float MIN_AREA = 1.0e-7F;

    private FaceSorter() {
    }

    /**
     * Sorts the quads of the mesh in place by facing group and returns the group ranges, or null if the mesh is not
     * a quad mesh in the block vertex format (then it is left untouched).
     */
    public static @Nullable FacingRanges sort(MeshData mesh) {
        MeshData.DrawState state = mesh.drawState();
        VertexFormat format = state.format();
        if (state.primitiveTopology() != PrimitiveTopology.QUADS || mesh.indexBuffer() != null
                || !format.equals(DefaultVertexFormat.BLOCK)) {
            return null;
        }
        VertexFormatElement position = format.getElement("Position");
        if (position == null || position.offset() != 0) {
            return null;
        }
        int vertexSize = format.getVertexSize();
        int quadSize = vertexSize * 4;
        int quadCount = state.vertexCount() / 4;
        ByteBuffer buffer = mesh.vertexBuffer();
        int base = buffer.position();

        byte[] groupOfQuad = new byte[quadCount];
        int[] counts = new int[FacingRanges.GROUPS];
        float[] plane = new float[FacingRanges.GROUPS];
        for (int g = 0; g < FacingRanges.GROUPS; g++) {
            plane[g] = isPositive(g) ? Float.POSITIVE_INFINITY : Float.NEGATIVE_INFINITY;
        }
        float[] p = new float[12];
        boolean sorted = true;
        int previousGroup = 0;
        for (int q = 0; q < quadCount; q++) {
            int quadBase = base + q * quadSize;
            for (int v = 0; v < 4; v++) {
                int at = quadBase + v * vertexSize;
                p[v * 3] = buffer.getFloat(at);
                p[v * 3 + 1] = buffer.getFloat(at + 4);
                p[v * 3 + 2] = buffer.getFloat(at + 8);
            }
            int group = classify(p);
            groupOfQuad[q] = (byte) group;
            counts[group]++;
            if (group != FacingRanges.UNASSIGNED) {
                float coordinate = p[axisOf(group)];
                plane[group] = isPositive(group) ? Math.min(plane[group], coordinate) : Math.max(plane[group], coordinate);
            }
            if (group < previousGroup) {
                sorted = false;
            }
            previousGroup = group;
        }

        int[] start = new int[FacingRanges.GROUPS + 1];
        for (int g = 0; g < FacingRanges.GROUPS; g++) {
            start[g + 1] = start[g] + counts[g];
        }
        if (!sorted) {
            int bytes = quadCount * quadSize;
            byte[] scratch = SCRATCH.get();
            if (scratch.length < bytes) {
                scratch = new byte[Math.max(bytes, scratch.length * 2)];
                SCRATCH.set(scratch);
            }
            buffer.get(base, scratch, 0, bytes);
            int[] next = start.clone();
            for (int q = 0; q < quadCount; q++) {
                int target = next[groupOfQuad[q]]++;
                buffer.put(base + target * quadSize, scratch, q * quadSize, quadSize);
            }
        }
        return new FacingRanges(start, plane);
    }

    private static boolean isPositive(int group) {
        return group > FacingRanges.UNASSIGNED;
    }

    /** Index of the coordinate (0 = x, 1 = y, 2 = z) that is constant on the planes of an axis group. */
    private static int axisOf(int group) {
        return switch (group) {
            case FacingRanges.DOWN, FacingRanges.UP -> 1;
            case FacingRanges.NORTH, FacingRanges.SOUTH -> 2;
            case FacingRanges.WEST, FacingRanges.EAST -> 0;
            default -> throw new IllegalArgumentException("No axis for group " + group);
        };
    }

    /** {@code p} holds the four positions x0 y0 z0 x1 ... z3. */
    static int classify(float[] p) {
        int flatAxis = -1;
        for (int axis = 0; axis < 3; axis++) {
            if (p[axis] == p[3 + axis] && p[axis] == p[6 + axis] && p[axis] == p[9 + axis]) {
                if (flatAxis != -1) {
                    return FacingRanges.UNASSIGNED; // flat in two axes: degenerate
                }
                flatAxis = axis;
            }
        }
        if (flatAxis == -1) {
            return FacingRanges.UNASSIGNED;
        }
        float first = normalComponent(p, 0, 1, 2, flatAxis);
        float second = normalComponent(p, 2, 3, 0, flatAxis);
        if (Math.abs(first) < MIN_AREA || Math.abs(second) < MIN_AREA || (first > 0) != (second > 0)) {
            return FacingRanges.UNASSIGNED;
        }
        boolean positive = first > 0;
        return switch (flatAxis) {
            case 0 -> positive ? FacingRanges.EAST : FacingRanges.WEST;
            case 1 -> positive ? FacingRanges.UP : FacingRanges.DOWN;
            default -> positive ? FacingRanges.SOUTH : FacingRanges.NORTH;
        };
    }

    /** Component {@code axis} of (pb - pa) x (pc - pa). */
    private static float normalComponent(float[] p, int a, int b, int c, int axis) {
        int u = (axis + 1) % 3;
        int w = (axis + 2) % 3;
        float e1u = p[b * 3 + u] - p[a * 3 + u];
        float e1w = p[b * 3 + w] - p[a * 3 + w];
        float e2u = p[c * 3 + u] - p[a * 3 + u];
        float e2w = p[c * 3 + w] - p[a * 3 + w];
        return e1u * e2w - e1w * e2u;
    }
}
