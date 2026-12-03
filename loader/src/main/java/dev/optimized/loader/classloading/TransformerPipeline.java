package dev.optimized.loader.classloading;

import java.util.List;
import java.util.Objects;

/** Ordered, immutable chain of {@link ClassTransformer}s. */
public final class TransformerPipeline {
    private final List<ClassTransformer> transformers;

    public TransformerPipeline(List<ClassTransformer> transformers) {
        this.transformers = List.copyOf(transformers);
    }

    byte[] transform(String className, byte[] classBytes) {
        byte[] bytes = classBytes;
        for (ClassTransformer transformer : transformers) {
            bytes = Objects.requireNonNull(transformer.transform(className, bytes),
                    () -> transformer + " returned null for " + className);
        }
        return bytes;
    }

    byte[] generate(String className) {
        for (ClassTransformer transformer : transformers) {
            byte[] generated = transformer.generate(className);
            if (generated != null) {
                return generated;
            }
        }
        return null;
    }
}
