package io.github.hazelcaffe.mcmcp.mixin;

import io.github.hazelcaffe.mcmcp.safety.AiScope;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.URI;

/** Files and folders go through this method too. */
//#if MC >= 26.3
//$$ @Mixin(com.mojang.blaze3d.Blaze3D.class)
//#elseif MC >= 1.21.11
//$$ @Mixin(targets = "net.minecraft.util.Util$OS")
//#else
@Mixin(targets = "net.minecraft.Util$OS")
//#endif
abstract class UtilOsMixin {
    @Inject(method = "openUri(Ljava/net/URI;)V", at = @At("HEAD"), cancellable = true)
    //#if MC >= 26.3
    //$$ private static void mcmcp$guard(URI uri, CallbackInfo ci) {
    //#else
    private void mcmcp$guard(URI uri, CallbackInfo ci) {
    //#endif
        if (AiScope.shouldBlockLink()) ci.cancel();
    }
}
