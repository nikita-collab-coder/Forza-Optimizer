package dev.optimized.mod.lod;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Feature {@code lod}: background threads for simplifying chunks, meshing and disk access (never the render thread). */
final class LodWorker {
    private static final AtomicInteger COUNTER = new AtomicInteger();
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 2), r -> {
        Thread thread = new Thread(r, "Optimized-LOD-" + COUNTER.incrementAndGet());
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private LodWorker() {
    }

    static void submit(Runnable task) {
        EXECUTOR.execute(task);
    }
}
