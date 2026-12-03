package dev.optimized.mod.config;

import dev.optimized.mod.lang.Lang;

/** Optimization strength, from vanilla behaviour to maximum FPS. */
public enum Preset {
    /** Vanilla behaviour: every optimization off (for comparison). */
    OFF("off"),
    /** Only optimizations that keep the picture identical to vanilla. */
    SAFE("safe"),
    /** Plus changes that are practically invisible. */
    BALANCED("balanced"),
    /** Plus noticeable picture changes in exchange for FPS. */
    AGGRESSIVE("aggressive");

    public static final Preset DEFAULT = AGGRESSIVE;

    private final String id;

    Preset(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** Name in the game's language ({@link Lang}). */
    public String title() {
        return Lang.t("preset." + id);
    }

    public String tooltip() {
        return Lang.t("preset." + id + ".tooltip");
    }

    public static Preset byId(String id) {
        for (Preset preset : values()) {
            if (preset.id.equalsIgnoreCase(id.trim())) {
                return preset;
            }
        }
        throw new IllegalArgumentException("Unknown preset '" + id + "' (expected off, safe, balanced or aggressive)");
    }
}
