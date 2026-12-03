package dev.optimized.loader.mixin;

import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import dev.optimized.loader.classloading.ClassTransformer;
import dev.optimized.loader.mod.ModCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.service.IMixinService;
import org.spongepowered.asm.service.MixinService;

import java.util.List;

/** Brings Mixin up for the loader and returns the transformer to install into the class loader. */
public final class MixinBootstrapper {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized Loader");

    private MixinBootstrapper() {
    }

    public static ClassTransformer bootstrap(List<ModCandidate> mods) {
        // Select our service and bootstrap explicitly instead of relying on ServiceLoader order alone.
        System.setProperty("mixin.bootstrapService", OptimizedMixinServiceBootstrap.class.getName());
        System.setProperty("mixin.service", OptimizedMixinService.class.getName());

        MixinBootstrap.init();

        IMixinService service = MixinService.getService();
        if (!(service instanceof OptimizedMixinService optimizedService)) {
            throw new IllegalStateException("Mixin selected service " + service.getName() + " instead of the Optimized service");
        }
        // The property service has no selection property; it is found via ServiceLoader, loader jar first.
        if (!(MixinService.getGlobalPropertyService() instanceof OptimizedGlobalPropertyService)) {
            throw new IllegalStateException("Mixin selected global property service "
                    + MixinService.getGlobalPropertyService().getClass().getName()
                    + "; the loader jar must precede sponge-mixin on the classpath");
        }

        int configs = 0;
        for (ModCandidate mod : mods) {
            for (String config : mod.metadata().mixins()) {
                Mixins.addConfiguration(config);
                configs++;
            }
        }
        OptimizedPlatformAgent.enterDefaultPhase();
        ClassTransformer transformer = new MixinClassTransformer(optimizedService.createTransformer());
        // MixinExtras registers itself as an extension of the active transformer, so it must exist first.
        MixinExtrasBootstrap.init();
        LOGGER.info("Mixin {} ready with {} configuration(s)", MixinBootstrap.VERSION, configs);
        return transformer;
    }
}
