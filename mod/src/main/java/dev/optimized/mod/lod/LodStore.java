package dev.optimized.mod.lod;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Feature {@code lod}: the simplified chunks of the current world and dimension, on disk
 * ({@code <game dir>/optimized-lod/<world>/<dimension>/r.<x>.<z>.lod}, 32×32 chunks per file) and in memory for the
 * files near the camera, so distant terrain once seen stays visible, as in Voxy. Files are loaded when the renderer
 * needs them and dropped (after saving) when the camera is far away. They hold runtime block state ids and are
 * ignored if the block state registry has a different size (another game version or mod set).
 */
public final class LodStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final int MAGIC = 0x4F4C4F32; // "OLO2": 2×2 columns with biome tints
    public static final int MESH_REGION_CHUNKS = 8;

    private static @Nullable LodStore current;

    private final Path directory;
    private final Level level;
    private final Map<Long, LodChunk> chunks = new ConcurrentHashMap<>();
    /** Mesh region key -> version, bumped when one of its chunks changes. */
    private final Map<Long, AtomicLong> regionVersions = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> dirtyFiles = new ConcurrentHashMap<>();
    /** Bumped whenever any chunk changes: lets the renderer skip re-checking region versions while nothing changed. */
    private final AtomicLong changes = new AtomicLong();
    /** Files on disk (listed when the store opens, plus every file written since). */
    private final Set<Long> filesOnDisk = ConcurrentHashMap.newKeySet();
    /** Files whose chunks are in memory (or being read). */
    private final Set<Long> loadedFiles = ConcurrentHashMap.newKeySet();

    private LodStore(Level level, Path directory) {
        this.level = level;
        this.directory = directory;
    }

    public static @Nullable LodStore current() {
        return current;
    }

    /** Client thread: switches to the store of the given level (saving the previous one), or to none. */
    public static synchronized void switchTo(@Nullable Level level) {
        LodStore previous = current;
        if (previous != null && previous.level == level) {
            return;
        }
        if (previous != null) {
            LodWorker.submit(previous::saveDirty);
        }
        current = null;
        if (level != null) {
            Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("optimized-lod").resolve(worldKey())
                    .resolve(level.dimension().identifier().toString().replace(':', '_'));
            LodStore store = new LodStore(level, dir);
            current = store;
            LodWorker.submit(store::listFiles);
            if (level instanceof ClientLevel clientLevel) {
                LodIngest.ingestLoaded(clientLevel); // the feature was switched on in game: the chunks already there
            }
        }
    }

    private static String worldKey() {
        Minecraft minecraft = Minecraft.getInstance();
        MinecraftServer server = minecraft.getSingleplayerServer();
        String key;
        if (server != null) {
            key = "local_" + server.getWorldPath(LevelResource.ROOT).normalize().getFileName();
        } else {
            ServerData data = minecraft.getCurrentServer();
            key = "server_" + (data != null ? data.ip : "unknown");
        }
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    public Level level() {
        return this.level;
    }

    public @Nullable LodChunk chunk(int chunkX, int chunkZ) {
        return this.chunks.get(key(chunkX, chunkZ));
    }

    void put(int chunkX, int chunkZ, LodChunk chunk) {
        long file = ChunkPos.pack(chunkX >> 5, chunkZ >> 5);
        if (this.filesOnDisk.contains(file) && this.loadedFiles.add(file)) {
            this.readFile(file); // keep the chunks saved earlier in this file
        }
        this.loadedFiles.add(file);
        LodChunk known = this.chunks.get(key(chunkX, chunkZ));
        if (known != null && known.sameAs(chunk)) {
            // Chunks come back unchanged all the time (sent again when the player returns, simplified again when
            // unloaded): bumping the region versions would rebuild and re-upload every mesh covering them, up to
            // the coarsest nodes, for nothing.
            return;
        }
        this.putInMemory(chunkX, chunkZ, chunk);
        this.dirtyFiles.put(file, Boolean.TRUE);
    }

    private void putInMemory(int chunkX, int chunkZ, LodChunk chunk) {
        this.chunks.put(key(chunkX, chunkZ), chunk);
        this.changes.incrementAndGet();
        // a chunk also shapes the borders of the neighbouring mesh regions
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int rx = Math.floorDiv(chunkX + dx, MESH_REGION_CHUNKS);
                int rz = Math.floorDiv(chunkZ + dz, MESH_REGION_CHUNKS);
                this.regionVersions.computeIfAbsent(key(rx, rz), k -> new AtomicLong()).incrementAndGet();
            }
        }
    }

    /** Counter of all changes to the store. */
    public long changes() {
        return this.changes.get();
    }

    /** Version of a mesh region's data; 0 if it has none yet. */
    public long regionVersion(int regionX, int regionZ) {
        AtomicLong version = this.regionVersions.get(key(regionX, regionZ));
        return version == null ? 0L : version.get();
    }

    /**
     * Key of a chunk or region in {@link #chunks} and {@link #regionVersions}. {@code ChunkPos.pack} hashes to
     * {@code x ^ z}, which repeats constantly inside a square area (32 values for 32×32 chunks), so the hash map bins
     * turned into trees; the bijective mix spreads the keys. These keys are never decoded.
     */
    private static long key(int x, int z) {
        return HashCommon.mix(ChunkPos.pack(x, z));
    }

    public void saveDirty() {
        for (Long file : this.dirtyFiles.keySet()) {
            this.dirtyFiles.remove(file);
            this.writeFile(ChunkPos.getX(file), ChunkPos.getZ(file));
        }
    }

    private void writeFile(int fileX, int fileZ) {
        Path path = this.directory.resolve("r." + fileX + "." + fileZ + ".lod");
        try {
            Files.createDirectories(this.directory);
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                out.writeInt(MAGIC);
                out.writeInt(Block.BLOCK_STATE_REGISTRY.size());
                // Each chunk is laid out in one buffer (big-endian, as DataOutputStream writes) and written at once:
                // value by value, every int went through the buffered stream's lock.
                ByteBuffer record = ByteBuffer.allocate(4096);
                for (int x = 0; x < 32; x++) {
                    for (int z = 0; z < 32; z++) {
                        int chunkX = fileX * 32 + x;
                        int chunkZ = fileZ * 32 + z;
                        LodChunk chunk = this.chunk(chunkX, chunkZ);
                        if (chunk == null) {
                            continue;
                        }
                        int size = 1 + 4 + 4;
                        for (int[] cell : chunk.runs) {
                            size += 2 + 4 * cell.length;
                        }
                        if (record.capacity() < size) {
                            record = ByteBuffer.allocate(Math.max(size, record.capacity() * 2));
                        }
                        record.clear();
                        record.put((byte) 1); // writeBoolean(true)
                        record.putInt(chunkX);
                        record.putInt(chunkZ);
                        for (int[] cell : chunk.runs) {
                            record.putShort((short) (cell.length / LodChunk.STRIDE));
                            for (int value : cell) {
                                record.putInt(value);
                            }
                        }
                        out.write(record.array(), 0, record.position());
                    }
                }
                out.writeBoolean(false);
            }
            Files.move(temp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            this.filesOnDisk.add(ChunkPos.pack(fileX, fileZ));
        } catch (IOException e) {
            LOGGER.warn("Could not save LOD data {}", path, e);
        }
    }

    private void listFiles() {
        if (!Files.isDirectory(this.directory)) {
            return;
        }
        try (Stream<Path> files = Files.list(this.directory)) {
            files.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("r.") && n.endsWith(".lod")).forEach(name -> {
                String[] parts = name.split("\\.");
                if (parts.length == 4) {
                    this.filesOnDisk.add(ChunkPos.pack(Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + this.directory, e);
        }
        LOGGER.info("{} LOD files in {}", this.filesOnDisk.size(), this.directory);
    }

    /**
     * Render thread: makes sure the files covering the given chunk range are (being) loaded, and drops loaded files
     * outside it. Reading, saving and dropping run on the LOD threads.
     */
    public void keepFilesAround(int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        int minFileX = minChunkX >> 5;
        int minFileZ = minChunkZ >> 5;
        int maxFileX = maxChunkX >> 5;
        int maxFileZ = maxChunkZ >> 5;
        for (int fx = minFileX; fx <= maxFileX; fx++) {
            for (int fz = minFileZ; fz <= maxFileZ; fz++) {
                long file = ChunkPos.pack(fx, fz);
                if (this.filesOnDisk.contains(file) && this.loadedFiles.add(file)) {
                    LodWorker.submit(() -> this.readFile(file));
                }
            }
        }
        for (Long file : this.loadedFiles) {
            int fx = ChunkPos.getX(file);
            int fz = ChunkPos.getZ(file);
            if (fx < minFileX - 1 || fx > maxFileX + 1 || fz < minFileZ - 1 || fz > maxFileZ + 1) {
                this.loadedFiles.remove(file);
                LodWorker.submit(() -> this.dropFile(file));
            }
        }
    }

    private void dropFile(long file) {
        if (this.loadedFiles.contains(file)) {
            return; // needed again meanwhile
        }
        if (this.dirtyFiles.remove(file) != null) {
            this.writeFile(ChunkPos.getX(file), ChunkPos.getZ(file));
        }
        int fx = ChunkPos.getX(file);
        int fz = ChunkPos.getZ(file);
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                this.chunks.remove(key(fx * 32 + x, fz * 32 + z));
            }
        }
    }

    private void readFile(long file) {
        Path path = this.directory.resolve("r." + ChunkPos.getX(file) + "." + ChunkPos.getZ(file) + ".lod");
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(path))))) {
            if (in.readInt() != MAGIC || in.readInt() != Block.BLOCK_STATE_REGISTRY.size()) {
                LOGGER.info("Ignoring LOD data from another version: {}", path);
                this.filesOnDisk.remove(file);
                return;
            }
            while (in.readBoolean()) {
                int chunkX = in.readInt();
                int chunkZ = in.readInt();
                int[][] runs = new int[LodChunk.CELLS * LodChunk.CELLS][];
                for (int c = 0; c < runs.length; c++) {
                    int[] cell = new int[in.readShort() * LodChunk.STRIDE];
                    for (int i = 0; i < cell.length; i++) {
                        cell[i] = in.readInt();
                    }
                    runs[c] = cell;
                }
                if (!this.chunks.containsKey(key(chunkX, chunkZ))) {
                    this.putInMemory(chunkX, chunkZ, new LodChunk(runs));
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read LOD data {}", path, e);
        }
    }
}
