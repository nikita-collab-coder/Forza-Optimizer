package dev.optimized.mod.lang;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The mod's own texts in English, Ukrainian and Russian ({@code /optimized/lang/<code>.json} in the mod jar), chosen by
 * the game's language: Ukrainian for uk_ua, Russian for ru_ru, English otherwise. The mod reads them itself because
 * neither the Optimized loader nor Fabric Loader (without Fabric API) adds a mod's assets to the game's resources.
 */
public final class Lang {
    private static final String FALLBACK = "en_us";
    private static final String GAME_PREFIX = "game.";
    private static final Map<String, Map<String, String>> TABLES = new ConcurrentHashMap<>();

    private Lang() {
    }

    /** The text for {@code key} in the game's current language, formatted with {@code args}. */
    public static String t(String key, Object... args) {
        String text = table(languageFile()).get(key);
        if (text == null) {
            text = table(FALLBACK).get(key);
        }
        if (text == null) {
            throw new IllegalArgumentException("Missing Forza Optimizer text '" + key + "'");
        }
        return args.length == 0 ? text : String.format(text, args);
    }

    public static Component c(String key, Object... args) {
        return Component.literal(t(key, args));
    }

    /**
     * Texts the game translates itself (key names in Controls), for one of the game's language codes: the entries
     * {@code game.<translation key>} of that language's file, or none for languages the mod has no file for.
     */
    public static Map<String, String> gameTexts(String languageCode) {
        if (!languageCode.equals(FALLBACK) && !languageCode.equals("uk_ua") && !languageCode.equals("ru_ru")) {
            return Map.of();
        }
        Map<String, String> texts = new HashMap<>();
        table(languageCode).forEach((key, text) -> {
            if (key.startsWith(GAME_PREFIX)) {
                texts.put(key.substring(GAME_PREFIX.length()), text);
            }
        });
        return texts;
    }

    private static String languageFile() {
        String code = Minecraft.getInstance().options.languageCode;
        return switch (code) {
            case "uk_ua", "ru_ru" -> code;
            default -> FALLBACK;
        };
    }

    private static Map<String, String> table(String file) {
        return TABLES.computeIfAbsent(file, Lang::load);
    }

    private static Map<String, String> load(String file) {
        String path = "/optimized/lang/" + file + ".json";
        try (InputStream in = Lang.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + path + " in the mod jar");
            }
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> map = new HashMap<>();
            json.entrySet().forEach(e -> map.put(e.getKey(), e.getValue().getAsString()));
            return map;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + path, e);
        }
    }
}
