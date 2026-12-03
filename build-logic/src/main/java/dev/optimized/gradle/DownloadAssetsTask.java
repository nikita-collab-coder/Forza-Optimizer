package dev.optimized.gradle;

import com.google.gson.JsonObject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Downloads the asset index and every missing asset object into the shared cache. */
@UntrackedTask(because = "Fills a shared cache outside the project; presence is checked on every run")
public abstract class DownloadAssetsTask extends DefaultTask {
    private static final String RESOURCES_URL = "https://resources.download.minecraft.net/";
    private static final int PARALLELISM = 16;

    @Input
    public abstract Property<String> getIndexId();

    @Input
    public abstract Property<String> getIndexUrl();

    @Input
    public abstract Property<String> getIndexSha1();

    @Input
    public abstract Property<Long> getIndexSize();

    @Input
    public abstract Property<Boolean> getOffline();

    @Internal
    public abstract DirectoryProperty getAssetsDirectory();

    @TaskAction
    public void download() throws InterruptedException {
        Path assets = getAssetsDirectory().get().getAsFile().toPath();
        Downloader downloader = new Downloader(getOffline().get());
        Path index = downloader.download(URI.create(getIndexUrl().get()),
                assets.resolve("indexes").resolve(getIndexId().get() + ".json"),
                getIndexSha1().get(), getIndexSize().get());

        JsonObject objects = MinecraftRepositoryService.readJson(index).getAsJsonObject("objects");
        List<Asset> missing = new ArrayList<>();
        for (Map.Entry<String, com.google.gson.JsonElement> entry : objects.entrySet()) {
            JsonObject object = entry.getValue().getAsJsonObject();
            String hash = object.get("hash").getAsString();
            long size = object.get("size").getAsLong();
            Path file = assets.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            if (!hasSize(file, size)) {
                missing.add(new Asset(hash, size, file));
            }
        }
        if (missing.isEmpty()) {
            getLogger().lifecycle("All {} assets of index {} are present", objects.size(), getIndexId().get());
            return;
        }

        getLogger().lifecycle("Downloading {} of {} assets", missing.size(), objects.size());
        List<Throwable> failures = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLELISM)) {
            List<Future<?>> futures = new ArrayList<>(missing.size());
            for (Asset asset : missing) {
                String hash = asset.hash();
                futures.add(executor.submit(() -> downloader.download(
                        URI.create(RESOURCES_URL + hash.substring(0, 2) + "/" + hash), asset.file(), hash, asset.size())));
            }
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }
        }
        if (!failures.isEmpty()) {
            GradleException error = new GradleException(failures.size() + " assets failed to download", failures.getFirst());
            failures.stream().skip(1).limit(10).forEach(error::addSuppressed);
            throw error;
        }
    }

    private static boolean hasSize(Path file, long size) {
        try {
            return Files.isRegularFile(file) && Files.size(file) == size;
        } catch (java.io.IOException e) {
            throw new GradleException("Cannot inspect " + file, e);
        }
    }

    private record Asset(String hash, long size, Path file) {
    }
}
