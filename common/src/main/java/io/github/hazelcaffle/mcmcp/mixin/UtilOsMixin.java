package io.github.hazelcaffle.mcmcp.mixin;

import io.github.hazelcaffle.mcmcp.safety.AiScope;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.URI;

/** Files and folders go through this method too. */
@Mixin(targets = "net.minecraft.Util$OS")
abstract class UtilOsMixin {
    @Inject(method = "openUri(Ljava/net/URI;)V", at = @At("HEAD"), cancellable = true)
    private void mcmcp$guard(URI uri, CallbackInfo ci) {
        if (AiScope.shouldBlockLink()) ci.cancel();
    }
}
