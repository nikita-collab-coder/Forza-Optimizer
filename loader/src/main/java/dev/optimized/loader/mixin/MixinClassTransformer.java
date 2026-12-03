package dev.optimized.loader.mixin;

import dev.optimized.loader.classloading.ClassTransformer;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

/** Adapts Mixin's transformer to the loader's {@link ClassTransformer} pipeline. */
final class MixinClassTransformer implements ClassTransformer {
    private final IMixinTransformer transformer;

    MixinClassTransformer(IMixinTransformer transformer) {
        this.transformer = transformer;
    }

    @Override
    public byte[] transform(String className, byte[] classBytes) {
        return transformer.transformClassBytes(className, className, classBytes);
    }

    @Override
    public byte[] generate(String className) {
        return transformer.generateClass(MixinEnvironment.getCurrentEnvironment(), className);
    }

    @Override
    public String toString() {
        return "Mixin";
    }
}
