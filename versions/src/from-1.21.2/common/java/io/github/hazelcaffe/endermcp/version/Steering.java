package io.github.hazelcaffe.endermcp.version;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;

/** Since 1.21.2 the pressed movement keys are one record. */
public final class Steering {
    private Steering() {}

    public static void sneak(LocalPlayer p, boolean sneak) {
        Input k = p.input.keyPresses;
        p.input.keyPresses = new Input(k.forward(), k.backward(), k.left(), k.right(), k.jump(), sneak, k.sprint());
    }
}
