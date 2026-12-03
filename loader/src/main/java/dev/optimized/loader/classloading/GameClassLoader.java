package dev.optimized.loader.classloading;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.SecureClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads the game and mod classes itself (child-first) so that every one of them passes through the
 * {@link TransformerPipeline}; everything else — JDK, libraries, Mixin, ASM and the loader itself — is
 * delegated to the parent (application) class loader, so that exactly one copy of those exists.
 */
public final class GameClassLoader extends SecureClassLoader {
    static {
        ClassLoader.registerAsParallelCapable();
    }

    /** Packages that must always come from the parent: one shared copy of the platform, Mixin and the loader. */
    private static final String[] PARENT_ONLY_PREFIXES = {
            "java.", "javax.", "jdk.", "sun.", "com.sun.",
            "org.spongepowered.", "com.llamalad7.mixinextras.", "org.objectweb.asm.",
            "dev.optimized.loader.",
    };

    private final List<JarSource> sources;
    private final Set<String> invalidClasses = ConcurrentHashMap.newKeySet();
    private volatile TransformerPipeline pipeline;

    public GameClassLoader(List<Path> gameJars, List<Path> modJars, ClassLoader parent) throws IOException {
        super("optimized-game", parent);
        List<JarSource> list = new ArrayList<>(gameJars.size() + modJars.size());
        for (Path jar : gameJars) {
            list.add(new JarSource(jar, JarSource.Kind.GAME));
        }
        for (Path jar : modJars) {
            list.add(new JarSource(jar, JarSource.Kind.MOD));
        }
        this.sources = List.copyOf(list);
    }

    /**
     * Installs the transformation pipeline. Must happen before the first game class is loaded; game classes
     * requested earlier would bypass Mixin, so such a request fails loudly instead.
     */
    public void installPipeline(TransformerPipeline pipeline) {
        synchronized (this) {
            if (this.pipeline != null) {
                throw new IllegalStateException("Transformation pipeline is already installed");
            }
            this.pipeline = pipeline;
        }
    }

    /** Marks a class that must never be defined (Mixin uses this for mixin classes themselves). */
    public void registerInvalidClass(String className) {
        invalidClasses.add(className);
    }

    public boolean isClassLoaded(String className) {
        return findLoadedClass(className) != null;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                if (invalidClasses.contains(name)) {
                    throw new ClassNotFoundException(name + " is registered as invalid and cannot be loaded");
                }
                loaded = isParentOnly(name) ? null : defineOwnClass(name);
                if (loaded == null) {
                    loaded = getParent().loadClass(name);
                }
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        Class<?> found = isParentOnly(name) ? null : defineOwnClass(name);
        if (found == null) {
            throw new ClassNotFoundException(name);
        }
        return found;
    }

    private Class<?> defineOwnClass(String name) throws ClassNotFoundException {
        String path = name.replace('.', '/') + ".class";
        try {
            for (JarSource source : sources) {
                byte[] raw = source.read(path);
                if (raw != null) {
                    return define(name, raw, source);
                }
            }
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
        TransformerPipeline current = pipeline;
        if (current != null) {
            byte[] generated = current.generate(name);
            if (generated != null) {
                return defineClass(name, generated, 0, generated.length, (CodeSource) null);
            }
        }
        return null;
    }

    private Class<?> define(String name, byte[] raw, JarSource source) {
        TransformerPipeline current = pipeline;
        byte[] bytes;
        if (current != null) {
            bytes = current.transform(name, raw);
        } else if (source.kind() == JarSource.Kind.MOD) {
            // Mod classes may load during Mixin bootstrap (config plugins); they are not mixin targets.
            bytes = raw;
        } else {
            throw new IllegalStateException("Game class " + name
                    + " was requested before the transformation pipeline was installed and would bypass Mixin");
        }
        return defineClass(name, bytes, 0, bytes.length, source.codeSource());
    }

    private static boolean isParentOnly(String name) {
        for (String prefix : PARENT_ONLY_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Untransformed bytes of a class: from the game/mod jars, otherwise from the parent (JDK and libraries,
     * which Mixin inspects for class hierarchy). Returns {@code null} if the class does not exist.
     */
    public byte[] getRawClassBytes(String className) throws IOException {
        String path = className.replace('.', '/') + ".class";
        for (JarSource source : sources) {
            byte[] raw = source.read(path);
            if (raw != null) {
                return raw;
            }
        }
        try (InputStream in = getParent().getResourceAsStream(path)) {
            return in == null ? null : in.readAllBytes();
        }
    }

    // Resources follow the same child-first order as classes.

    @Override
    public URL getResource(String name) {
        URL own = findResource(name);
        return own != null ? own : getParent().getResource(name);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        Map<String, URL> urls = new LinkedHashMap<>();
        for (URL url : Collections.list(findResources(name))) {
            urls.putIfAbsent(url.toExternalForm(), url);
        }
        for (URL url : Collections.list(getParent().getResources(name))) {
            urls.putIfAbsent(url.toExternalForm(), url);
        }
        return Collections.enumeration(urls.values());
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        try {
            for (JarSource source : sources) {
                InputStream in = source.open(name);
                if (in != null) {
                    return in;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read resource " + name, e);
        }
        return getParent().getResourceAsStream(name);
    }

    @Override
    protected URL findResource(String name) {
        for (JarSource source : sources) {
            if (source.contains(name)) {
                return source.url(name);
            }
        }
        return null;
    }

    @Override
    protected Enumeration<URL> findResources(String name) {
        List<URL> urls = new ArrayList<>();
        for (JarSource source : sources) {
            if (source.contains(name)) {
                urls.add(source.url(name));
            }
        }
        return Collections.enumeration(urls);
    }
}
