package dev.optimized.mod.mixin.client;

import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
import net.minecraft.client.renderer.texture.atlas.sources.DirectoryLister;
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

/**
 * Feature {@code baked_chests} (restart): the chest textures are also stitched into the block atlas, so that chests
 * baked into chunk meshes can use them. Same source as vanilla's own chest atlas definition; the chest atlas itself is
 * unchanged.
 */
@Mixin(SpriteSourceList.class)
abstract class SpriteSourceListMixin {
    @Shadow
    @Final
    private List<SpriteSource> sources;

    @Inject(method = "load", at = @At("RETURN"))
    private static void optimized$addChestTextures(ResourceManager resourceManager, Identifier atlasId, CallbackInfoReturnable<SpriteSourceList> cir) {
        if (atlasId.equals(AtlasIds.BLOCKS)) {
            ((SpriteSourceListMixin) (Object) cir.getReturnValue()).sources.add(new DirectoryLister("entity/chest", "entity/chest/"));
        }
    }
}
