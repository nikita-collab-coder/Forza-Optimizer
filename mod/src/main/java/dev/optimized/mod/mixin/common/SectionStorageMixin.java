package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.access.PresentSections;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Feature {@code poi_index}: per chunk column, a bit mask of the sections whose stored value is present. The section
 * map only ever changes through {@code put} in {@code getOrCreate} and {@code unpackChunk} (nothing is removed), and
 * every such put drops the column's mask, so a cached mask always matches the map.
 */
@Mixin(SectionStorage.class)
abstract class SectionStorageMixin implements PresentSections {
    @Shadow
    @Final
    private Long2ObjectMap<Optional<?>> storage;

    @Shadow
    @Final
    protected net.minecraft.world.level.LevelHeightAccessor levelHeightAccessor;

    /** column key -> mask of present sections (bit i = section minY + i). */
    @Unique
    private @Nullable Long2LongOpenHashMap optimized$masks;

    @WrapOperation(method = {"getOrCreate", "unpackChunk(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/storage/SectionStorage$PackedChunk;)V"},
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;put(JLjava/lang/Object;)Ljava/lang/Object;"))
    private Object optimized$dropMask(Long2ObjectMap<Object> map, long sectionKey, Object value, Operation<Object> original) {
        Long2LongOpenHashMap masks = this.optimized$masks;
        if (masks != null) {
            masks.remove(ChunkPos.pack(SectionPos.x(sectionKey), SectionPos.z(sectionKey)));
        }
        return original.call(map, sectionKey, value);
    }

    @Override
    public @Nullable List<Object> optimized$presentSections(int chunkX, int chunkZ) {
        int minSectionY = this.levelHeightAccessor.getMinSectionY();
        int maxSectionY = this.levelHeightAccessor.getMaxSectionY();
        int count = maxSectionY - minSectionY + 1;
        if (count > 63) {
            return null;
        }
        Long2LongOpenHashMap masks = this.optimized$masks;
        if (masks == null) {
            masks = new Long2LongOpenHashMap();
            masks.defaultReturnValue(-1L);
            this.optimized$masks = masks;
        }
        long columnKey = ChunkPos.pack(chunkX, chunkZ);
        long mask = masks.get(columnKey);
        if (mask < 0) {
            mask = 0L;
            for (int i = 0; i < count; i++) {
                Optional<?> value = this.storage.get(SectionPos.asLong(chunkX, minSectionY + i, chunkZ));
                if (value == null) {
                    return null; // not loaded: vanilla's getOrLoad will load it
                }
                if (value.isPresent()) {
                    mask |= 1L << i;
                }
            }
            masks.put(columnKey, mask);
        }
        List<Object> sections = new ArrayList<>(Long.bitCount(mask));
        for (long bits = mask; bits != 0; bits &= bits - 1) {
            int i = Long.numberOfTrailingZeros(bits);
            sections.add(this.storage.get(SectionPos.asLong(chunkX, minSectionY + i, chunkZ)).get());
        }
        return sections;
    }
}
