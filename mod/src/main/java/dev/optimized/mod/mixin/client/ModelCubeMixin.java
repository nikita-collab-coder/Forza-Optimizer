package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code fast_models}: an entity model cube has 24 polygon vertices but only 8 distinct corners. Vanilla
 * transforms every vertex; here each distinct corner is transformed once with the same
 * {@code Matrix4f.transformPosition} call, then the vertices are emitted in vanilla order with vanilla values. Equal
 * inputs give bit-identical outputs (Java float arithmetic is strict), so the geometry is unchanged.
 */
@Mixin(ModelPart.Cube.class)
abstract class ModelCubeMixin {
    @Unique
    private static final int OPTIMIZED$MAX_CORNERS = 8;

    @Shadow
    @Final
    public ModelPart.Polygon[] polygons;

    /** Distinct corner positions (x, y, z triples, world units); null until first use. */
    @Unique
    private float[] optimized$corners;

    /** Corner index of each polygon vertex, in vanilla emission order; null if the cube has an unusual shape. */
    @Unique
    private byte[] optimized$cornerOfVertex;

    @Unique
    private boolean optimized$cornersComputed;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void optimized$compileByCorners(PoseStack.Pose pose, VertexConsumer builder, int lightCoords, int overlayCoords,
                                            int color, CallbackInfo ci) {
        if (!Feature.FAST_MODELS.enabled()) {
            return;
        }
        if (!this.optimized$cornersComputed) {
            this.optimized$computeCorners();
        }
        float[] corners = this.optimized$corners;
        byte[] cornerOfVertex = this.optimized$cornerOfVertex;
        if (cornerOfVertex == null) {
            return; // more than 8 distinct positions: keep vanilla
        }

        Matrix4f matrix = pose.pose();
        Vector3f scratch = new Vector3f();
        int cornerCount = corners.length / 3;
        float[] transformed = new float[OPTIMIZED$MAX_CORNERS * 3];
        for (int c = 0; c < cornerCount; c++) {
            Vector3f p = matrix.transformPosition(corners[c * 3], corners[c * 3 + 1], corners[c * 3 + 2], scratch);
            transformed[c * 3] = p.x();
            transformed[c * 3 + 1] = p.y();
            transformed[c * 3 + 2] = p.z();
        }

        int k = 0;
        for (ModelPart.Polygon polygon : this.polygons) {
            Vector3f normal = pose.transformNormal(polygon.normal(), scratch);
            float nx = normal.x();
            float ny = normal.y();
            float nz = normal.z();
            for (ModelPart.Vertex vertex : polygon.vertices()) {
                int c = cornerOfVertex[k++] * 3;
                builder.addVertex(transformed[c], transformed[c + 1], transformed[c + 2], color, vertex.u(), vertex.v(),
                        overlayCoords, lightCoords, nx, ny, nz);
            }
        }
        ci.cancel();
    }

    /** Deduplicates vertex positions by exact float value. Racing threads compute the same immutable arrays. */
    @Unique
    private void optimized$computeCorners() {
        int vertexCount = 0;
        for (ModelPart.Polygon polygon : this.polygons) {
            vertexCount += polygon.vertices().length;
        }
        float[] corners = new float[OPTIMIZED$MAX_CORNERS * 3];
        byte[] cornerOfVertex = new byte[vertexCount];
        int count = 0;
        int k = 0;
        for (ModelPart.Polygon polygon : this.polygons) {
            for (ModelPart.Vertex vertex : polygon.vertices()) {
                float x = vertex.worldX();
                float y = vertex.worldY();
                float z = vertex.worldZ();
                int found = -1;
                for (int c = 0; c < count; c++) {
                    if (Float.floatToRawIntBits(corners[c * 3]) == Float.floatToRawIntBits(x)
                            && Float.floatToRawIntBits(corners[c * 3 + 1]) == Float.floatToRawIntBits(y)
                            && Float.floatToRawIntBits(corners[c * 3 + 2]) == Float.floatToRawIntBits(z)) {
                        found = c;
                        break;
                    }
                }
                if (found < 0) {
                    if (count == OPTIMIZED$MAX_CORNERS) {
                        this.optimized$cornerOfVertex = null;
                        this.optimized$cornersComputed = true;
                        return;
                    }
                    found = count++;
                    corners[found * 3] = x;
                    corners[found * 3 + 1] = y;
                    corners[found * 3 + 2] = z;
                }
                cornerOfVertex[k++] = (byte) found;
            }
        }
        float[] exact = new float[count * 3];
        System.arraycopy(corners, 0, exact, 0, exact.length);
        this.optimized$corners = exact;
        this.optimized$cornerOfVertex = cornerOfVertex;
        this.optimized$cornersComputed = true;
    }
}
