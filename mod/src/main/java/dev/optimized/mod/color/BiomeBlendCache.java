package dev.optimized.mod.color;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.BiomeManager;
import dev.optimized.mod.mixin.client.BiomeManagerAccessor;

/**
 * Feature {@code biome_blend}: blended biome colours (grass, foliage, water) without recomputing shared samples.
 * Vanilla averages the unblended colour of the (2r+1)² positions around a block, so neighbouring blocks recompute
 * the same biome lookups up to 25 times (radius 2). This cache keeps the unblended colours of the section being
 * built, so each position's colour is worked out once per section and resolver; the biome behind it is looked up
 * once per section for all resolvers (grass, foliage and water of one section read the same positions, and the
 * fuzzed biome lookup is the expensive part). The fuzzing is {@link BiomeManager#getBiome} step for step, fed from
 * {@link QuartCache}: the ~6400 block lookups of a section touch a few hundred quarts, so each quart's noise biome
 * is read from its chunk once and its fiddle offsets (six LCG rounds of the zoom seed) are worked out once. The sum and the integer division are the vanilla ones, so the result is bit-identical.
 * <p>
 * One instance per thread (section builds run on several workers). A slot is reused only for the same level
 * {@code epoch} (bumped whenever chunk biome data may have changed), blend radius, colour resolver and section.
 */
public final class BiomeBlendCache {
    private static final int SLOTS = 4;

    private final Slot[] slots = new Slot[SLOTS];
    /** Biomes of the section being built, shared by all slots; same index layout and validity key as a slot. */
    private final Slot biomes = new Slot(null);
    private Biome[] biomeValues;
    private final QuartCache quarts = new QuartCache();
    private int nextVictim;

    public int blend(ClientLevel level, BlockPos pos, ColorResolver resolver, int radius, int epoch) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        Slot slot = this.slot(resolver, radius, epoch, x >> 4, y >> 4, z >> 4);
        Slot biomes = this.biomes;
        if (!biomes.matches(radius, epoch, x >> 4, y >> 4, z >> 4)) {
            boolean resized = biomes.reset(radius, epoch, x >> 4, y >> 4, z >> 4);
            if (resized || this.biomeValues == null) {
                this.biomeValues = new Biome[biomes.stamps.length];
            }
            long seed = ((BiomeManagerAccessor) level.getBiomeManager()).optimized$zoomSeed();
            this.quarts.reset(seed, radius, x >> 4, y >> 4, z >> 4);
        }
        QuartCache quarts = this.quarts;
        quarts.level = level;
        Biome[] biomeValues = this.biomeValues;
        int width = slot.width;
        int baseX = (slot.sectionX << 4) - radius;
        int baseZ = (slot.sectionZ << 4) - radius;
        int layer = (y & 15) * width * width;
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int sz = z - radius; sz <= z + radius; sz++) {
            int row = layer + (sz - baseZ) * width - baseX;
            for (int sx = x - radius; sx <= x + radius; sx++) {
                int index = row + sx;
                int color;
                if (slot.stamps[index] == slot.stamp) {
                    color = slot.colors[index];
                } else {
                    Biome biome;
                    if (biomes.stamps[index] == biomes.stamp) {
                        biome = biomeValues[index];
                    } else {
                        biome = quarts.zoomedBiome(sx, y, sz);
                        biomeValues[index] = biome;
                        biomes.stamps[index] = biomes.stamp;
                    }
                    color = resolver.getColor(biome, sx, sz);
                    slot.colors[index] = color;
                    slot.stamps[index] = slot.stamp;
                }
                red += ARGB.red(color);
                green += ARGB.green(color);
                blue += ARGB.blue(color);
            }
        }
        quarts.level = null;
        int count = (radius * 2 + 1) * (radius * 2 + 1);
        return ARGB.color(red / count, green / count, blue / count);
    }

    private Slot slot(ColorResolver resolver, int radius, int epoch, int sectionX, int sectionY, int sectionZ) {
        Slot found = null;
        for (Slot slot : this.slots) {
            if (slot != null && slot.resolver == resolver) {
                found = slot;
                break;
            }
        }
        if (found == null) {
            found = new Slot(resolver);
            this.slots[this.nextVictim] = found;
            this.nextVictim = (this.nextVictim + 1) % SLOTS;
        }
        if (!found.matches(radius, epoch, sectionX, sectionY, sectionZ)) {
            if (found.reset(radius, epoch, sectionX, sectionY, sectionZ) || found.colors == null) {
                found.colors = new int[found.stamps.length];
            }
        }
        return found;
    }

    private static final class Slot {
        final ColorResolver resolver;
        int radius = -1;
        int width;
        int epoch;
        int sectionX;
        int sectionY;
        int sectionZ;
        int[] colors;
        int[] stamps;
        int stamp;

        Slot(ColorResolver resolver) {
            this.resolver = resolver;
        }

        boolean matches(int radius, int epoch, int sectionX, int sectionY, int sectionZ) {
            return this.stamps != null && this.radius == radius && this.epoch == epoch && this.sectionX == sectionX
                    && this.sectionY == sectionY && this.sectionZ == sectionZ;
        }

        /** Starts a new generation for the given key; true if the arrays were reallocated for a new radius. */
        boolean reset(int radius, int epoch, int sectionX, int sectionY, int sectionZ) {
            boolean resized = radius != this.radius || this.stamps == null;
            if (resized) {
                this.width = 16 + 2 * radius;
                this.stamps = new int[16 * this.width * this.width];
                this.stamp = 0;
            }
            this.radius = radius;
            this.epoch = epoch;
            this.sectionX = sectionX;
            this.sectionY = sectionY;
            this.sectionZ = sectionZ;
            if (this.stamp == Integer.MAX_VALUE) {
                java.util.Arrays.fill(this.stamps, 0);
                this.stamp = 0;
            }
            this.stamp++;
            return resized;
        }
    }

    /**
     * Noise biomes and fiddle offsets of the quarts (4×4×4 blocks) around the section being built: every quart the
     * zoom of its blocks can pick, i.e. the quarts of the blocks shifted by -2 plus one in each direction.
     * The level is set only while {@link #blend} runs, so a worker thread's cache never keeps a closed level alive.
     */
    private static final class QuartCache {
        private ClientLevel level;
        private long seed;
        private int minX;
        private int minY;
        private int minZ;
        private int sizeX;
        private int sizeY;
        private int sizeZ;
        private Holder<Biome>[] values;
        private int[] stamps;
        private double[] fiddles;
        private int[] fiddleStamps;
        private int stamp;

        @SuppressWarnings("unchecked")
        void reset(long seed, int radius, int sectionX, int sectionY, int sectionZ) {
            this.seed = seed;
            int blockX = sectionX << 4;
            int blockY = sectionY << 4;
            int blockZ = sectionZ << 4;
            this.minX = (blockX - radius - 2) >> 2;
            this.minY = (blockY - 2) >> 2;
            this.minZ = (blockZ - radius - 2) >> 2;
            this.sizeX = ((blockX + 15 + radius - 2) >> 2) + 2 - this.minX;
            this.sizeY = ((blockY + 15 - 2) >> 2) + 2 - this.minY;
            this.sizeZ = ((blockZ + 15 + radius - 2) >> 2) + 2 - this.minZ;
            int size = this.sizeX * this.sizeY * this.sizeZ;
            if (this.stamps == null || this.stamps.length < size) {
                this.values = (Holder<Biome>[]) new Holder<?>[size];
                this.stamps = new int[size];
                this.fiddles = new double[size * 3];
                this.fiddleStamps = new int[size];
                this.stamp = 0;
            }
            if (this.stamp == Integer.MAX_VALUE) {
                java.util.Arrays.fill(this.stamps, 0);
                java.util.Arrays.fill(this.fiddleStamps, 0);
                this.stamp = 0;
            }
            this.stamp++;
        }

        /** {@link BiomeManager#getBiome(int, int, int)} with the same arithmetic, so the same corner wins. */
        Biome zoomedBiome(int x, int y, int z) {
            int absX = x - 2;
            int absY = y - 2;
            int absZ = z - 2;
            int parentX = absX >> 2;
            int parentY = absY >> 2;
            int parentZ = absZ >> 2;
            double fractX = (absX & 3) / 4.0;
            double fractY = (absY & 3) / 4.0;
            double fractZ = (absZ & 3) / 4.0;
            int minI = 0;
            double minFiddledDistance = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 8; i++) {
                boolean xEven = (i & 4) == 0;
                boolean yEven = (i & 2) == 0;
                boolean zEven = (i & 1) == 0;
                int cornerX = xEven ? parentX : parentX + 1;
                int cornerY = yEven ? parentY : parentY + 1;
                int cornerZ = zEven ? parentZ : parentZ + 1;
                double distanceX = xEven ? fractX : fractX - 1.0;
                double distanceY = yEven ? fractY : fractY - 1.0;
                double distanceZ = zEven ? fractZ : fractZ - 1.0;
                double next = this.fiddledDistance(cornerX, cornerY, cornerZ, distanceX, distanceY, distanceZ);
                if (minFiddledDistance > next) {
                    minI = i;
                    minFiddledDistance = next;
                }
            }
            int biomeX = (minI & 4) == 0 ? parentX : parentX + 1;
            int biomeY = (minI & 2) == 0 ? parentY : parentY + 1;
            int biomeZ = (minI & 1) == 0 ? parentZ : parentZ + 1;
            return this.noiseBiome(biomeX, biomeY, biomeZ).value();
        }

        private double fiddledDistance(int quartX, int quartY, int quartZ, double distanceX, double distanceY, double distanceZ) {
            int index = this.index(quartX, quartY, quartZ);
            double[] fiddles = this.fiddles;
            if (index < 0) {
                double[] own = new double[3];
                fiddles(this.seed, quartX, quartY, quartZ, own, 0);
                return Mth.square(distanceZ + own[2]) + Mth.square(distanceY + own[1]) + Mth.square(distanceX + own[0]);
            }
            int at = index * 3;
            if (this.fiddleStamps[index] != this.stamp) {
                fiddles(this.seed, quartX, quartY, quartZ, fiddles, at);
                this.fiddleStamps[index] = this.stamp;
            }
            return Mth.square(distanceZ + fiddles[at + 2]) + Mth.square(distanceY + fiddles[at + 1])
                    + Mth.square(distanceX + fiddles[at]);
        }

        /** The three offsets {@code BiomeManager.getFiddledDistance} derives from the seed and the corner. */
        private static void fiddles(long seed, int x, int y, int z, double[] out, int at) {
            long rval = seed;
            rval = LinearCongruentialGenerator.next(rval, x);
            rval = LinearCongruentialGenerator.next(rval, y);
            rval = LinearCongruentialGenerator.next(rval, z);
            rval = LinearCongruentialGenerator.next(rval, x);
            rval = LinearCongruentialGenerator.next(rval, y);
            rval = LinearCongruentialGenerator.next(rval, z);
            out[at] = fiddle(rval);
            rval = LinearCongruentialGenerator.next(rval, seed);
            out[at + 1] = fiddle(rval);
            rval = LinearCongruentialGenerator.next(rval, seed);
            out[at + 2] = fiddle(rval);
        }

        private static double fiddle(long rval) {
            double uniform = Math.floorMod(rval >> 24, 1024) / 1024.0;
            return (uniform - 0.5) * 0.9;
        }

        /** Index of a quart in the arrays, or -1 outside the cached box. */
        private int index(int quartX, int quartY, int quartZ) {
            int dx = quartX - this.minX;
            int dy = quartY - this.minY;
            int dz = quartZ - this.minZ;
            if (dx < 0 || dy < 0 || dz < 0 || dx >= this.sizeX || dy >= this.sizeY || dz >= this.sizeZ) {
                return -1;
            }
            return (dy * this.sizeZ + dz) * this.sizeX + dx;
        }

        private Holder<Biome> noiseBiome(int quartX, int quartY, int quartZ) {
            int index = this.index(quartX, quartY, quartZ);
            if (index < 0) {
                return this.level.getNoiseBiome(quartX, quartY, quartZ);
            }
            if (this.stamps[index] == this.stamp) {
                return this.values[index];
            }
            Holder<Biome> biome = this.level.getNoiseBiome(quartX, quartY, quartZ);
            this.values[index] = biome;
            this.stamps[index] = this.stamp;
            return biome;
        }
    }
}
