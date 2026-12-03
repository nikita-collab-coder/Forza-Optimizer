package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.MeshData;
import dev.optimized.mod.access.StagedDrawAppender;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Objects;

/** Lets pre-built geometry join a draw (feature {@code parallel_models}). */
@Mixin(StagedVertexBuffer.class)
abstract class StagedVertexBufferMixin implements StagedDrawAppender {
    @Shadow
    private StagedVertexBuffer.@Nullable Draw lastBuildingDraw;

    @Override
    public Object optimized$takeCurrentDraw() {
        StagedVertexBuffer.Draw draw = Objects.requireNonNull(this.lastBuildingDraw, "No draw is being built");
        ((StagedVertexBufferAccessor) this).optimized$finishLastVertexBuilder(); // earlier geometry stays in front
        return draw;
    }

    @Override
    public void optimized$append(Object draw, MeshData mesh) {
        ((StagedDrawAccessor) draw).optimized$append(mesh);
    }
}
