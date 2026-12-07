package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.server.ServerTimings;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * {@code -Doptimized.debug.timing}: logs how long the ring structure positions (strongholds) took to compute, from the
 * start of the calculation to the completion of its last biome search. Vanilla logs the same at debug level only.
 */
@Mixin(ChunkGeneratorStructureState.class)
abstract class DebugTimingRingsMixin {
    @Unique
    private static final Logger optimized$LOGGER = LoggerFactory.getLogger("Optimized");

    @WrapMethod(method = "generateRingPositions")
    private CompletableFuture<List<ChunkPos>> optimized$timeRings(Holder<StructureSet> structureSet, ConcentricRingsStructurePlacement placement,
                                                                  Operation<CompletableFuture<List<ChunkPos>>> original) {
        long start = System.nanoTime();
        CompletableFuture<List<ChunkPos>> positions = original.call(structureSet, placement);
        if (!ServerTimings.ENABLED) {
            return positions;
        }
        return positions.thenApply(list -> {
            optimized$LOGGER.info("Ring positions of {} ({}) computed in {} ms", structureSet.getRegisteredName(), list.size(),
                    (System.nanoTime() - start) / 1_000_000L);
            return list;
        });
    }
}
