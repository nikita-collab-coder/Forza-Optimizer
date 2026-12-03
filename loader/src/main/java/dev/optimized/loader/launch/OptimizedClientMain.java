package dev.optimized.loader.launch;

import dev.optimized.loader.classloading.GameClassLoader;
import dev.optimized.loader.classloading.TransformerPipeline;
import dev.optimized.loader.mixin.MixinBootstrapper;
import dev.optimized.loader.mod.EntrypointInvoker;
import dev.optimized.loader.mod.ModCandidate;
import dev.optimized.loader.mod.ModDiscoverer;
import dev.optimized.loader.mod.ModMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Main class of the {@code optimized-<version>} launcher profile. Sets up the game class loader, Mixin and the
 * mods, then hands over to the vanilla client main method with the original arguments.
 */
public final class OptimizedClientMain {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized Loader");
    /**
     * Mods live in their own folder next to the shared {@code mods} folder, so that the game directory can be
     * shared with other loaders (Fabric, NeoForge) without either side seeing the other's jars.
     */
    public static final String MODS_DIRECTORY = "optimized-mods";

    private OptimizedClientMain() {
    }

    public static void main(String[] args) throws Throwable {
        long start = System.nanoTime();
        String version = Objects.requireNonNullElse(
                OptimizedClientMain.class.getPackage().getImplementationVersion(), "dev");
        LaunchArguments launchArguments = LaunchArguments.parse(args);
        LOGGER.info("Optimized Loader {} on Java {} ({}), game directory {}", version,
                Runtime.version(), System.getProperty("java.vm.name"), launchArguments.gameDirectory());

        Path clientJar = GameLocator.locateClientJar();
        List<ModCandidate> mods = new ModDiscoverer(launchArguments.gameDirectory().resolve(MODS_DIRECTORY)).discover();
        for (ModCandidate mod : mods) {
            LOGGER.info("Found mod {} {} ({}, {})", mod.metadata().id(), mod.metadata().version(), mod.jar().getFileName(), mod.origin());
        }

        GameClassLoader classLoader = new GameClassLoader(List.of(clientJar),
                mods.stream().map(ModCandidate::jar).toList(), OptimizedClientMain.class.getClassLoader());
        LaunchContext.install(version, launchArguments.gameDirectory(), classLoader,
                mods.stream().map(ModCandidate::metadata).map(ModMetadata::toInfo).toList());
        Thread.currentThread().setContextClassLoader(classLoader);

        classLoader.installPipeline(new TransformerPipeline(List.of(MixinBootstrapper.bootstrap(mods))));
        EntrypointInvoker.invokeClient(mods, classLoader);

        LOGGER.info("Launching Minecraft from {} after {} ms", clientJar.getFileName(), (System.nanoTime() - start) / 1_000_000);
        MethodHandle main = MethodHandles.publicLookup().findStatic(
                Class.forName(GameLocator.MAIN_CLASS, false, classLoader),
                "main", MethodType.methodType(void.class, String[].class));
        main.invokeExact(args);
    }
}
