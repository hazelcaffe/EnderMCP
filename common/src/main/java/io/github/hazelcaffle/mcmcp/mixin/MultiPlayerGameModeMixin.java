package io.github.hazelcaffle.mcmcp.mixin;

import io.github.hazelcaffle.mcmcp.McMcp;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
    /** Minecraft stops eating or drawing a bow when the use key is up. A task holds it through Controls instead. */
    @Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
    private void mcmcp$holdUse(Player player, CallbackInfo ci) {
        if (McMcp.isReady() && McMcp.get().controls().usingHeld()) ci.cancel();
    }
}
