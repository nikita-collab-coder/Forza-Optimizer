package dev.optimized.mod.mixin.common;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Access to the queued packet record's {@code handle()} (it is a private record inside {@code PacketProcessor}). */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public interface ListenerAndPacketInvoker {
    @Invoker("handle")
    void optimized$handle();
}
