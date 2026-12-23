package io.github.hazelcaffle.mcmcp.mixin;

import io.github.hazelcaffle.mcmcp.game.ScreenInput;
import io.github.hazelcaffle.mcmcp.safety.AiScope;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The player's own mouse always starts from the player's own pointer, wherever the AI has clicked meanwhile. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = {"onMove", "onPress", "onScroll"}, at = @At("HEAD"))
    private void mcmcp$ownPointer(CallbackInfo ci) { if (!AiScope.isActing()) ScreenInput.returnPointer((MouseHandler) (Object) this); }
}
