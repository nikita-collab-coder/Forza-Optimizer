package dev.optimized.mod.render;

/**
 * Where the quads of one section layer lie after {@link FaceSorter} grouped them by geometric facing, and how far the
 * planes of each group reach. Immutable; created on a section compile thread, read on the render thread.
 *
 * <p>Group order in the vertex buffer is chosen so that the groups visible from any camera position are few
 * contiguous runs: opposite facings sit at mirrored positions around the always-visible unassigned group
 * ({@code DOWN NORTH WEST UNASSIGNED EAST SOUTH UP}). From any position at most one of each opposite pair is culled,
 * so the visible groups form one to three runs.
 */
public final class FacingRanges {
    public static final int DOWN = 0;
    public static final int NORTH = 1;
    public static final int WEST = 2;
    public static final int UNASSIGNED = 3;
    public static final int EAST = 4;
    public static final int SOUTH = 5;
    public static final int UP = 6;
    public static final int GROUPS = 7;

    /** {@code start[g]} is the first quad of group g, {@code start[GROUPS]} the quad count. */
    private final int[] start;
    /**
     * Per group, section-relative plane coordinate reached furthest towards the visible side: the lowest plane for a
     * positive facing (UP, SOUTH, EAST), the highest for a negative one (DOWN, NORTH, WEST). Unused for UNASSIGNED.
     */
    private final float[] plane;

    FacingRanges(int[] start, float[] plane) {
        this.start = start;
        this.plane = plane;
    }

    public int start(int group) {
        return start[group];
    }

    public int quadCount() {
        return start[GROUPS];
    }

    /**
     * Bit mask of the groups that may face a camera whose block position relative to the section origin is
     * ({@code rx}, {@code ry}, {@code rz}). A group is culled only if the camera is at least one whole block behind
     * every plane of the group, so every quad of it is a back face for any camera inside that block — the GPU would
     * discard all of them anyway, the picture does not change. Depends only on the camera's block position, so
     * draw lists built with it stay valid while the camera stays in the same block.
     */
    public int visibleMask(int rx, int ry, int rz) {
        int mask = 1 << UNASSIGNED;
        mask |= visiblePositive(UP, ry) | visibleNegative(DOWN, ry);
        mask |= visiblePositive(EAST, rx) | visibleNegative(WEST, rx);
        mask |= visiblePositive(SOUTH, rz) | visibleNegative(NORTH, rz);
        return mask;
    }

    private int visiblePositive(int group, int cameraBlock) {
        // culled iff floor(camera) <= floor(minPlane) - 2, i.e. camera < minPlane - 1
        return cameraBlock >= (int) Math.floor(plane[group]) - 1 ? 1 << group : 0;
    }

    private int visibleNegative(int group, int cameraBlock) {
        // culled iff floor(camera) >= ceil(maxPlane) + 1, i.e. camera >= maxPlane + 1
        return cameraBlock <= (int) Math.ceil(plane[group]) ? 1 << group : 0;
    }
}
