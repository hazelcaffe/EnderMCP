package io.github.hazelcaffle.mcmcp.game;

import io.github.hazelcaffle.mcmcp.McMcp;
import net.minecraft.client.Minecraft;

/** Runs the one task that may steer the player, and cleans up after it. */
public final class PlayerControl {
    private final McMcp mod;

    public PlayerControl(McMcp mod) { this.mod = mod; }

    /** Called once per client tick, after queued requests. */
    public void tick(Minecraft mc) {
        mod.controls().beginTick(mc);
    }

    /** Ends the task and lets go of everything, right now and not on the next tick. */
    public void stop(String reason) {
        mod.controls().clear();
    }

    public String label() { return null; }
}
