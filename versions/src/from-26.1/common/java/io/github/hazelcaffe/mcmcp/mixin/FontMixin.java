package io.github.hazelcaffe.mcmcp.mixin;

import io.github.hazelcaffe.mcmcp.game.TextCapture;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** All text on the GUI is collected here before it is drawn, also in custom screens of other mods. Not required, see the older FontMixin. */
@Mixin(GuiRenderState.class)
abstract class FontMixin {
    @Inject(method = "addText", at = @At("HEAD"), require = 0)
    private void mcmcp$text(GuiTextRenderState state, CallbackInfo ci) {
        if (!TextCapture.isRecording()) return;
        GuiTextRenderStateAccessor s = (GuiTextRenderStateAccessor) (Object) state;
        StringBuilder sb = new StringBuilder();
        s.mcmcp$text().accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        TextCapture.add(s.mcmcp$font(), sb.toString(), s.mcmcp$x(), s.mcmcp$y(), new Matrix4f().mul(state.pose));
    }
}
