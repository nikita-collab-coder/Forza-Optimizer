package dev.optimized.mod.lod;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Feature {@code lod}: turns a loaded chunk into a {@link LodChunk}. On the client thread the section block states and
 * biomes are copied (cheap palette copies) and the surface height of each cell is read; the surface biome colours and
 * the simplification are worked out on a LOD thread.
 */
public final class LodIngest {
    /** Below this depth under a column's top, everything is merged into one run (caves are invisible from far). */
    private static final int KEEP_DEPTH = 24;

    private LodIngest() {
    }

    /** Biome colours of the surface of every column: grass, foliage, water. */
    private record Tints(int[] grass, int[] foliage, int[] water) {
    }

    /** Client thread: queues the chunk for simplification into the current store, if it belongs to its level. */
    public static void ingest(LevelChunk chunk) {
        LodStore store = LodStore.current();
        if (store == null || store.level() != chunk.getLevel() || !(chunk.getLevel() instanceof ClientLevel)) {
            return;
        }
        LevelChunkSection[] sections = chunk.getSections();
        List<@Nullable PalettedContainer<BlockState>> copies = new ArrayList<>(sections.length);
        List<PalettedContainerRO<Holder<Biome>>> biomes = new ArrayList<>(sections.length);
        boolean any = false;
        for (LevelChunkSection section : sections) {
            biomes.add(section.getBiomes().copy());
            if (section.hasOnlyAir()) {
                copies.add(null);
            } else {
                copies.add(section.getStates().copy());
                any = true;
            }
        }
        if (!any) {
            return;
        }
        int chunkX = chunk.getPos().x();
        int chunkZ = chunk.getPos().z();
        int minY = chunk.getMinY();
        int[] surface = surfaceHeights(chunk);
        LodWorker.submit(() -> {
            if (LodStore.current() == store) {
                Tints tints = surfaceTints(biomes, surface, minY, chunkX << 4, chunkZ << 4);
                store.put(chunkX, chunkZ, simplify(copies, minY, tints));
            }
        });
    }

    /** Client thread: queues every chunk the client has within its render distance (used when a store is created). */
    static void ingestLoaded(ClientLevel level) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return; // joining: no chunks yet, they are ingested as they arrive
        }
        int radius = minecraft.options.getEffectiveRenderDistance() + 1;
        int centerX = minecraft.player.chunkPosition().x();
        int centerZ = minecraft.player.chunkPosition().z();
        for (int z = centerZ - radius; z <= centerZ + radius; z++) {
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) {
                    ingest(chunk);
                }
            }
        }
    }

    /** Height of the surface at the corner block of every cell (client thread: heightmaps are not thread-safe). */
    private static int[] surfaceHeights(LevelChunk chunk) {
        int[] surface = new int[LodChunk.CELLS * LodChunk.CELLS];
        for (int cz = 0; cz < LodChunk.CELLS; cz++) {
            for (int cx = 0; cx < LodChunk.CELLS; cx++) {
                int height = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, cx * LodChunk.CELL, cz * LodChunk.CELL);
                surface[cx + cz * LodChunk.CELLS] = Math.max(chunk.getMinY(), height);
            }
        }
        return surface;
    }

    /**
     * Grass, foliage and water colours of the biome at each cell's surface. Unblended: vanilla blends over a few
     * blocks, far less than a LOD cell, and blending here cost 25 biome lookups per colour on the client thread.
     */
    private static Tints surfaceTints(List<PalettedContainerRO<Holder<Biome>>> biomes, int[] surface, int minY, int baseX, int baseZ) {
        int n = LodChunk.CELLS * LodChunk.CELLS;
        Tints tints = new Tints(new int[n], new int[n], new int[n]);
        for (int cz = 0; cz < LodChunk.CELLS; cz++) {
            for (int cx = 0; cx < LodChunk.CELLS; cx++) {
                int i = cx + cz * LodChunk.CELLS;
                int lx = cx * LodChunk.CELL;
                int lz = cz * LodChunk.CELL;
                int relativeY = surface[i] - minY;
                int section = Math.min(relativeY >> 4, biomes.size() - 1);
                int quartY = Math.min((relativeY - (section << 4)) >> 2, 3);
                Biome biome = biomes.get(section).get(lx >> 2, quartY, lz >> 2).value();
                tints.grass[i] = BiomeColors.GRASS_COLOR_RESOLVER.getColor(biome, baseX + lx, baseZ + lz);
                tints.foliage[i] = BiomeColors.FOLIAGE_COLOR_RESOLVER.getColor(biome, baseX + lx, baseZ + lz);
                tints.water[i] = BiomeColors.WATER_COLOR_RESOLVER.getColor(biome, baseX + lx, baseZ + lz);
            }
        }
        return tints;
    }

    static LodChunk simplify(List<@Nullable PalettedContainer<BlockState>> sections, int minY, Tints tints) {
        BlockColors blockColors = Minecraft.getInstance().getBlockColors();
        int[][] runs = new int[LodChunk.CELLS * LodChunk.CELLS][];
        int[] cellIds = new int[LodChunk.CELL * LodChunk.CELL];
        int[] cellCounts = new int[LodChunk.CELL * LodChunk.CELL];
        StateIds stateIds = new StateIds();
        IntArrayList column = new IntArrayList();
        for (int cz = 0; cz < LodChunk.CELLS; cz++) {
            for (int cx = 0; cx < LodChunk.CELLS; cx++) {
                column.clear();
                int runStart = 0;
                int runState = -1;
                int lastY = minY - 1;
                for (int s = 0; s < sections.size(); s++) {
                    PalettedContainer<BlockState> states = sections.get(s);
                    for (int ly = 0; ly < 16; ly++) {
                        int y = minY + s * 16 + ly;
                        int state = states == null ? -1 : representative(states, cx, ly, cz, cellIds, cellCounts, stateIds);
                        if (state != runState) {
                            if (runState >= 0) {
                                column.add(runStart);
                                column.add(y - 1);
                                column.add(runState);
                            }
                            runState = state;
                            runStart = y;
                        }
                        lastY = y;
                    }
                }
                if (runState >= 0) {
                    column.add(runStart);
                    column.add(lastY);
                    column.add(runState);
                }
                int cell = cx + cz * LodChunk.CELLS;
                runs[cell] = finishColumn(column, cell, tints, blockColors);
            }
        }
        return new LodChunk(runs);
    }

    /**
     * Orders a column's runs (built bottom to top as minY, maxY, state triples) top to bottom, merges everything
     * deeper than {@value #KEEP_DEPTH} blocks under the top into one run of the most common block there, and adds
     * the biome tint of each run.
     */
    private static int[] finishColumn(IntArrayList bottomUp, int cell, Tints tints, BlockColors blockColors) {
        int count = bottomUp.size() / 3;
        if (count == 0) {
            return new int[0];
        }
        int top = bottomUp.getInt((count - 1) * 3 + 1);
        int cut = top - KEEP_DEPTH;
        IntArrayList out = new IntArrayList();
        Int2IntOpenHashMap deep = new Int2IntOpenHashMap();
        int deepBottom = Integer.MAX_VALUE;
        int deepTop = Integer.MIN_VALUE;
        for (int r = count - 1; r >= 0; r--) {
            int lo = bottomUp.getInt(r * 3);
            int hi = bottomUp.getInt(r * 3 + 1);
            int state = bottomUp.getInt(r * 3 + 2);
            if (hi >= cut) {
                int keptLo = Math.max(lo, cut);
                add(out, keptLo, hi, state, cell, tints, blockColors);
                if (lo < cut) {
                    deep.addTo(state, cut - lo);
                    deepBottom = Math.min(deepBottom, lo);
                    deepTop = Math.max(deepTop, cut - 1);
                }
            } else {
                deep.addTo(state, hi - lo + 1);
                deepBottom = Math.min(deepBottom, lo);
                deepTop = Math.max(deepTop, hi);
            }
        }
        if (!deep.isEmpty()) {
            int best = -1;
            int bestCount = -1;
            for (Int2IntOpenHashMap.Entry e : deep.int2IntEntrySet()) {
                if (e.getIntValue() > bestCount) {
                    bestCount = e.getIntValue();
                    best = e.getIntKey();
                }
            }
            // merge with the last kept run if it is the same block and touches it
            int n = out.size();
            if (n >= LodChunk.STRIDE && out.getInt(n - 2) == best && out.getInt(n - 4) == deepTop + 1) {
                out.set(n - 4, deepBottom);
            } else {
                add(out, deepBottom, deepTop, best, cell, tints, blockColors);
            }
        }
        return out.toIntArray();
    }

    private static void add(IntArrayList out, int lo, int hi, int state, int cell, Tints tints, BlockColors blockColors) {
        out.add(lo);
        out.add(hi);
        out.add(state);
        out.add(tint(state, cell, tints, blockColors));
    }

    /** Which biome colour tints a block: water, foliage (leaves, vines) or grass; NO_TINT if it is not tinted. */
    private static int tint(int stateId, int cell, Tints tints, BlockColors blockColors) {
        BlockState state = Block.BLOCK_STATE_REGISTRY.byId(stateId);
        if (state == null) {
            return LodChunk.NO_TINT;
        }
        if (state.getBlock() instanceof LiquidBlock && state.getFluidState().is(FluidTags.WATER)) {
            return tints.water[cell];
        }
        if (blockColors.getTintSources(state).isEmpty()) {
            return LodChunk.NO_TINT;
        }
        if (state.is(BlockTags.LEAVES) || state.is(Blocks.VINE)) {
            return tints.foliage[cell];
        }
        return tints.grass[cell];
    }

    /** Per state id: 1 if the block is drawn in the LOD, 2 if not, 0 not computed yet (racing fills agree). */
    private static volatile byte[] visibility = new byte[0];

    /**
     * Blocks you can walk through (plants, flowers, leaf litter, torches) are left out: as 2×2 columns they would
     * look like solid blocks. Fluids and snow cover stay.
     */
    private static boolean visibleFromFar(BlockState state, int id) {
        byte[] table = visibility;
        if (id >= table.length) {
            byte[] grown = new byte[Math.max(id + 1, Block.BLOCK_STATE_REGISTRY.size())];
            System.arraycopy(table, 0, grown, 0, table.length);
            visibility = table = grown;
        }
        byte v = table[id];
        if (v == 0) {
            boolean visible = !state.getFluidState().isEmpty() || state.getBlock() instanceof SnowLayerBlock // thin snow has no collision
                    || !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
            v = (byte) (visible ? 1 : 2);
            table[id] = v;
        }
        return v == 1;
    }

    /**
     * {@code Block.getId} is an identity hash lookup in a table of every block state (cache misses on each call); a
     * section holds only a few states, so recent answers are kept in a small direct-mapped table.
     */
    private static final class StateIds {
        private static final int SIZE = 64;
        private final BlockState[] states = new BlockState[SIZE];
        private final int[] ids = new int[SIZE];

        int id(BlockState state) {
            int slot = System.identityHashCode(state) & (SIZE - 1);
            if (this.states[slot] == state) {
                return this.ids[slot];
            }
            int id = Block.getId(state);
            this.states[slot] = state;
            this.ids[slot] = id;
            return id;
        }
    }

    private static int representative(PalettedContainer<BlockState> states, int cx, int ly, int cz, int[] ids, int[] counts, StateIds stateIds) {
        // A cell has CELL² blocks: count them in small arrays (first id to reach a higher count wins, as before).
        int distinct = 0;
        int filled = 0;
        int best = -1;
        int bestCount = 0;
        for (int dz = 0; dz < LodChunk.CELL; dz++) {
            for (int dx = 0; dx < LodChunk.CELL; dx++) {
                BlockState state = states.get(cx * LodChunk.CELL + dx, ly, cz * LodChunk.CELL + dz);
                if (state.isAir()) {
                    continue;
                }
                int id = stateIds.id(state);
                if (!visibleFromFar(state, id)) {
                    continue;
                }
                filled++;
                int slot = 0;
                while (slot < distinct && ids[slot] != id) {
                    slot++;
                }
                if (slot == distinct) {
                    ids[slot] = id;
                    counts[slot] = 0;
                    distinct++;
                }
                int count = ++counts[slot];
                if (count > bestCount) {
                    bestCount = count;
                    best = id;
                }
            }
        }
        return filled >= LodChunk.MIN_FILLED ? best : -1;
    }
}
