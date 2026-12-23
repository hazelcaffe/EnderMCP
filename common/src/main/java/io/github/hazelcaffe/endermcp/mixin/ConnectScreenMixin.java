package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
abstract class ConnectScreenMixin {
    /** The real target, also when a server sends the player on to another one. */
    @Inject(method = "connect", at = @At("HEAD"))
    private void endermcp$rememberAddress(Minecraft mc, ServerAddress address, ServerData data, TransferState transfer, CallbackInfo ci) {
        if (EnderMcp.isReady()) EnderMcp.get().onConnecting(address, data);
    }
}
