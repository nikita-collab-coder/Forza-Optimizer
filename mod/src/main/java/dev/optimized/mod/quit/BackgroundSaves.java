package dev.optimized.mod.quit;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.optimized.mod.mixin.client.MinecraftFrameInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Feature {@code fast_quit} (idea of FastQuit): leaving a singleplayer world returns to the menu at once while the
 * integrated server finishes saving on its own thread. Everything that could touch a world folder that is still being
 * written — opening or editing a world ({@link #awaitAll()}) and quitting the game — first waits for those saves, so
 * nothing is lost and no world lock is held twice. The save itself is vanilla's.
 */
public final class BackgroundSaves {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");
    private static final List<IntegratedServer> SAVING = new ArrayList<>();

    private BackgroundSaves() {
    }

    /** Called on the render thread when the client stops waiting for {@code server} to shut down. */
    public static synchronized void add(IntegratedServer server) {
        SAVING.add(server);
        LOGGER.info("World is saving in the background");
    }

    private static synchronized List<IntegratedServer> pending() {
        SAVING.removeIf(IntegratedServer::isShutdown);
        return List.copyOf(SAVING);
    }

    public static boolean isSaving() {
        return !pending().isEmpty();
    }

    /**
     * Waits until every background save has finished. On the render thread the window keeps drawing (as vanilla does
     * while it waits for the server); elsewhere the thread just waits.
     */
    public static void awaitAll() {
        Minecraft minecraft = Minecraft.getInstance();
        await(minecraft != null && minecraft.isSameThread());
    }

    /** Waits without drawing: the game is shutting down and its renderer is about to be closed. */
    public static void awaitAllWithoutRendering() {
        await(false);
    }

    private static void await(boolean renderThread) {
        List<IntegratedServer> servers = pending();
        if (servers.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        Minecraft minecraft = Minecraft.getInstance();
        for (IntegratedServer server : servers) {
            while (!server.isShutdown()) {
                if (renderThread) {
                    MinecraftFrameInvoker frames = (MinecraftFrameInvoker) minecraft;
                    RenderSystem.pumpEvents(frames.optimized$sdlEventHandler());
                    frames.optimized$renderFrame(false);
                } else {
                    Thread.onSpinWait();
                }
            }
        }
        pending();
        LOGGER.info("Waited {} ms for a background world save", (System.nanoTime() - start) / 1_000_000L);
    }
}
