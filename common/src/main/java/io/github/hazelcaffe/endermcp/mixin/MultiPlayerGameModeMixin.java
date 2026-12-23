package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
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
    private void endermcp$holdUse(Player player, CallbackInfo ci) {
        if (EnderMcp.isReady() && EnderMcp.get().controls().usingHeld()) ci.cancel();
    }
}
