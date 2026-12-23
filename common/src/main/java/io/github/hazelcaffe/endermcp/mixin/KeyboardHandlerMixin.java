package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sees the panic key the moment it is pressed, whatever screen is open. The resume key also works over the pause menu,
 * which opens by itself when the window isn't focused. Key presses made by the AI don't count.
 */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"))
    //#if MC >= 1.21.9
    //$$ private void endermcp$ownKeys(long window, int action, net.minecraft.client.input.KeyEvent event, CallbackInfo ci) {
    //#else
    private void endermcp$ownKeys(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
    //#endif
        if (action != GLFW.GLFW_PRESS || window != minecraft.getWindow().getWindow() || !EnderMcp.isReady() || AiScope.isActing()) return;
        EnderMcp mod = EnderMcp.get();
        if (mod.panicKey().matches(key, scanCode)) mod.panic();
        else if (minecraft.screen instanceof PauseScreen && mod.resumeKey().matches(key, scanCode)) mod.resume();
    }

    /** The clipboard can hold passwords, so the AI can neither paste it into the game nor overwrite it. */
    @Inject(method = "getClipboard", at = @At("HEAD"), cancellable = true)
    private void endermcp$noPaste(CallbackInfoReturnable<String> cir) { if (AiScope.isOpen()) cir.setReturnValue(""); }

    @Inject(method = "setClipboard", at = @At("HEAD"), cancellable = true)
    private void endermcp$noCopy(String text, CallbackInfo ci) { if (AiScope.isOpen()) ci.cancel(); }
}
