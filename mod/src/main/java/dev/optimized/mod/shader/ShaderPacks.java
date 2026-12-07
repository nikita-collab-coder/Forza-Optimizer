package dev.optimized.mod.shader;

import com.google.gson.JsonParseException;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.PostChainConfig;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StrictJsonParser;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Screen shaders: the game's post effects ({@code post_effect/*.json} with GLSL passes, compiled by the game for its
 * renderer), drawn over the world every frame while one is selected. Sources are the built-in effects in the mod jar and
 * the packs in {@code <game dir>/shaderpacks}: zip files or folders laid out like a resource pack
 * ({@code assets/<namespace>/post_effect/<name>.json}, {@code assets/<namespace>/shaders/...}). Every post effect in a
 * pack is one choice. Read again on every resource reload ({@link #reload}). Post effects and include files whose id
 * the game's resources or an earlier source already define are left out (with a warning); shader sources are only
 * used for ids the game has no source for.
 */
public final class ShaderPacks {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    public static final String NAMESPACE = "forza_optimizer";
    public static final String FOLDER = "shaderpacks";
    /** Built-in effects: {@code forza_optimizer:<name>}, each a post effect plus the fragment shader {@code post/<name>}. */
    public static final List<String> BUILT_IN = List.of("vivid", "sharpen", "ambient_occlusion", "cinematic");
    private static final String BUILT_IN_ROOT = "/optimized/shaderpack/";

    /** A selectable effect; {@code pack} is null for a built-in one. */
    public record Effect(Identifier id, @Nullable String pack) {
    }

    /** A pack in the folder; {@code error} names what could not be used (the details are in the log), or is null. */
    public record Pack(String name, @Nullable String error) {
    }

    private record ShaderKey(Identifier id, ShaderType type) {
    }

    private record Contents(Map<ShaderKey, String> shaders, Map<Identifier, String> includes, Map<Identifier, PostChainConfig> postChains,
                            List<Effect> effects, List<Pack> packs) {
    }

    private static volatile Contents contents = new Contents(Map.of(), Map.of(), Map.of(), List.of(), List.of());
    /** Effects whose shaders failed to compile since the last reload (the game logs the compiler error). */
    private static final Set<Identifier> FAILED = ConcurrentHashMap.newKeySet();

    private ShaderPacks() {
    }

    /**
     * Reads the built-in effects and every pack in {@code <gameDirectory>/shaderpacks} (created if missing).
     * {@code gamePostEffects} and {@code gameIncludes} are the ids the game's resources define; they are not replaced.
     */
    public static void reload(Path gameDirectory, Set<Identifier> gamePostEffects, Set<Identifier> gameIncludes) {
        Loader loader = new Loader(gamePostEffects, gameIncludes);
        for (String name : BUILT_IN) {
            loader.addBuiltIn("assets/" + NAMESPACE + "/post_effect/" + name + ".json");
            loader.addBuiltIn("assets/" + NAMESPACE + "/shaders/post/" + name + ".fsh");
        }
        Path folder = folder(gameDirectory);
        List<Path> entries;
        try {
            entries = listFolder(folder);
        } catch (IOException e) {
            // the packs are optional: without the folder only the built-in effects are offered, and the settings say why
            LOGGER.warn("Shader packs folder {} cannot be used", folder, e);
            loader.packs.add(new Pack(FOLDER, folder.toString()));
            entries = List.of();
        }
        for (Path entry : entries) {
            String fileName = entry.getFileName().toString();
            if (Files.isDirectory(entry)) {
                loader.addPack(fileName, () -> readFolder(entry));
            } else if (fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
                loader.addPack(fileName.substring(0, fileName.length() - 4), () -> readZip(entry));
            }
        }
        contents = loader.build();
        FAILED.clear();
        LOGGER.info("Shaders: {} effects ({} built-in) from {} packs in {}", contents.effects.size(), BUILT_IN.size(), entries.size(), folder);
    }

    public static Path folder(Path gameDirectory) {
        return gameDirectory.resolve(FOLDER);
    }

    public static List<Effect> effects() {
        return contents.effects;
    }

    public static List<Pack> packs() {
        return contents.packs;
    }

    /** Whether {@code id} is one of the effects added here (built-in or from a pack). */
    public static boolean isEffect(Identifier id) {
        return contents.postChains.containsKey(id);
    }

    /** Records that the effect's shaders did not compile; shown in the settings until the next reload. */
    public static void markFailed(Identifier id) {
        FAILED.add(id);
    }

    public static boolean hasFailed(Identifier id) {
        return FAILED.contains(id);
    }

    /** Source of a shader from a pack, or null if no pack has it. */
    public static @Nullable String shader(Identifier id, ShaderType type) {
        return contents.shaders.get(new ShaderKey(id, type));
    }

    /** Include files added by the packs ({@code <namespace>:<name>.glsl}); none of them is defined by the game. */
    public static Map<Identifier, String> includes() {
        return contents.includes;
    }

    /** Post effects added here; none of them is defined by the game. */
    public static Map<Identifier, PostChainConfig> postChains() {
        return contents.postChains;
    }

    /** The file contents of one pack: path inside the pack ({@code assets/...}) to text. */
    private interface PackReader {
        Map<String, String> read() throws IOException;
    }

    /** The entries of the packs folder, sorted; the folder is created if missing. */
    private static List<Path> listFolder(Path folder) throws IOException {
        Files.createDirectories(folder);
        try (Stream<Path> list = Files.list(folder)) {
            return list.sorted().toList();
        }
    }

    private static Map<String, String> readFolder(Path root) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(root)) {
            paths = walk.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path path : paths) {
            String relative = root.relativize(path).toString().replace('\\', '/');
            if (isPackFile(relative)) {
                files.put(relative, Files.readString(path, StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    private static Map<String, String> readZip(Path file) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory() && isPackFile(entry.getName())) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
        return files;
    }

    private static boolean isPackFile(String path) {
        return path.startsWith("assets/") && (path.endsWith(".json") || path.endsWith(".vsh") || path.endsWith(".fsh") || path.endsWith(".glsl"));
    }

    /** Collects the files of all sources; the game's resources, then the first source to define an id, keep it. */
    private static final class Loader {
        private final Set<Identifier> gamePostEffects;
        private final Set<Identifier> gameIncludes;
        private final Map<ShaderKey, String> shaders = new HashMap<>();
        private final Map<Identifier, String> includes = new HashMap<>();
        private final Map<Identifier, PostChainConfig> postChains = new HashMap<>();
        private final List<Effect> effects = new ArrayList<>();
        private final List<Pack> packs = new ArrayList<>();

        Loader(Set<Identifier> gamePostEffects, Set<Identifier> gameIncludes) {
            this.gamePostEffects = gamePostEffects;
            this.gameIncludes = gameIncludes;
        }

        void addBuiltIn(String path) {
            try (InputStream in = ShaderPacks.class.getResourceAsStream(BUILT_IN_ROOT + path)) {
                if (in == null) {
                    throw new IllegalStateException("Built-in shader file missing from the mod jar: " + path);
                }
                String error = add(null, path, new String(in.readAllBytes(), StandardCharsets.UTF_8));
                if (error != null) {
                    throw new IllegalStateException("Built-in shader file " + path + ": " + error);
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read built-in shader file " + path, e);
            }
        }

        /** Adds one pack; a pack that cannot be read is listed with the reason and contributes nothing. */
        void addPack(String name, PackReader reader) {
            Map<String, String> files;
            try {
                files = reader.read();
            } catch (IOException e) {
                LOGGER.warn("Shader pack {} cannot be read", name, e);
                packs.add(new Pack(name, name));
                return;
            }
            String firstError = null;
            for (Map.Entry<String, String> file : files.entrySet()) {
                String error = add(name, file.getKey(), file.getValue());
                if (error != null) {
                    LOGGER.warn("Shader pack {}: {}: {}", name, file.getKey(), error);
                    if (firstError == null) {
                        firstError = file.getKey();
                    }
                }
            }
            packs.add(new Pack(name, firstError));
        }

        /** Adds one file ({@code assets/<namespace>/...}); returns why it was not used, or null. */
        private @Nullable String add(@Nullable String pack, String path, String text) {
            String[] parts = path.split("/", 4);
            if (parts.length < 4) {
                return null; // not inside assets/<namespace>/<kind>/
            }
            String namespace = parts[1];
            String kind = parts[2];
            String rest = parts[3];
            if (kind.equals("post_effect") && rest.endsWith(".json")) {
                Identifier id = Identifier.tryBuild(namespace, rest.substring(0, rest.length() - ".json".length()));
                if (id == null) {
                    return "not a valid resource name";
                }
                if (gamePostEffects.contains(id) || postChains.containsKey(id)) {
                    return "post effect " + id + " is already defined by " + (gamePostEffects.contains(id) ? "the game's resources" : "another source");
                }
                PostChainConfig config;
                try {
                    config = PostChainConfig.CODEC.parse(JsonOps.INSTANCE, StrictJsonParser.parse(text)).getOrThrow(JsonParseException::new);
                } catch (JsonParseException e) {
                    return e.getMessage();
                }
                postChains.put(id, config);
                effects.add(new Effect(id, pack));
                return null;
            }
            if (!kind.equals("shaders")) {
                return null;
            }
            if (rest.startsWith("include/") && rest.endsWith(".glsl")) {
                Identifier id = Identifier.tryBuild(namespace, rest.substring("include/".length()));
                if (id == null) {
                    return "not a valid resource name";
                }
                if (gameIncludes.contains(id)) {
                    return "include " + id + " is already defined by the game's resources";
                }
                return includes.putIfAbsent(id, text) == null ? null : "include " + id + " is already defined by another source";
            }
            ShaderType type = rest.endsWith(".vsh") ? ShaderType.VERTEX : rest.endsWith(".fsh") ? ShaderType.FRAGMENT : null;
            if (type == null) {
                return null;
            }
            Identifier id = Identifier.tryBuild(namespace, rest.substring(0, rest.length() - 4));
            if (id == null) {
                return "not a valid resource name";
            }
            return shaders.putIfAbsent(new ShaderKey(id, type), text) == null ? null : "shader " + id + " is already defined by another source";
        }

        Contents build() {
            return new Contents(Map.copyOf(shaders), Map.copyOf(includes), Map.copyOf(postChains), List.copyOf(effects), List.copyOf(packs));
        }
    }
}
