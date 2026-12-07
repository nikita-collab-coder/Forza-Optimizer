package dev.optimized.mod.mixin.client;

import dev.optimized.mod.quit.BackgroundSaves;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.storage.LevelSummary;

/**
 * Feature {@code fast_quit}: while a world left with {@code fast_quit} is still saving, its integrated server holds
 * the folder's lock in this same process. Opening, creating, editing or deleting a world takes that lock, and listing
 * the worlds checks it — which, inside one process, fails with {@code OverlappingFileLockException}; vanilla then
 * leaves the world out of the list, an empty list opens "Create New World" and the world looks deleted (it is still
 * on disk). So all of these wait for the background saves first (normally well under a second).
 */
@Mixin(LevelStorageSource.class)
abstract class LevelStorageSourceFastQuitMixin {
    @Inject(method = {"validateAndCreateAccess", "createAccess"}, at = @At("HEAD"))
    private void optimized$waitForBackgroundSaves(String levelId, CallbackInfoReturnable<LevelStorageSource.LevelStorageAccess> cir) {
        BackgroundSaves.awaitAll();
    }

    @Inject(method = "loadLevelSummaries", at = @At("HEAD"))
    private void optimized$waitBeforeListing(LevelStorageSource.LevelCandidates candidates, CallbackInfoReturnable<CompletableFuture<List<LevelSummary>>> cir) {
        BackgroundSaves.awaitAll();
    }
}
