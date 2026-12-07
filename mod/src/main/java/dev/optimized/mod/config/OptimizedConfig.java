package dev.optimized.mod.config;

import dev.optimized.mod.compat.ModCompat;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;

/**
 * {@code config/optimized.properties}: {@code preset=off|safe|balanced|aggressive} (default aggressive) and optional
 * per-feature overrides {@code feature.<id>=true|false}. Per-mixin overrides {@code mixin.<name>=false} (debugging)
 * are still honoured by the mixin plugin. {@code lod_distance=<chunks>} is how far the simplified distant terrain
 * (feature {@code lod}) reaches, one of {@link #LOD_DISTANCES}. {@code zoom_smooth_camera=true|false} (default true):
 * the smooth camera while zooming. {@code shader=off|<namespace>:<name>} (default off): the screen shader (a post effect,
 * see {@code ShaderPacks}).
 */
public final class OptimizedConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    public static final String FILE_NAME = "optimized.properties";

    private static Path file;
    private static Preset preset = Preset.DEFAULT;
    private static final Map<Feature, Boolean> overrides = new EnumMap<>(Feature.class);
    private static final Properties raw = new Properties();
    /** Features as they were at startup: decides which startup-only mixins are applied. */
    private static final Map<Feature, Boolean> atStartup = new EnumMap<>(Feature.class);
    /** Choices for the LOD distance, in chunks. */
    public static final int[] LOD_DISTANCES = {32, 64, 128, 256};
    public static final int DEFAULT_LOD_DISTANCE = 64;
    private static volatile int lodDistance = DEFAULT_LOD_DISTANCE;
    /** Whether zooming uses the smooth (cinematic) camera, as OptiFine's zoom does. */
    private static volatile boolean zoomSmoothCamera = true;
    /**
     * The selected screen shader: {@code off} or a post effect id. Kept as text because the config is read before the
     * game's classes may be loaded; {@link #shader()} turns it into an id on first use.
     */
    private static volatile String shaderValue = "off";
    private static volatile @Nullable Identifier shader;
    private static volatile boolean shaderResolved;
    private static final java.util.regex.Pattern SHADER_ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private OptimizedConfig() {
    }

    /** Loads the file once at startup (called by the mixin plugin before any mixin is applied). */
    public static synchronized void load(Path configDirectory) {
        file = configDirectory.resolve(FILE_NAME);
        raw.clear();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                raw.load(reader);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + file, e);
            }
        }
        preset = raw.containsKey("preset") ? Preset.byId(raw.getProperty("preset")) : Preset.DEFAULT;
        overrides.clear();
        for (Feature feature : Feature.values()) {
            String value = raw.getProperty("feature." + feature.id());
            if (value != null) {
                overrides.put(feature, parseBoolean("feature." + feature.id(), value));
            }
        }
        lodDistance = raw.containsKey("lod_distance") ? parseLodDistance(raw.getProperty("lod_distance")) : DEFAULT_LOD_DISTANCE;
        zoomSmoothCamera = !raw.containsKey("zoom_smooth_camera") || parseBoolean("zoom_smooth_camera", raw.getProperty("zoom_smooth_camera"));
        shaderValue = raw.containsKey("shader") ? parseShader(raw.getProperty("shader")) : "off";
        shaderResolved = false;
        apply();
        atStartup.clear();
        for (Feature feature : Feature.values()) {
            atStartup.put(feature, feature.enabled());
        }
        LOGGER.info("Optimization preset: {}", preset.id());
    }

    public static synchronized Preset preset() {
        return preset;
    }

    /** Selects a preset and drops per-feature overrides; live features change immediately. */
    public static synchronized void setPreset(Preset newPreset) {
        preset = newPreset;
        overrides.clear();
        apply();
        save();
    }

    /** Overrides one feature (kept unless the preset is changed afterwards). */
    public static synchronized void setFeature(Feature feature, boolean enabled) {
        if (enabled == feature.includedIn(preset)) {
            overrides.remove(feature);
        } else {
            overrides.put(feature, enabled);
        }
        apply();
        save();
    }

    /** Hot path (every frame): a plain volatile read. */
    public static int lodDistance() {
        return lodDistance;
    }

    public static synchronized void setLodDistance(int chunks) {
        lodDistance = parseLodDistance(Integer.toString(chunks));
        save();
    }

    public static boolean zoomSmoothCamera() {
        return zoomSmoothCamera;
    }

    public static synchronized void setZoomSmoothCamera(boolean enabled) {
        zoomSmoothCamera = enabled;
        save();
    }

    /** The selected screen shader, or null for none. Hot path (every frame, render thread): volatile reads. */
    public static @Nullable Identifier shader() {
        if (!shaderResolved) {
            String value = shaderValue;
            shader = value.equals("off") ? null : Identifier.parse(value);
            shaderResolved = true;
        }
        return shader;
    }

    public static synchronized void setShader(@Nullable Identifier id) {
        shaderValue = id == null ? "off" : id.toString();
        shader = id;
        shaderResolved = true;
        save();
    }

    public static synchronized boolean isOverridden(Feature feature) {
        return overrides.containsKey(feature);
    }

    /** True if a restart-only feature is configured differently from what is running. */
    public static synchronized boolean needsRestart(Feature feature) {
        return !feature.live() && atStartup.getOrDefault(feature, false) != feature.enabled();
    }

    public static synchronized boolean enabledAtStartup(Feature feature) {
        return atStartup.getOrDefault(feature, false);
    }

    public static synchronized String rawProperty(String key) {
        return raw.getProperty(key);
    }

    private static void apply() {
        for (Feature feature : Feature.values()) {
            feature.setEnabled(overrides.getOrDefault(feature, feature.includedIn(preset)) && !ModCompat.isBlocked(feature));
        }
    }

    private static void save() {
        if (file == null) {
            return;
        }
        Properties out = new Properties();
        for (String key : raw.stringPropertyNames()) {
            if (key.startsWith("mixin.")) {
                out.setProperty(key, raw.getProperty(key)); // keep debugging overrides
            }
        }
        out.setProperty("preset", preset.id());
        out.setProperty("lod_distance", Integer.toString(lodDistance));
        out.setProperty("zoom_smooth_camera", Boolean.toString(zoomSmoothCamera));
        out.setProperty("shader", shaderValue);
        overrides.forEach((feature, value) -> out.setProperty("feature." + feature.id(), value.toString()));
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                out.store(writer, "Optimized: preset = off | safe | balanced | aggressive; feature.<id>=true|false; lod_distance = 32 | 64 | 128 | 256; zoom_smooth_camera=true|false; shader = off | <namespace>:<name>");
            }
        } catch (IOException e) {
            LOGGER.error("Cannot save {}", file, e);
        }
    }

    private static int parseLodDistance(String value) {
        String v = value.trim();
        for (int choice : LOD_DISTANCES) {
            if (v.equals(Integer.toString(choice))) {
                return choice;
            }
        }
        throw new IllegalArgumentException(FILE_NAME + ": lod_distance must be one of " + java.util.Arrays.toString(LOD_DISTANCES) + ", got '" + value + "'");
    }

    private static String parseShader(String value) {
        String v = value.trim();
        if (!v.equals("off") && !SHADER_ID.matcher(v).matches()) {
            throw new IllegalArgumentException(FILE_NAME + ": shader must be off or <namespace>:<name>, got '" + value + "'");
        }
        return v;
    }

    private static boolean parseBoolean(String key, String value) {
        String v = value.trim();
        if (!v.equals("true") && !v.equals("false")) {
            throw new IllegalArgumentException(FILE_NAME + ": " + key + " must be true or false, got '" + value + "'");
        }
        return Boolean.parseBoolean(v);
    }
}
