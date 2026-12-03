package dev.optimized.mod.mixin.client;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.ChunkCommandImage;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Feature {@code chunk_draw_lists}: the chunk draw commands (the only data written through
 * {@code writeDataBatchedMultiple}) are written into the GPU ring buffer every frame, one by one. While the draw list
 * cache serves the same lists ({@link ChunkCommandImage}), the bytes are the same as last frame, so they are copied
 * in one block from an image kept since the lists were built. Slices, ring bookkeeping and the resize rule are
 * vanilla's.
 */
@Mixin(DynamicGpuDataStorageMapped.class)
abstract class DynamicGpuDataStorageMappedMixin<T extends DynamicGpuDataStorage.DynamicGpuData> {
    @Shadow
    @Final
    private int blockSize;
    @Shadow
    private MappableRingBuffer ringBuffer;
    @Shadow
    private int nextBlock;
    @Shadow
    private int capacity;
    @Shadow
    private @Nullable T lastData;

    @Shadow
    private void resizeBuffers(int newCapacity) {
        throw new AssertionError("shadowed");
    }

    @Unique
    private long optimized$imageVersion = -1L;
    @Unique
    private @Nullable ByteBuffer optimized$image;
    @Unique
    private int @Nullable [] optimized$imageCounts;

    @Inject(method = "writeDataBatchedMultiple", at = @At("HEAD"), cancellable = true)
    private void optimized$copyImage(List<List<T>> dataLists, CallbackInfoReturnable<GpuBufferSlice[]> cir) {
        long version = ChunkCommandImage.frameVersion();
        if (!Feature.CHUNK_DRAW_LISTS.enabled() || version < 0 || dataLists.isEmpty()) {
            this.optimized$imageVersion = -1L;
            return;
        }
        if (version == this.optimized$imageVersion && this.optimized$sameShape(dataLists)) {
            cir.setReturnValue(this.optimized$writeImage(dataLists));
        }
    }

    @Inject(method = "writeDataBatchedMultiple", at = @At("RETURN"))
    private void optimized$keepImage(List<List<T>> dataLists, CallbackInfoReturnable<GpuBufferSlice[]> cir) {
        long version = ChunkCommandImage.frameVersion();
        if (!Feature.CHUNK_DRAW_LISTS.enabled() || version < 0 || dataLists.isEmpty() || version == this.optimized$imageVersion) {
            return;
        }
        int total = 0;
        int[] counts = new int[dataLists.size()];
        for (int i = 0; i < counts.length; i++) {
            counts[i] = dataLists.get(i).size();
            total += counts[i];
        }
        ByteBuffer image = this.optimized$image;
        int bytes = total * this.blockSize;
        if (image == null || image.capacity() < bytes) {
            image = ByteBuffer.allocateDirect(Math.max(bytes, image == null ? 0 : image.capacity() * 2)).order(ByteOrder.nativeOrder());
            this.optimized$image = image;
        }
        image.clear();
        int index = 0;
        for (List<T> list : dataLists) {
            for (T data : list) {
                image.position(index++ * this.blockSize);
                data.write(image);
            }
        }
        image.position(0).limit(bytes);
        this.optimized$imageCounts = counts;
        this.optimized$imageVersion = version;
    }

    @Unique
    private boolean optimized$sameShape(List<List<T>> dataLists) {
        int[] counts = this.optimized$imageCounts;
        if (counts == null || counts.length != dataLists.size()) {
            return false;
        }
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] != dataLists.get(i).size()) {
                return false;
            }
        }
        return true;
    }

    /** Vanilla's writeDataBatchedMultiple with the per-element writes replaced by one copy of the image. */
    @Unique
    private GpuBufferSlice[] optimized$writeImage(List<List<T>> dataLists) {
        int totalCount = 0;
        for (List<T> data : dataLists) {
            totalCount += data.size();
        }
        if (this.nextBlock + totalCount > this.capacity) {
            this.resizeBuffers(net.minecraft.util.Mth.smallestEncompassingPowerOfTwo(Math.max(this.capacity + 1, totalCount)));
        }
        int offset = this.nextBlock * this.blockSize;
        GpuBufferSlice[] result = new GpuBufferSlice[dataLists.size()];
        ByteBuffer image = this.optimized$image.duplicate().order(ByteOrder.nativeOrder());
        try (GpuBufferSlice.MappedView view = this.ringBuffer.currentBuffer().slice(offset, totalCount * this.blockSize).map(false, true)) {
            ByteBuffer target = view.data();
            if (target.order() != ByteOrder.nativeOrder()) {
                throw new IllegalStateException("Mapped buffer is not in native byte order");
            }
            target.put(image);
        }
        for (int i = 0; i < dataLists.size(); i++) {
            int count = dataLists.get(i).size();
            result[i] = this.ringBuffer.currentBuffer().slice(offset, count * this.blockSize);
            offset += count * this.blockSize;
        }
        this.nextBlock += totalCount;
        this.lastData = dataLists.getLast().getLast();
        return result;
    }
}
