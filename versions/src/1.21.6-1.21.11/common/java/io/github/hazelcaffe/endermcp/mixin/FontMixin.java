package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.game.TextCapture;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** All text on the GUI is collected here before it is drawn, also in custom screens of other mods. Not required, see the older FontMixin. */
@Mixin(GuiRenderState.class)
abstract class FontMixin {
    @Inject(method = "submitText", at = @At("HEAD"), require = 0)
    private void endermcp$text(GuiTextRenderState state, CallbackInfo ci) {
        if (!TextCapture.isRecording()) return;
        GuiTextRenderStateAccessor s = (GuiTextRenderStateAccessor) (Object) state;
        StringBuilder sb = new StringBuilder();
        s.endermcp$text().accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        TextCapture.add(s.endermcp$font(), sb.toString(), s.endermcp$x(), s.endermcp$y(), new Matrix4f().mul(state.pose));
    }
}
