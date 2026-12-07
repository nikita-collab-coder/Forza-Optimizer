package dev.optimized.mod.chest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.client.renderer.MultiblockChestResources;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Feature {@code baked_chests} (idea from Enhanced Block Entities, own implementation): the geometry of a closed chest
 * for every material, chest type and facing, taken from vanilla's own {@code ChestModel} exactly as
 * {@code ChestRenderer} poses it, and of a closed shulker box for every colour and facing, posed as
 * {@code ShulkerBoxRenderer} does with its lid shut; texture coordinates are in the block atlas (the chest and shulker
 * textures are added to it, see {@code SpriteSourceListMixin}). Built on the render thread whenever the section compiler is recreated (after
 * every resource reload); read by section compile threads, so the result is immutable.
 */
public final class ChestMeshes {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final Direction[] FACINGS = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** One quad: 4 × (x, y, z, u, v) and the face direction used for block shading. */
    public record Quad(float[] vertices, Direction face) {
    }

    private static volatile @Nullable ChestMeshes current;

    private final Quad[][][] meshes; // [material][type * 4 + facing] -> quads
    private final Quad[][][] shulkers; // [colour id + 1, 0 = undyed][facing ordinal] -> quads

    private ChestMeshes(Quad[][][] meshes, Quad[][][] shulkers) {
        this.meshes = meshes;
        this.shulkers = shulkers;
    }

    /** The closed shulker box's quads ({@code color} null for the undyed box), or null if its texture is missing. */
    public Quad @Nullable [] shulker(@Nullable DyeColor color, Direction facing) {
        return this.shulkers[color == null ? 0 : color.getId() + 1][facing.ordinal()];
    }

    public static @Nullable ChestMeshes current() {
        return current;
    }

    /** The closed chest's quads, or null if its texture is not in the block atlas. */
    public Quad @Nullable [] mesh(ChestRenderState.ChestMaterialType material, ChestType type, Direction facing) {
        int f = switch (facing) {
            case NORTH -> 0;
            case SOUTH -> 1;
            case WEST -> 2;
            case EAST -> 3;
            default -> -1;
        };
        if (f < 0) {
            return null;
        }
        return this.meshes[material.ordinal()][type.ordinal() * 4 + f];
    }

    /** Render thread: rebuilds the meshes from the current models and block atlas. */
    public static void rebuild() {
        Minecraft minecraft = Minecraft.getInstance();
        EntityModelSet models = minecraft.getEntityModels();
        TextureAtlas blocks = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        MultiblockChestResources<ChestModel> chestModels = ChestRenderer.LAYERS.map(layer -> new ChestModel(models.bakeLayer(layer)));
        ChestRenderState.ChestMaterialType[] materials = ChestRenderState.ChestMaterialType.values();
        ChestType[] types = ChestType.values();
        Quad[][][] meshes = new Quad[materials.length][types.length * 4][];
        int missing = 0;
        for (ChestRenderState.ChestMaterialType material : materials) {
            for (ChestType type : types) {
                SpriteId spriteId = Sheets.chooseSprite(material, type);
                TextureAtlasSprite sprite = blocks.getSprite(BakedSprites.alias(spriteId.texture()));
                if (sprite == blocks.missingSprite()) {
                    missing++;
                    continue;
                }
                ChestModel model = chestModels.select(type);
                for (int f = 0; f < 4; f++) {
                    meshes[material.ordinal()][type.ordinal() * 4 + f] = capture(model, sprite, FACINGS[f]);
                }
            }
        }
        Quad[][][] shulkers = new Quad[DyeColor.values().length + 1][Direction.values().length][];
        ModelPart shulkerModel = models.bakeLayer(ModelLayers.SHULKER_BOX);
        for (int c = 0; c < shulkers.length; c++) {
            SpriteId spriteId = c == 0 ? Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION : Sheets.getShulkerBoxSprite(DyeColor.byId(c - 1));
            TextureAtlasSprite sprite = blocks.getSprite(BakedSprites.alias(spriteId.texture()));
            if (sprite == blocks.missingSprite()) {
                missing++;
                continue;
            }
            for (Direction facing : Direction.values()) {
                shulkers[c][facing.ordinal()] = captureShulker(shulkerModel, sprite, facing);
            }
        }
        current = new ChestMeshes(meshes, shulkers);
        LOGGER.info("Baked chest and shulker box meshes built ({} textures missing from the block atlas)", missing);
    }

    /** The lid shut, as {@code ShulkerBoxModel.setupAnim(0)} poses it. */
    private static Quad[] captureShulker(ModelPart root, TextureAtlasSprite sprite, Direction facing) {
        root.getAllParts().forEach(ModelPart::resetPose);
        ModelPart lid = root.getChild("lid");
        lid.setPos(0.0F, 24.0F, 0.0F);
        lid.yRot = 0.0F;
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(ShulkerBoxRenderer.modelTransform(facing));
        Capture capture = new Capture();
        root.render(poseStack, sprite.wrap(capture), 0, 0, -1);
        return capture.quads();
    }

    private static Quad[] capture(ChestModel model, TextureAtlasSprite sprite, Direction facing) {
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(ChestRenderer.modelTransformation(facing));
        model.setupAnim(0.0F);
        Capture capture = new Capture();
        model.root().render(poseStack, sprite.wrap(capture), 0, 0, -1);
        return capture.quads();
    }

    /** Records vertices written by {@code ModelPart.Cube.compile}, four per quad. */
    private static final class Capture implements VertexConsumer {
        private final java.util.List<Quad> quads = new java.util.ArrayList<>();
        private float[] current = new float[20];
        private int vertex;
        private float nx;
        private float ny;
        private float nz;

        Quad[] quads() {
            return this.quads.toArray(new Quad[0]);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.current[this.vertex * 5] = x;
            this.current[this.vertex * 5 + 1] = y;
            this.current[this.vertex * 5 + 2] = z;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.current[this.vertex * 5 + 3] = u;
            this.current[this.vertex * 5 + 4] = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            this.nx = x;
            this.ny = y;
            this.nz = z;
            if (++this.vertex == 4) {
                this.quads.add(new Quad(this.current, Direction.getApproximateNearest(this.nx, this.ny, this.nz)));
                this.current = new float[20];
                this.vertex = 0;
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
