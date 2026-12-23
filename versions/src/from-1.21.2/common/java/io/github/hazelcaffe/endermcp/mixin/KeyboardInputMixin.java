package io.github.hazelcaffe.endermcp.mixin;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.Controls;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a task steers, movement comes from Controls instead of the keyboard, in the same form. */
@Mixin(KeyboardInput.class)
abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    //#if MC >= 1.21.4
    //$$ private void endermcp$steer(CallbackInfo ci) {
    //#else
    private void endermcp$steer(boolean slow, float slowFactor, CallbackInfo ci) {
    //#endif
        if (!EnderMcp.isReady()) return;
        Controls c = EnderMcp.get().controls();
        if (!c.isActive()) return;
        keyPresses = new Input(c.forward() > 0, c.forward() < 0, c.strafe() > 0, c.strafe() < 0, c.jumping(), c.sneaking(), keyPresses.sprint());
        //#if MC >= 1.21.5
        //$$ moveVector = new net.minecraft.world.phys.Vec2(c.strafe(), c.forward()).normalized();
        //#else
        forwardImpulse = c.forward();
        leftImpulse = c.strafe();
        //#endif
        //#if MC < 1.21.4
        if (slow) {
            forwardImpulse *= slowFactor;
            leftImpulse *= slowFactor;
        }
        //#endif
        ci.cancel();
    }
}
