package dev.optimized.loader.launch;

import java.nio.file.Path;

/** The few vanilla command-line options the loader needs; all arguments are passed on to the game unchanged. */
record LaunchArguments(Path gameDirectory) {
    static LaunchArguments parse(String[] args) {
        Path gameDir = Path.of(".");
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals("--gameDir")) {
                gameDir = Path.of(args[i + 1]);
            }
        }
        return new LaunchArguments(gameDir.toAbsolutePath().normalize());
    }
}
