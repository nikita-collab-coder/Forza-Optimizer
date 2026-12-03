package dev.optimized.loader.classloading;

/** A bytecode transformation applied to every class defined by {@link GameClassLoader}. */
public interface ClassTransformer {
    /** Returns the transformed bytes (possibly the same array). Must not return {@code null}. */
    byte[] transform(String className, byte[] classBytes);

    /** Returns the bytes of a class that exists only at runtime, or {@code null} if this transformer has none. */
    default byte[] generate(String className) {
        return null;
    }
}
