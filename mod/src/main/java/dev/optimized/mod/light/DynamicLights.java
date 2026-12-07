package dev.optimized.mod.light;

import dev.optimized.mod.config.Feature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Feature {@code dynamic_lights} (idea of LambDynamicLights, own implementation): players holding a light-giving item
 * (a torch, lantern, glowstone, lava bucket… — the light its block gives), dropped light-giving items and burning
 * entities light up the blocks around them. Once a tick the light sources near the camera are collected; a block's
 * light from a source is the source's level minus its distance, and the brighter of that and the world's block light
 * is drawn ({@link #blockLight}). When a source moves to another block, appears or goes out, the chunk sections it
 * lights are rebuilt. Only the picture changes: the world's light values are not touched.
 */
public final class DynamicLights {
    private static final double RANGE = 64.0;

    /** One source: block-centred position and light level. */
    private record Source(double x, double y, double z, int level, long blockPos) {
    }

    /** Snapshot read by section compile threads. */
    private static volatile Source[] sources = new Source[0];

    private DynamicLights() {
    }

    /** Client tick: collects the sources and rebuilds the sections whose dynamic light changed. */
    public static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        Source[] previous = sources;
        Source[] current;
        if (!Feature.DYNAMIC_LIGHTS.enabled() || level == null || minecraft.getCameraEntity() == null) {
            current = new Source[0];
        } else {
            Vec3 camera = minecraft.getCameraEntity().position();
            List<Source> found = new ArrayList<>();
            for (Entity entity : level.entitiesForRendering()) {
                if (entity.distanceToSqr(camera) > RANGE * RANGE) {
                    continue;
                }
                int light = lightOf(entity);
                if (light > 0) {
                    Vec3 eye = entity.getEyePosition();
                    BlockPos pos = BlockPos.containing(eye);
                    found.add(new Source(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, light, pos.asLong()));
                }
            }
            current = found.toArray(new Source[0]);
        }
        if (!same(previous, current)) {
            sources = current;
            for (Source source : previous) {
                if (!contains(current, source)) {
                    markDirty(minecraft, source);
                }
            }
            for (Source source : current) {
                if (!contains(previous, source)) {
                    markDirty(minecraft, source);
                }
            }
        }
    }

    private static int lightOf(Entity entity) {
        int light = entity.isOnFire() ? 15 : 0;
        if (entity instanceof ItemEntity item) {
            light = Math.max(light, lightOf(item.getItem()));
        } else if (entity instanceof LivingEntity living) {
            light = Math.max(light, Math.max(lightOf(living.getMainHandItem()), lightOf(living.getOffhandItem())));
        }
        return light;
    }

    private static int lightOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        if (stack.is(Items.LAVA_BUCKET)) {
            return 15;
        }
        return stack.getItem() instanceof BlockItem blockItem ? blockItem.getBlock().defaultBlockState().getLightEmission() : 0;
    }

    private static boolean same(Source[] a, Source[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (Source source : a) {
            if (!contains(b, source)) {
                return false;
            }
        }
        return true;
    }

    private static boolean contains(Source[] sources, Source source) {
        for (Source other : sources) {
            if (other.blockPos == source.blockPos && other.level == source.level) {
                return true;
            }
        }
        return false;
    }

    /** Rebuilds the sections within the source's reach. */
    private static void markDirty(Minecraft minecraft, Source source) {
        int reach = source.level;
        int minX = SectionPos.blockToSectionCoord(Mth.floor(source.x - reach));
        int maxX = SectionPos.blockToSectionCoord(Mth.floor(source.x + reach));
        int minY = SectionPos.blockToSectionCoord(Mth.floor(source.y - reach));
        int maxY = SectionPos.blockToSectionCoord(Mth.floor(source.y + reach));
        int minZ = SectionPos.blockToSectionCoord(Mth.floor(source.z - reach));
        int maxZ = SectionPos.blockToSectionCoord(Mth.floor(source.z + reach));
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    minecraft.levelExtractor.setSectionDirty(x, y, z);
                }
            }
        }
    }

    /** The dynamic block light at {@code pos} (0 when no source reaches it). Any thread. */
    public static int blockLight(BlockPos pos) {
        Source[] current = sources;
        if (current.length == 0) {
            return 0;
        }
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.5;
        double z = pos.getZ() + 0.5;
        int best = 0;
        for (Source source : current) {
            double dx = x - source.x;
            double dy = y - source.y;
            double dz = z - source.z;
            double distanceSqr = dx * dx + dy * dy + dz * dz;
            if (distanceSqr >= source.level * source.level) {
                continue;
            }
            int light = source.level - (int) Math.sqrt(distanceSqr);
            if (light > best) {
                best = light;
            }
        }
        return best;
    }

    public static boolean active() {
        return sources.length > 0;
    }
}
