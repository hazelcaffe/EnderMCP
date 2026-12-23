package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.safety.AiScope;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Low priority number: runs before mod loaders look for client-side commands. */
@Mixin(value = ClientPacketListener.class, priority = 100)
abstract class ClientPacketListenerMixin {
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void endermcp$guardCommand(String command, CallbackInfo ci) {
        if (AiScope.shouldBlockCommand(command)) ci.cancel();
    }

    //#if MC >= 1.21.6
    //$$ /** Commands from links in chat, signs and books. */
    //$$ @Inject(method = "sendUnattendedCommand", at = @At("HEAD"), cancellable = true)
    //$$ private void endermcp$guardUnattendedCommand(String command, net.minecraft.client.gui.screens.Screen after, CallbackInfo ci) {
    //$$     if (AiScope.shouldBlockCommand(command)) ci.cancel();
    //$$ }
    //#else
    @Inject(method = "sendUnsignedCommand", at = @At("HEAD"), cancellable = true)
    private void endermcp$guardUnsignedCommand(String command, CallbackInfoReturnable<Boolean> cir) {
        if (AiScope.shouldBlockCommand(command)) cir.setReturnValue(true);
    }
    //#endif
}
