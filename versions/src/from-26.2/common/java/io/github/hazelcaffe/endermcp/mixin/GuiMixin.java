package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.TextCapture;
import io.github.hazelcaffe.endermcp.gui.Hud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The part of GameRendererMixin that is about the GUI, which is collected here first and drawn later. */
@Mixin(Gui.class)
abstract class GuiMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private Screen screen;

    /** The first look at the overlay is right before the screen is drawn, also where a loader or mod replaces that call. */
    @Inject(method = "extractRenderState", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/Gui;overlay:Lnet/minecraft/client/gui/screens/Overlay;", opcode = 180 /* GETFIELD */, ordinal = 0))
    private void endermcp$startText(CallbackInfo ci) { if (screen != null) TextCapture.enterScreen(); }

    /** What comes next is the saving indicator in a world, and toasts everywhere. */
    @Inject(method = "extractRenderState", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractSavingIndicator(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;toastManager()Lnet/minecraft/client/gui/components/toasts/ToastManager;")})
    private void endermcp$endText(CallbackInfo ci) { TextCapture.leaveScreen(); }

    /** After screens and toasts, so the label is always visible, also in screenshots. */
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void endermcp$hud(CallbackInfo ci) {
        TextCapture.leaveScreen();
        if (!EnderMcp.isReady()) return;
        Hud.render(minecraft);
        EnderMcp.get().text().onFrame();
    }
}
