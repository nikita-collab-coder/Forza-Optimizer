package dev.optimized.mod.chest;

import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Feature {@code baked_chests}: the chest and shulker box textures are stitched into the block atlas a second time,
 * from the same files (so resource packs apply), under sprite names of their own ({@code forza_optimizer:baked/...}).
 * Using vanilla's names in two atlases makes the game warn that duplicate sprites will be rejected in the future.
 */
public final class BakedSprites {
    private BakedSprites() {
    }

    /** The block-atlas sprite name used for a chest or shulker texture. */
    public static Identifier alias(Identifier texture) {
        return Identifier.fromNamespaceAndPath("forza_optimizer", "baked/" + texture.getNamespace() + "/" + texture.getPath());
    }

    /** Every texture a baked chest or shulker box can use. */
    public static Set<Identifier> textures() {
        Set<Identifier> textures = new LinkedHashSet<>();
        for (ChestRenderState.ChestMaterialType material : ChestRenderState.ChestMaterialType.values()) {
            for (ChestType type : ChestType.values()) {
                textures.add(Sheets.chooseSprite(material, type).texture());
            }
        }
        textures.add(Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION.texture());
        for (DyeColor color : DyeColor.values()) {
            textures.add(Sheets.getShulkerBoxSprite(color).texture());
        }
        return textures;
    }
}
