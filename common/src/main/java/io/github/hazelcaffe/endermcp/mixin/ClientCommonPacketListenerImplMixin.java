package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.safety.AiScope;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientCommonPacketListenerImplMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void endermcp$guard(Packet<?> packet, CallbackInfo ci) {
        if (AiScope.shouldBlockPacket(packet)) ci.cancel();
    }
}
