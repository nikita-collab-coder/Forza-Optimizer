package dev.optimized.mod.lod;

import dev.optimized.mod.mixin.client.SpriteContentsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Feature {@code lod}: how a block looks from far away — per face (top, side, bottom) the average colour of the
 * texture the block's model uses there, and whether that face is tinted with the biome colour. Built on the render
 * thread from the loaded block models and atlas, once per resource reload; the LOD threads only read the finished,
 * immutable table.
 */
public final class LodColors {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    public static final int TOP = 0;
    public static final int SIDE = 1;
    public static final int BOTTOM = 2;
    private static final float WATER_DEPTH_SHADE = 0.72F;

    /** Colours per state id and face ({@code id * 3 + face}): ARGB, alpha = tinted (0xFF) or not (0xFE). */
    private static volatile int @Nullable [] table;
    /** Corner of each face's sprite in the block atlas ({@code (id * 3 + face) * 2}: u, v). */
    private static volatile float @Nullable [] corners;
    /** Size of one block sprite in the atlas (u, v). */
    private static volatile float spriteU = 1.0F / 64;
    private static volatile float spriteV = 1.0F / 64;
    /** The atlas the block sprites are in. */
    private static volatile net.minecraft.resources.@Nullable Identifier atlas;
    private static @Nullable BlockStateModelSet builtFrom;

    private LodColors() {
    }

    /** True once the table matches the current block models; builds it if needed. Render thread only. */
    public static boolean ensure() {
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        if (models == builtFrom && table != null) {
            return true;
        }
        long start = System.nanoTime();
        int size = Block.BLOCK_STATE_REGISTRY.size();
        int[] colors = new int[size * 3];
        float[] uv = new float[size * 6];
        Map<TextureAtlasSprite, Integer> averages = new IdentityHashMap<>();
        List<BlockStateModelPart> parts = new ArrayList<>();
        RandomSource random = RandomSource.create(42L);
        for (int id = 0; id < size; id++) {
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(id);
            if (state == null || state.isAir()) {
                continue;
            }
            BlockStateModel model = models.get(state);
            parts.clear();
            random.setSeed(42L);
            model.collectParts(random, parts);
            int fallback = fallbackColor(state, model, averages);
            TextureAtlasSprite fallbackSprite = fallbackSprite(state, model);
            Direction[] directions = {Direction.UP, Direction.NORTH, Direction.DOWN};
            for (int face = 0; face < 3; face++) {
                BakedQuad quad = faceQuad(parts, directions[face]);
                int i = id * 3 + face;
                colors[i] = quad != null ? quadColor(quad, averages) : fallback;
                TextureAtlasSprite sprite = quad != null ? quad.materialInfo().sprite() : fallbackSprite;
                uv[i * 2] = sprite.getU0();
                uv[i * 2 + 1] = sprite.getV0();
            }
        }
        TextureAtlasSprite reference = models.get(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()).particleMaterial().sprite();
        spriteU = reference.getU1() - reference.getU0();
        spriteV = reference.getV1() - reference.getV0();
        atlas = reference.atlasLocation();
        corners = uv;
        table = colors;
        builtFrom = models;
        LOGGER.info("LOD block colours built for {} states in {} ms", size, (System.nanoTime() - start) / 1_000_000);
        return true;
    }

    /** ARGB colour of a face of a block state, multiplied by {@code tint} when the face is biome-tinted. */
    static int color(int stateId, int face, int tint) {
        int[] colors = table;
        if (colors == null || stateId < 0 || stateId * 3 + face >= colors.length) {
            return 0xFF808080;
        }
        int c = colors[stateId * 3 + face];
        if ((c >>> 24) == 0xFF && tint != LodChunk.NO_TINT) {
            return ARGB.multiply(c | 0xFF000000, tint | 0xFF000000);
        }
        return c | 0xFF000000;
    }

    /** The first quad facing {@code direction}, else one of the model's other quads (crosses, rotated parts). */
    private static @Nullable BakedQuad faceQuad(List<BlockStateModelPart> parts, Direction direction) {
        for (BlockStateModelPart part : parts) {
            List<BakedQuad> quads = part.getQuads(direction);
            if (!quads.isEmpty()) {
                return quads.getFirst();
            }
        }
        for (BlockStateModelPart part : parts) {
            List<BakedQuad> quads = part.getQuads(null);
            if (!quads.isEmpty()) {
                return quads.getFirst();
            }
        }
        return null;
    }

    private static TextureAtlasSprite fallbackSprite(BlockState state, BlockStateModel model) {
        if (!state.getFluidState().isEmpty()) {
            return Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state.getFluidState()).stillMaterial().sprite();
        }
        return model.particleMaterial().sprite();
    }

    /** Whether a face of a block state is tinted with the biome colour. */
    static boolean tinted(int stateId, int face) {
        int[] colors = table;
        return colors != null && stateId >= 0 && stateId * 3 + face < colors.length && (colors[stateId * 3 + face] >>> 24) == 0xFF;
    }

    static float spriteCornerU(int stateId, int face) {
        float[] uv = corners;
        return uv == null || (stateId * 3 + face) * 2 >= uv.length ? 0.0F : uv[(stateId * 3 + face) * 2];
    }

    static float spriteCornerV(int stateId, int face) {
        float[] uv = corners;
        return uv == null || (stateId * 3 + face) * 2 + 1 >= uv.length ? 0.0F : uv[(stateId * 3 + face) * 2 + 1];
    }

    public static net.minecraft.resources.@Nullable Identifier atlas() {
        return atlas;
    }

    public static float spriteU() {
        return spriteU;
    }

    public static float spriteV() {
        return spriteV;
    }

    private static int quadColor(BakedQuad quad, Map<TextureAtlasSprite, Integer> averages) {
        int rgb = averages.computeIfAbsent(quad.materialInfo().sprite(), LodColors::average);
        return (rgb & 0xFFFFFF) | (quad.materialInfo().isTinted() ? 0xFF000000 : 0xFE000000);
    }

    /** Blocks without model quads (fluids, block entities): the particle texture, or the map colour. */
    private static int fallbackColor(BlockState state, BlockStateModel model, Map<TextureAtlasSprite, Integer> averages) {
        if (!state.getFluidState().isEmpty()) {
            FluidModel fluid = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state.getFluidState());
            int rgb = averages.computeIfAbsent(fluid.stillMaterial().sprite(), LodColors::average) & 0xFFFFFF;
            if (fluid.tintSource() != null) {
                // water is biome-tinted and translucent: from far it looks darker than its texture (the depth shows)
                return ARGB.scaleRGB(rgb, WATER_DEPTH_SHADE) & 0xFFFFFF | 0xFF000000;
            }
            return rgb | 0xFE000000;
        }
        int map = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
        if (map != 0) {
            return map | 0xFE000000;
        }
        return (averages.computeIfAbsent(model.particleMaterial().sprite(), LodColors::average) & 0xFFFFFF) | 0xFE000000;
    }

    /** Average colour of the opaque pixels of a sprite's first frame. */
    private static int average(TextureAtlasSprite sprite) {
        SpriteContents contents = sprite.contents();
        var image = ((SpriteContentsAccessor) contents).optimized$originalImage();
        int w = Math.min(contents.width(), image.getWidth());
        int h = Math.min(contents.height(), image.getHeight());
        long r = 0;
        long g = 0;
        long b = 0;
        long weight = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = image.getPixel(x, y);
                int a = ARGB.alpha(argb);
                if (a == 0) {
                    continue;
                }
                r += (long) ARGB.red(argb) * a;
                g += (long) ARGB.green(argb) * a;
                b += (long) ARGB.blue(argb) * a;
                weight += a;
            }
        }
        if (weight == 0) {
            return 0x808080;
        }
        return ARGB.color(0, (int) (r / weight), (int) (g / weight), (int) (b / weight)) & 0xFFFFFF;
    }
}
