package dev.optimized.loader.mod;

import dev.optimized.loader.api.ClientModInitializer;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

/** Instantiates and runs mod entrypoints through the game class loader. */
public final class EntrypointInvoker {
    private EntrypointInvoker() {
    }

    public static void invokeClient(List<ModCandidate> mods, ClassLoader gameLoader) {
        for (ModCandidate mod : mods) {
            for (String className : mod.metadata().entrypoints("client")) {
                instantiate(mod, className, gameLoader).onInitializeClient();
            }
        }
    }

    private static ClientModInitializer instantiate(ModCandidate mod, String className, ClassLoader loader) {
        String owner = "client entrypoint " + className + " of mod '" + mod.metadata().id() + "'";
        try {
            Class<?> type = Class.forName(className, true, loader);
            if (!ClientModInitializer.class.isAssignableFrom(type)) {
                throw new ModDiscoveryException(owner + " does not implement " + ClientModInitializer.class.getName());
            }
            return type.asSubclass(ClientModInitializer.class).getDeclaredConstructor().newInstance();
        } catch (ClassNotFoundException | NoSuchMethodException | InstantiationException | IllegalAccessException e) {
            throw new ModDiscoveryException("Cannot create " + owner, e);
        } catch (InvocationTargetException e) {
            throw new ModDiscoveryException("Constructor of " + owner + " failed", e.getCause());
        }
    }
}
