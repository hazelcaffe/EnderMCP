package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.game.ScreenInput;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the AI's clicks have Shift, Ctrl or Alt held. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    @Inject(method = "hasShiftDown", at = @At("HEAD"), cancellable = true)
    private static void endermcp$shift(CallbackInfoReturnable<Boolean> cir) { if (ScreenInput.isHeld(GLFW.GLFW_MOD_SHIFT)) cir.setReturnValue(true); }

    @Inject(method = "hasControlDown", at = @At("HEAD"), cancellable = true)
    private static void endermcp$control(CallbackInfoReturnable<Boolean> cir) { if (ScreenInput.isHeld(GLFW.GLFW_MOD_CONTROL)) cir.setReturnValue(true); }

    @Inject(method = "hasAltDown", at = @At("HEAD"), cancellable = true)
    private static void endermcp$alt(CallbackInfoReturnable<Boolean> cir) { if (ScreenInput.isHeld(GLFW.GLFW_MOD_ALT)) cir.setReturnValue(true); }
}
