package dev.optimized.loader.classloading;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.CodeSource;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A jar whose classes and resources {@link GameClassLoader} serves itself.
 * Read through {@link ZipFile}, deliberately without signature verification: the vanilla client jar is signed,
 * and Mixin-transformed classes would otherwise fail the digest check. Classes are therefore defined with an
 * unsigned {@link CodeSource}, consistently for every class of the jar.
 */
final class JarSource implements Closeable {
    enum Kind { GAME, MOD }

    private static final String PATH_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~/!$&'()*+,;=:@";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private final Path path;
    private final Kind kind;
    private final ZipFile zip;
    private final CodeSource codeSource;
    private final String urlPrefix;

    JarSource(Path path, Kind kind) throws IOException {
        this.path = path;
        this.kind = kind;
        this.zip = new ZipFile(path.toFile());
        this.codeSource = new CodeSource(path.toUri().toURL(), (CodeSigner[]) null);
        this.urlPrefix = "jar:" + path.toUri() + "!/";
    }

    Kind kind() {
        return kind;
    }

    CodeSource codeSource() {
        return codeSource;
    }

    boolean contains(String name) {
        return zip.getEntry(name) != null;
    }

    /** Returns the entry bytes, or {@code null} if this jar has no such file entry. */
    byte[] read(String name) throws IOException {
        try (InputStream in = open(name)) {
            return in == null ? null : in.readAllBytes();
        }
    }

    /** Returns a stream over the entry, or {@code null} if this jar has no such file entry. */
    InputStream open(String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory()) {
            return null;
        }
        return zip.getInputStream(entry);
    }

    URL url(String name) {
        try {
            return URI.create(urlPrefix + encodePath(name)).toURL();
        } catch (MalformedURLException e) {
            throw new UncheckedIOException(new IOException("Cannot build URL for " + name + " in " + path, e));
        }
    }

    /** Percent-encodes everything outside the RFC 3986 path character set. */
    private static String encodePath(String name) {
        StringBuilder out = new StringBuilder(name.length());
        for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if (c < 0x80 && PATH_CHARS.indexOf(c) >= 0) {
                out.append((char) c);
            } else {
                out.append('%').append(HEX[c >> 4]).append(HEX[c & 0xF]);
            }
        }
        return out.toString();
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }

    @Override
    public String toString() {
        return kind + ":" + path;
    }
}
