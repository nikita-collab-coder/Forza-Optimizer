package dev.optimized.gradle;

import java.util.Locale;

/** Operating system identifiers in the vocabulary used by Mojang version metadata rules. */
final class OsInfo {
    private OsInfo() {
    }

    /** {@code windows}, {@code osx} or {@code linux}. */
    static String name() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "windows";
        }
        if (os.contains("mac")) {
            return "osx";
        }
        return "linux";
    }

    /** Mojang rules only distinguish 32-bit x86 explicitly. */
    static String arch() {
        String arch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        return switch (arch) {
            case "x86", "i386", "i486", "i586", "i686" -> "x86";
            case "aarch64", "arm64" -> "arm64";
            default -> arch;
        };
    }
}
