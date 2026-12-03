package dev.optimized.loader.launch;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Path;

/** Finds the vanilla client jar on the launch classpath (placed there by the launcher or the dev run). */
final class GameLocator {
    static final String MAIN_CLASS = "net.minecraft.client.main.Main";

    private GameLocator() {
    }

    static Path locateClientJar() {
        String resource = MAIN_CLASS.replace('.', '/') + ".class";
        URL url = ClassLoader.getSystemResource(resource);
        if (url == null) {
            throw new IllegalStateException("Minecraft client (" + MAIN_CLASS + ") is not on the classpath");
        }
        try {
            URLConnection connection = url.openConnection();
            if (!(connection instanceof JarURLConnection jar)) {
                throw new IllegalStateException("Minecraft client must be a jar, found " + url);
            }
            return Path.of(jar.getJarFileURL().toURI());
        } catch (IOException | URISyntaxException e) {
            throw new IllegalStateException("Cannot resolve the Minecraft client jar from " + url, e);
        }
    }
}
