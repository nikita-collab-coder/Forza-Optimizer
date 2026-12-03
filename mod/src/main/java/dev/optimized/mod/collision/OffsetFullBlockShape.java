package dev.optimized.mod.collision;

import dev.optimized.mod.mixin.common.VoxelShapeAccessor;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Feature {@code block_collisions} (idea from Lithium, own implementation): a full block moved to a block position,
 * the shape every solid block near a moving entity yields. Vanilla builds it with {@code Shapes.block().move(pos)}:
 * a new shape with three offset coordinate lists, then axis-cycle bookkeeping on every collision test. This shape is
 * one small object and answers {@link #collide} with plain arithmetic that follows vanilla's
 * {@code VoxelShape.collideX} for a single cell step by step, including its 1.0E-7 tolerances, so results are
 * bit-identical ({@code -Doptimized.debug.verifyCollisions} compares every answer). Everything else (bounds, joins,
 * faces) goes through the regular {@link VoxelShape} code using {@link #getCoords}.
 */
public final class OffsetFullBlockShape extends VoxelShape {
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyCollisions");
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final double EPSILON = 1.0E-7;

    private final double x;
    private final double y;
    private final double z;
    private @Nullable DoubleList xs;
    private @Nullable DoubleList ys;
    private @Nullable DoubleList zs;

    public OffsetFullBlockShape(int x, int y, int z) {
        super(((VoxelShapeAccessor) Shapes.block()).optimized$discreteShape());
        // the same doubles vanilla's offset lists produce (0.0 + offset, 1.0 + offset)
        this.x = 0.0 + x;
        this.y = 0.0 + y;
        this.z = 0.0 + z;
    }

    @Override
    public DoubleList getCoords(Direction.Axis axis) {
        return switch (axis) {
            case X -> this.xs != null ? this.xs : (this.xs = DoubleArrayList.wrap(new double[]{this.x, 1.0 + this.x}));
            case Y -> this.ys != null ? this.ys : (this.ys = DoubleArrayList.wrap(new double[]{this.y, 1.0 + this.y}));
            case Z -> this.zs != null ? this.zs : (this.zs = DoubleArrayList.wrap(new double[]{this.z, 1.0 + this.z}));
        };
    }

    @Override
    public double collide(Direction.Axis axis, AABB moving, double distance) {
        double result = this.collideCell(axis, moving, distance);
        if (VERIFY) {
            double vanilla = super.collide(axis, moving, distance);
            if (Double.compare(vanilla, result) != 0) {
                LOGGER.error("Full block collision differs at {} {} {} axis {} box {} distance {}: vanilla {}, ours {}",
                        this.x, this.y, this.z, axis, moving, distance, vanilla, result);
            }
        }
        return result;
    }

    /** VoxelShape.collideX for one full cell [p, 1 + p] on every axis. */
    private double collideCell(Direction.Axis axis, AABB moving, double distance) {
        if (Math.abs(distance) < EPSILON) {
            return 0.0;
        }
        Direction.Axis b = switch (axis) {
            case X -> Direction.Axis.Y;
            case Y -> Direction.Axis.Z;
            case Z -> Direction.Axis.X;
        };
        Direction.Axis c = switch (axis) {
            case X -> Direction.Axis.Z;
            case Y -> Direction.Axis.X;
            case Z -> Direction.Axis.Y;
        };
        // the cell is in the b and c ranges: findIndex(min + eps) <= 0 and findIndex(max - eps) >= 0
        if (!(moving.min(b) + EPSILON < 1.0 + this.coord(b)) || !(moving.max(b) - EPSILON >= this.coord(b))
                || !(moving.min(c) + EPSILON < 1.0 + this.coord(c)) || !(moving.max(c) - EPSILON >= this.coord(c))) {
            return distance;
        }
        double p = this.coord(axis);
        if (distance > 0.0) {
            double maxA = moving.max(axis);
            if (maxA - EPSILON < p) { // findIndex(maxA - eps) == -1: the cell lies ahead
                double newDistance = p - maxA;
                if (newDistance >= -EPSILON) {
                    distance = Math.min(distance, newDistance);
                }
            }
        } else if (distance < 0.0) {
            double minA = moving.min(axis);
            if (minA + EPSILON >= 1.0 + p) { // findIndex(minA + eps) == 1: the cell lies behind
                double newDistance = 1.0 + p - minA;
                if (newDistance <= EPSILON) {
                    distance = Math.max(distance, newDistance);
                }
            }
        }
        return distance;
    }

    private double coord(Direction.Axis axis) {
        return switch (axis) {
            case X -> this.x;
            case Y -> this.y;
            case Z -> this.z;
        };
    }
}
