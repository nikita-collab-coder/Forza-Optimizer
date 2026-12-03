package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.access.PresentSections;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Feature {@code poi_index} (idea from Lithium's POI search, own implementation): every POI search (villager job sites
 * and beds, portals, bees, lightning rods) visits each chunk column through {@code getInChunk}, one map lookup per
 * section — 24 per column, 81 columns for a villager's job search. For loaded columns only the sections that hold data
 * are visited ({@link PresentSections}); records come out in the same order as vanilla's
 * ({@code -Doptimized.debug.verifyPoi=true} compares both).
 */
@Mixin(PoiManager.class)
abstract class PoiManagerMixin {
    @Unique
    private static final boolean OPTIMIZED$VERIFY = Boolean.getBoolean("optimized.debug.verifyPoi");
    @Unique
    private static long optimized$verified;
    @Unique
    private static long optimized$mismatches;

    @WrapMethod(method = "getInChunk")
    private Stream<PoiRecord> optimized$indexedChunk(Predicate<Holder<PoiType>> predicate, ChunkPos chunkPos, PoiManager.Occupancy occupancy,
                                                     Operation<Stream<PoiRecord>> original) {
        if (!Feature.POI_INDEX.enabled()) {
            return original.call(predicate, chunkPos, occupancy);
        }
        List<Object> sections = ((PresentSections) this).optimized$presentSections(chunkPos.x(), chunkPos.z());
        if (sections == null) {
            return original.call(predicate, chunkPos, occupancy);
        }
        Stream<PoiRecord> indexed = sections.isEmpty() ? Stream.empty()
                : sections.stream().flatMap(section -> ((PoiSection) section).getRecords(predicate, occupancy));
        if (!OPTIMIZED$VERIFY) {
            return indexed;
        }
        List<PoiRecord> ours = indexed.toList();
        List<PoiRecord> vanilla = original.call(predicate, chunkPos, occupancy).toList();
        optimized$verified++;
        if (!ours.equals(vanilla)) {
            optimized$mismatches++;
            org.slf4j.LoggerFactory.getLogger("Optimized").error("POI index mismatch at {}: {} vs {}", chunkPos, ours, vanilla);
        }
        if ((optimized$verified & 16383) == 0) {
            org.slf4j.LoggerFactory.getLogger("Optimized").info("POI index verified {} chunk queries, {} mismatches", optimized$verified,
                    optimized$mismatches);
        }
        return ours.stream();
    }
}
