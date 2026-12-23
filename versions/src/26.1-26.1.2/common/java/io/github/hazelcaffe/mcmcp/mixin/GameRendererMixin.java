package io.github.hazelcaffe.mcmcp.mixin;
import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.game.TextCapture;
import io.github.hazelcaffe.mcmcp.gui.Hud;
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
    @Shadow @Final private Minecraft minecraft;

    /** The first look at the overlay is right before the screen is drawn, also where a loader or mod replaces that call. */
    @Inject(method = "extractGui", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0))
    private void mcmcp$startText(CallbackInfo ci) { if (minecraft.screen != null) TextCapture.enterScreen(); }

    @Inject(method = "extractGui", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;handleDelayedNarration()V"))
    private void mcmcp$endText(CallbackInfo ci) { TextCapture.leaveScreen(); }

    /** After screens and toasts, so the label is always visible, also in screenshots. */
    @Inject(method = "extractGui", at = @At("RETURN"))
    private void mcmcp$hud(CallbackInfo ci) {
        TextCapture.leaveScreen();
        if (!McMcp.isReady()) return;
        Hud.render(minecraft);
        McMcp.get().text().onFrame();
    }

    /** The GUI was only collected above. The whole frame is drawn when render returns. */
    @Inject(method = "render", at = @At("RETURN"))
    private void mcmcp$frame(CallbackInfo ci) { if (McMcp.isReady()) McMcp.get().frames().onFrame(minecraft); }
}
