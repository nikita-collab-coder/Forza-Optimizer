package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Feature {@code particle_physics}: a particle moving through open air does not need the collision machinery.
 * Particles collide only with blocks (no entity colliders, no world border), so when every block in the range vanilla
 * scans (the swept box grown by one block, exactly as {@code BlockCollisions} does) is air, vanilla returns the
 * movement unchanged — the same object is returned here without building collider lists. Any non-air block falls
 * back to vanilla.
 */
@Mixin(Particle.class)
abstract class ParticleMixin {
    @WrapOperation(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/phys/shapes/CollisionContext;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 optimized$skipCollisionInAir(CollisionContext context, Vec3 movement, AABB box, Level level,
                                              List<VoxelShape> entityColliders, Operation<Vec3> original) {
        if (Feature.PARTICLE_PHYSICS.enabled() && entityColliders.isEmpty() && optimized$onlyAir(level, box, movement)) {
            return movement;
        }
        return original.call(context, movement, box, level, entityColliders);
    }

    /**
     * Same block range as {@code BlockCollisions} over {@code box.expandTowards(movement)} (the swept box is worked out
     * here without allocating it: this runs for every moving particle every tick); unloaded chunks are skipped like
     * vanilla does. Blocks are read from
     * the chunk sections directly with the level's lowest section looked up once: {@code LevelChunk.getBlockState}
     * would resolve the dimension's height for every block, which made this check cost more than it saved. All-air
     * sections are passed over at once. The debug world (where block states are generated) uses the plain lookup.
     */
    @Unique
    private static boolean optimized$onlyAir(Level level, AABB box, Vec3 movement) {
        double minX = movement.x < 0.0 ? box.minX + movement.x : box.minX;
        double maxX = movement.x > 0.0 ? box.maxX + movement.x : box.maxX;
        double minY = movement.y < 0.0 ? box.minY + movement.y : box.minY;
        double maxY = movement.y > 0.0 ? box.maxY + movement.y : box.maxY;
        double minZ = movement.z < 0.0 ? box.minZ + movement.z : box.minZ;
        double maxZ = movement.z > 0.0 ? box.maxZ + movement.z : box.maxZ;
        int x0 = Mth.floor(minX - 1.0E-7) - 1;
        int x1 = Mth.floor(maxX + 1.0E-7) + 1;
        int y0 = Mth.floor(minY - 1.0E-7) - 1;
        int y1 = Mth.floor(maxY + 1.0E-7) + 1;
        int z0 = Mth.floor(minZ - 1.0E-7) - 1;
        int z1 = Mth.floor(maxZ + 1.0E-7) + 1;
        boolean direct = !level.isDebug();
        int minSection = level.getMinSectionY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                BlockGetter chunk = level.getChunkForCollisions(x >> 4, z >> 4);
                if (chunk == null) {
                    continue;
                }
                if (direct && chunk instanceof LevelChunk levelChunk) {
                    if (!optimized$columnAir(levelChunk.getSections(), minSection, x & 15, z & 15, y0, y1)) {
                        return false;
                    }
                    continue;
                }
                for (int y = y0; y <= y1; y++) {
                    if (!chunk.getBlockState(pos.set(x, y, z)).isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** True if blocks y0..y1 of a column are air; heights outside the sections are air, as in LevelChunk.getBlockState. */
    @Unique
    private static boolean optimized$columnAir(LevelChunkSection[] sections, int minSection, int lx, int lz, int y0, int y1) {
        int y = y0;
        while (y <= y1) {
            int index = (y >> 4) - minSection;
            int sectionTop = (y | 15);
            if (index >= 0 && index < sections.length) {
                LevelChunkSection section = sections[index];
                if (!section.hasOnlyAir()) {
                    int end = Math.min(y1, sectionTop);
                    for (int yy = y; yy <= end; yy++) {
                        if (!section.getBlockState(lx, yy & 15, lz).isAir()) {
                            return false;
                        }
                    }
                }
            }
            y = sectionTop + 1;
        }
        return true;
    }
}
