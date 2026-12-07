package dev.optimized.mod.mixin.client;

import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
import dev.optimized.mod.chest.BakedSprites;
import net.minecraft.client.renderer.texture.atlas.sources.SingleFile;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;

/**
 * Feature {@code baked_chests} (restart): the chest and shulker textures are also stitched into the block atlas, under
 * names of their own ({@link BakedSprites}), so that chests and shulker boxes baked into chunk meshes can use them;
 * the chest and shulker atlases themselves are unchanged.
 */
@Mixin(SpriteSourceList.class)
abstract class SpriteSourceListMixin {
    @Shadow
    @Final
    private List<SpriteSource> sources;

    @Inject(method = "load", at = @At("RETURN"))
    private static void optimized$addChestTextures(ResourceManager resourceManager, Identifier atlasId, CallbackInfoReturnable<SpriteSourceList> cir) {
        if (atlasId.equals(AtlasIds.BLOCKS)) {
            List<SpriteSource> sources = ((SpriteSourceListMixin) (Object) cir.getReturnValue()).sources;
            for (Identifier texture : BakedSprites.textures()) {
                sources.add(new SingleFile(texture, Optional.of(BakedSprites.alias(texture))));
            }
        }
    }
}
