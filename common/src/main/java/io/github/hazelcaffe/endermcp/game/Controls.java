package io.github.hazelcaffe.endermcp.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * The inputs the AI is holding right now. They are wiped at the start of every tick, and a running task has to ask for
 * them again. So nothing can stay pressed after a task ends, fails or is cancelled.
 *
 * <p>The game's real key bindings are never touched. Mixins read this class at the points where Minecraft reads them,
 * which also makes it work while the window isn't focused.
 */
public final class Controls {
    /** Whether the AI steers this tick. While false, the player's own keys work normally. */
    private boolean active;
    private float forward;
    private float strafe;
    private boolean jump;
    private boolean sneak;
    private boolean sprint;
    private boolean attack;
    private boolean use;
    private boolean screenWasOpen;

    public void beginTick(Minecraft mc) {
        clear();
        screenWasOpen = mc.screen != null;
    }

    /** Lets go of everything, at once. */
    public void clear() {
        active = jump = sneak = sprint = attack = use = false;
        forward = strafe = 0;
    }

    /** Takes over the inputs for this tick, so the player's own movement keys don't fight the task. */
    public Controls take() {
        active = true;
        return this;
    }

    public Controls move(float forward, float strafe) {
        take();
        this.forward = forward;
        this.strafe = strafe;
        return this;
    }

    public Controls jump() { take(); jump = true; return this; }

    public Controls sneak() { take(); sneak = true; return this; }

    public Controls sprint() { take(); sprint = true; return this; }

    public Controls attack() { take(); attack = true; return this; }

    public Controls use() { take(); use = true; return this; }

    public boolean isActive() { return active; }

    public float forward() { return forward; }

    public float strafe() { return strafe; }

    public boolean jumping() { return jump; }

    public boolean sneaking() { return sneak; }

    public boolean usingHeld() { return active && use; }

    /** Minecraft ignores attacks after a screen closes until the button has been up for one tick. */
    public boolean attackHeld(Minecraft mc) { return attack && !screenWasOpen && mc.screen == null; }

    /** Starts sprinting only when a player holding the sprint key could. */
    public void applySprint(LocalPlayer player) {
        if (active && sprint && forward > 0 && !sneak && !player.isSprinting() && !player.isUsingItem()
                && !player.horizontalCollision
                && (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly)
                && !player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)) {
            player.setSprinting(true);
        }
    }
}
