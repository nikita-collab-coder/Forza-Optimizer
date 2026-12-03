package dev.optimized.mod.config;

import dev.optimized.mod.compat.ModCompat;
import dev.optimized.mod.platform.Platform;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Applies mixins according to {@link OptimizedConfig}: restart-only features are applied only if enabled at startup;
 * live features are always applied and check their flag at runtime. {@code mixin.<name>=false} in the config file
 * removes a single mixin (debugging/bisecting). Mixins without a feature (the splash) are always applied. Features
 * that another installed mod also provides ({@link ModCompat}) are not applied at all.
 */
public final class OptimizedMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    private String mixinPackage;

    @Override
    public void onLoad(String mixinPackage) {
        this.mixinPackage = mixinPackage + ".";
        ModCompat.detect(); // before the config: features another mod provides count as off
        OptimizedConfig.load(Platform.get().configDirectory());
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String name = mixinClassName.startsWith(mixinPackage) ? mixinClassName.substring(mixinPackage.length()) : mixinClassName;
        String override = OptimizedConfig.rawProperty("mixin." + name);
        if (override != null && override.trim().equals("false")) {
            LOGGER.info("Mixin {} disabled by {}", name, OptimizedConfig.FILE_NAME);
            return false;
        }
        Feature feature = Feature.ofMixin(name);
        if (feature != null && ModCompat.isBlocked(feature)) {
            return false; // another mod does the same thing (and changes the same code): ours stays out
        }
        if (feature == null || feature.live()) {
            return true;
        }
        return OptimizedConfig.enabledAtStartup(feature);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
