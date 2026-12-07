package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.access.PacketBudget;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code packet_budget}: network packets are handled for at most {@value #BUDGET_NANOS} ns per frame, the
 * rest in the next frames, in the same order. Vanilla handles the whole queue at once, so a burst of new chunks (flying
 * over new terrain, a teleport) made single frames take tens of milliseconds. The server's chunk sending adapts to the
 * client's handling time on its own (vanilla's chunk batch size calculation), so steady loading is not slowed.
 */
@Mixin(Minecraft.class)
abstract class MinecraftPacketBudgetMixin {
    @Unique
    private static final long BUDGET_NANOS = 3_000_000L;

    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/PacketProcessor;processQueuedPackets()V"))
    private void optimized$budgetPackets(PacketProcessor processor, Operation<Void> original) {
        if (Feature.PACKET_BUDGET.enabled()) {
            ((PacketBudget) processor).optimized$processQueuedPackets(System.nanoTime() + BUDGET_NANOS);
        } else {
            original.call(processor);
        }
    }
}
