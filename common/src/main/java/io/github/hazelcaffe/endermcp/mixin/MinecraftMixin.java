package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    /** Lets a task hold the attack button. Everything after this point is Minecraft's own mining code. */
    @ModifyVariable(method = "continueAttack", at = @At("HEAD"), argsOnly = true)
    private boolean endermcp$holdAttack(boolean held) {
        return EnderMcp.isReady() && EnderMcp.get().controls().isActive()
                ? EnderMcp.get().controls().attackHeld((Minecraft) (Object) this) : held;
    }

    /** The player types to the AI in another window, so losing focus must not pause the game while it is in use. */
    @Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
    private void endermcp$keepRunning(boolean pauseOnly, CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (EnderMcp.isReady() && !mc.isWindowActive() && EnderMcp.get().keepsGameRunning()) ci.cancel();
    }

    @Inject(method = "pauseGame", at = @At("RETURN"))
    private void endermcp$rememberAutoPause(boolean pauseOnly, CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (EnderMcp.isReady() && !mc.isWindowActive() && mc.screen != null) EnderMcp.get().onPausedByFocusLoss(mc.screen);
    }
}
