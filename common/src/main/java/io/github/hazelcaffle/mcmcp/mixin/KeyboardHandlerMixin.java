package io.github.hazelcaffle.mcmcp.mixin;

import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.safety.AiScope;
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

/**
 * Sees the panic key the moment it is pressed, whatever screen is open. The resume key also works over the pause menu,
 * which opens by itself when the window isn't focused. Key presses made by the AI don't count.
 */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"))
    private void mcmcp$ownKeys(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS || window != minecraft.getWindow().getWindow() || !McMcp.isReady() || AiScope.isOpen()) return;
        McMcp mod = McMcp.get();
        if (mod.panicKey().matches(key, scanCode)) mod.panic();
        else if (minecraft.screen instanceof PauseScreen && mod.resumeKey().matches(key, scanCode)) mod.resume();
    }
}
