package dev.optimized.mod.render;

import dev.optimized.mod.config.Feature;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;

/**
 * Feature {@code fog_culling} (as Sodium's fog occlusion): with opaque environmental fog that ends before the render
 * distance (under water, in lava or powder snow, with blindness or darkness, in the Nether, during a boss fight),
 * everything further than the fog's end is drawn in the plain fog colour. The game's fog is spherical and reaches full
 * strength at its end, so a chunk section whose nearest point lies beyond it can be skipped: every pixel it would cover
 * is fog colour anyway, and what shows instead (sky or background) is fogged to the same colour.
 * <p>
 * The same holds for the render distance fog (cylindrical, full at the render distance): the game keeps a ring of chunks
 * one chunk wider than the render distance ({@code ChunkTrackingView.isWithinDistance}), parts of which lie wholly
 * beyond it.
 */
public final class FogCulling {
    /** The cull distance is rounded up to this step (blocks), so slowly changing fog does not rebuild the list every frame. */
    private static final float STEP = 8.0F;

    private FogCulling() {
    }

    /**
     * Distance (blocks) beyond which nothing is visible this frame, or {@link Float#POSITIVE_INFINITY} if the fog does
     * not hide anything inside the render distance (or the feature is off).
     */
    public static float cullDistance(FogData fog) {
        if (!Feature.FOG_CULLING.enabled() || fog.color.w() < 1.0F || fog.environmentalEnd >= fog.renderDistanceEnd) {
            return Float.POSITIVE_INFINITY; // translucent fog (debug toggle) or fog beyond the render distance
        }
        return (float) Math.ceil(fog.environmentalEnd / STEP) * STEP;
    }

    /**
     * Distance (blocks, cylindrical as in the fog shader) beyond which the render distance fog hides everything, or
     * {@link Float#POSITIVE_INFINITY} if the feature is off or the fog is not opaque.
     */
    public static float renderDistanceCull(FogData fog) {
        return Feature.FOG_CULLING.enabled() && fog.color.w() >= 1.0F ? fog.renderDistanceEnd : Float.POSITIVE_INFINITY;
    }

    /**
     * Whether the whole section is hidden: further than {@code sphericalDistance} from the camera (environmental fog), or
     * further than {@code cylindricalDistance} in the fog shader's cylindrical measure, max(horizontal distance, height
     * difference) (render distance fog).
     */
    public static boolean isHidden(long sectionNode, Vec3 camera, float sphericalDistance, float cylindricalDistance) {
        double minX = SectionPos.sectionToBlockCoord(SectionPos.x(sectionNode));
        double minY = SectionPos.sectionToBlockCoord(SectionPos.y(sectionNode));
        double minZ = SectionPos.sectionToBlockCoord(SectionPos.z(sectionNode));
        double dx = Math.max(0.0, Math.max(minX - camera.x, camera.x - (minX + 16.0)));
        double dy = Math.max(0.0, Math.max(minY - camera.y, camera.y - (minY + 16.0)));
        double dz = Math.max(0.0, Math.max(minZ - camera.z, camera.z - (minZ + 16.0)));
        double horizontal = dx * dx + dz * dz;
        return horizontal + dy * dy > (double) sphericalDistance * sphericalDistance
                || Math.max(horizontal, dy * dy) > (double) cylindricalDistance * cylindricalDistance;
    }
}
