package io.github.hazelcaffle.mcmcp.mixin;

import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.game.TextCapture;
import io.github.hazelcaffle.mcmcp.gui.Hud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Shadow @Final Minecraft minecraft;

    /**
     * Around the place where screens are drawn, so read_screen sees their text. Hooks inside Screen itself would miss mods
     * that replace its drawing method, such as Mekanism.
     */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0))
    private void mcmcp$startText(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        if (minecraft.screen != null) TextCapture.enterScreen();
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;handleDelayedNarration()V"))
    private void mcmcp$endText(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) { TextCapture.leaveScreen(); }

    /** After screens and toasts, so the label is always visible, also in screenshots. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;flush()V", shift = At.Shift.AFTER))
    private void mcmcp$hud(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        TextCapture.leaveScreen();
        if (!McMcp.isReady()) return;
        Hud.render(minecraft);
        McMcp.get().text().onFrame();
        McMcp.get().frames().onFrame(minecraft);
    }
}
