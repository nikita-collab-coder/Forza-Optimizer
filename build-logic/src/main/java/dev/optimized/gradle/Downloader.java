package dev.optimized.gradle;

import org.gradle.api.GradleException;

import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

/** Downloads files with SHA-1 verification into a cache; already valid files are reused. */
final class Downloader {
    private static final int ATTEMPTS = 4;

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .proxy(ProxySelector.getDefault())
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    private final boolean offline;

    Downloader(boolean offline) {
        this.offline = offline;
    }

    /**
     * Ensures {@code target} exists and matches {@code sha1} (when given). Returns the target path.
     */
    Path download(URI uri, Path target, String sha1, long size) {
        if (isValid(target, sha1, size)) {
            return target;
        }
        if (offline) {
            throw new GradleException("Gradle is offline and " + target + " is missing or invalid (from " + uri + ")");
        }
        IOException last = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                fetch(uri, target, sha1);
                return target;
            } catch (IOException e) {
                last = e;
                sleepBackoff(attempt);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GradleException("Interrupted while downloading " + uri, e);
            }
        }
        throw new GradleException("Failed to download " + uri + " after " + ATTEMPTS + " attempts", last);
    }

    private void fetch(URI uri, Path target, String sha1) throws IOException, InterruptedException {
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".part");
        try {
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(5)).GET().build();
            HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(temp));
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " for " + uri);
            }
            if (sha1 != null) {
                String actual = sha1(temp);
                if (!actual.equalsIgnoreCase(sha1)) {
                    throw new IOException("SHA-1 mismatch for " + uri + ": expected " + sha1 + ", got " + actual);
                }
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static boolean isValid(Path file, String sha1, long size) {
        try {
            if (!Files.isRegularFile(file)) {
                return false;
            }
            if (size >= 0 && Files.size(file) != size) {
                return false;
            }
            return sha1 == null || sha1(file).equalsIgnoreCase(sha1);
        } catch (IOException e) {
            throw new GradleException("Cannot verify " + file, e);
        }
    }

    static String sha1(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is mandatory in every JDK", e);
        }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void sleepBackoff(int attempt) {
        try {
            Thread.sleep(500L << attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GradleException("Interrupted during download retry backoff", e);
        }
    }
}
