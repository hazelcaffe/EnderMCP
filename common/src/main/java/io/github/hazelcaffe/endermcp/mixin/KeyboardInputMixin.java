package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.Controls;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a task steers, movement comes from Controls instead of the keyboard, in the same form. */
@Mixin(KeyboardInput.class)
abstract class KeyboardInputMixin extends Input {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void endermcp$steer(boolean slow, float slowFactor, CallbackInfo ci) {
        if (!EnderMcp.isReady()) return;
        Controls c = EnderMcp.get().controls();
        if (!c.isActive()) return;
        up = c.forward() > 0;
        down = c.forward() < 0;
        left = c.strafe() > 0;
        right = c.strafe() < 0;
        forwardImpulse = slow ? c.forward() * slowFactor : c.forward();
        leftImpulse = slow ? c.strafe() * slowFactor : c.strafe();
        jumping = c.jumping();
        shiftKeyDown = c.sneaking();
        ci.cancel();
    }
}
