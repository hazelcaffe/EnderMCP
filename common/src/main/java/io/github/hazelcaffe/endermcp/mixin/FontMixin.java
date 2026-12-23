package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.game.TextCapture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * All text goes through these two methods, also in custom screens of other mods. Not required: where another mod replaces
 * the way text is drawn, read_screen only loses the text.
 */
@Mixin(Font.class)
abstract class FontMixin {
    @Inject(method = "drawInternal(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)I", at = @At("HEAD"), require = 0)
    private void endermcp$string(String text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffer, Font.DisplayMode mode, int background, int light, boolean bidi, CallbackInfoReturnable<Integer> cir) {
        if (TextCapture.isRecording()) TextCapture.add((Font) (Object) this, text, x, y, pose);
    }

    //#if MC >= 1.21.2
    //$$ @Inject(method = "drawInternal(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)I", at = @At("HEAD"), require = 0)
    //$$ private void endermcp$sequence(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffer, Font.DisplayMode mode, int background, int light, boolean inverse, CallbackInfoReturnable<Integer> cir) {
    //#else
    @Inject(method = "drawInternal(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I", at = @At("HEAD"), require = 0)
    private void endermcp$sequence(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffer, Font.DisplayMode mode, int background, int light, CallbackInfoReturnable<Integer> cir) {
    //#endif
        if (!TextCapture.isRecording()) return;
        StringBuilder sb = new StringBuilder();
        text.accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        TextCapture.add((Font) (Object) this, sb.toString(), x, y, pose);
    }
}
