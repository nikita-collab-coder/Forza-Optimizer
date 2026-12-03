package dev.optimized.gradle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.regex.Pattern;

/**
 * Evaluates the {@code rules} arrays of Mojang version metadata (libraries and arguments).
 * Semantics follow the launcher: the last matching rule wins, no rules means allowed.
 * Rules gated on launcher {@code features} never match, since the dev run enables none of them.
 */
final class Rules {
    private Rules() {
    }

    static boolean allows(JsonObject owner) {
        if (!owner.has("rules")) {
            return true;
        }
        return allows(owner.getAsJsonArray("rules"));
    }

    static boolean allows(JsonArray rules) {
        boolean allowed = false;
        for (JsonElement element : rules) {
            JsonObject rule = element.getAsJsonObject();
            if (matches(rule)) {
                allowed = "allow".equals(rule.get("action").getAsString());
            }
        }
        return allowed;
    }

    private static boolean matches(JsonObject rule) {
        if (rule.has("features")) {
            return false;
        }
        if (rule.has("os")) {
            JsonObject os = rule.getAsJsonObject("os");
            if (os.has("name") && !OsInfo.name().equals(os.get("name").getAsString())) {
                return false;
            }
            if (os.has("arch") && !OsInfo.arch().equals(os.get("arch").getAsString())) {
                return false;
            }
            if (os.has("version")) {
                Pattern pattern = Pattern.compile(os.get("version").getAsString());
                if (!pattern.matcher(System.getProperty("os.version")).find()) {
                    return false;
                }
            }
        }
        return true;
    }
}
