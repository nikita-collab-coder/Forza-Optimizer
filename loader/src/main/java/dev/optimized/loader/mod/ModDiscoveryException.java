package dev.optimized.loader.mod;

/** A mod jar is malformed or conflicts with another one. The launch must not continue. */
public final class ModDiscoveryException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ModDiscoveryException(String message) {
        super(message);
    }

    public ModDiscoveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
