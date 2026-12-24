package io.github.hazelcaffe.endermcp.mixin;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.TextCapture;
import io.github.hazelcaffe.endermcp.gui.Hud;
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
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0))
    private void endermcp$startText(CallbackInfo ci) { if (minecraft.screen != null) TextCapture.enterScreen(); }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;handleDelayedNarration()V"))
    private void endermcp$endText(CallbackInfo ci) { TextCapture.leaveScreen(); }

    /** After screens and toasts, so the label is always visible, also in screenshots. What was collected is drawn right after this. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
    private void endermcp$hud(CallbackInfo ci) {
        TextCapture.leaveScreen();
        if (!EnderMcp.isReady()) return;
        Hud.render(minecraft);
        EnderMcp.get().text().onFrame();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void endermcp$frame(CallbackInfo ci) { if (EnderMcp.isReady()) EnderMcp.get().frames().onFrame(minecraft); }
}
