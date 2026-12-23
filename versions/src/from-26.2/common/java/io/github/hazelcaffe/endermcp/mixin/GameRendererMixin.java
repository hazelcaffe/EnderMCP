package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The whole frame is drawn when render returns. Text and the label are in GuiMixin. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "render", at = @At("RETURN"))
    private void endermcp$frame(CallbackInfo ci) { if (EnderMcp.isReady()) EnderMcp.get().frames().onFrame(minecraft); }
}
