package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.access.ChunkCachedReader;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.explosion.ExposureCache;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Feature {@code explosions} (ideas from Lithium's explosion optimizations, own implementation), same results as
 * vanilla:
 * <ul>
 *   <li>block rays: a ray advances 0.3 blocks per step, so consecutive steps are usually in the same block; the block,
 *       fluid and resistance are only looked up again when the ray enters a new block, through the chunk directly.
 *       A block the ray has already put into the set is not offered again on the following steps (that would not change
 *       the set). Everything else (random numbers, power arithmetic, the set of positions and its order) is vanilla's;</li>
 *   <li>entity exposure: see {@link ExposureCache} — a stack of primed TNT asks the same question thousands of times.</li>
 * </ul>
 */
@Mixin(ServerExplosion.class)
abstract class ServerExplosionMixin {
    @Shadow
    @Final
    private ServerLevel level;
    @Shadow
    @Final
    private Vec3 center;
    @Shadow
    @Final
    private float radius;
    @Shadow
    @Final
    private ExplosionDamageCalculator damageCalculator;

    @Inject(method = "calculateExplodedPositions", at = @At("HEAD"), cancellable = true)
    private void optimized$explodedPositions(CallbackInfoReturnable<List<BlockPos>> cir) {
        if (!Feature.EXPLOSIONS.enabled()) {
            return;
        }
        ServerExplosion self = (ServerExplosion) (Object) this;
        ChunkCachedReader reader = (ChunkCachedReader) this.level;
        Set<BlockPos> toBlowSet = new HashSet<>();
        reader.optimized$beginQuery();
        try {
            for (int xx = 0; xx < 16; xx++) {
                for (int yy = 0; yy < 16; yy++) {
                    for (int zz = 0; zz < 16; zz++) {
                        if (xx == 0 || xx == 15 || yy == 0 || yy == 15 || zz == 0 || zz == 15) {
                            double xd = xx / 15.0F * 2.0F - 1.0F;
                            double yd = yy / 15.0F * 2.0F - 1.0F;
                            double zd = zz / 15.0F * 2.0F - 1.0F;
                            double d = Math.sqrt(xd * xd + yd * yd + zd * zd);
                            xd /= d;
                            yd /= d;
                            zd /= d;
                            float remainingPower = this.radius * (0.7F + this.level.getRandom().nextFloat() * 0.6F);
                            double xp = this.center.x;
                            double yp = this.center.y;
                            double zp = this.center.z;
                            BlockPos pos = null;
                            BlockState block = null;
                            boolean inBounds = false;
                            boolean added = false;
                            Optional<Float> resistance = Optional.empty();
                            while (remainingPower > 0.0F) {
                                int bx = Mth.floor(xp);
                                int by = Mth.floor(yp);
                                int bz = Mth.floor(zp);
                                if (pos == null || pos.getX() != bx || pos.getY() != by || pos.getZ() != bz) {
                                    pos = new BlockPos(bx, by, bz);
                                    added = false;
                                    block = reader.optimized$cachedState(pos);
                                    FluidState fluid = block.getFluidState();
                                    inBounds = this.level.isInWorldBounds(pos);
                                    resistance = inBounds
                                            ? this.damageCalculator.getBlockExplosionResistance(self, this.level, pos, block, fluid)
                                            : Optional.empty();
                                }
                                if (!inBounds) {
                                    break;
                                }
                                if (resistance.isPresent()) {
                                    remainingPower -= (resistance.get() + 0.3F) * 0.3F;
                                }
                                // Once this ray has added the block, adding it again on the next steps changes nothing.
                                if (!added && remainingPower > 0.0F && this.damageCalculator.shouldBlockExplode(self, this.level, pos, block, remainingPower)) {
                                    toBlowSet.add(pos);
                                    added = true;
                                }
                                xp += xd * 0.3F;
                                yp += yd * 0.3F;
                                zp += zd * 0.3F;
                                remainingPower -= 0.22500001F;
                            }
                        }
                    }
                }
            }
        } finally {
            reader.optimized$endQuery();
        }
        cir.setReturnValue(new ObjectArrayList<>(toBlowSet));
    }

    @WrapMethod(method = "getSeenPercent")
    private static float optimized$cachedExposure(Vec3 center, Entity entity, Operation<Float> original) {
        if (!Feature.EXPLOSIONS.enabled()) {
            return original.call(center, entity);
        }
        return ExposureCache.seenPercent(center, entity, original);
    }
}
