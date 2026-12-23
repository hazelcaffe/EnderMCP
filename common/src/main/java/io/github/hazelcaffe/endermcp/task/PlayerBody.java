package io.github.hazelcaffe.endermcp.task;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

/** The running game, as {@link PlayerControl} sees it. */
public final class PlayerBody implements PlayerControl.Body {
    private final EnderMcp mod;
    private Level level;
    private LocalPlayer player;

    public PlayerBody(EnderMcp mod) { this.mod = mod; }

    @Override public void begin(Minecraft mc) {
        level = mc.level;
        player = mc.player;
    }

    @Override public boolean isDead(Minecraft mc) { return mc.player.isDeadOrDying(); }

    @Override public String lost(Minecraft mc) {
        if (mc.level == null || mc.player == null) return "the player left the world";
        String problem = mod.gate().actionProblem(mc);
        if (problem != null) return problem;
        if (mc.level != level) return "the player is now in " + mc.level.dimension().location();
        // After an instant respawn there is a new player object, and the dead one was never seen.
        if (mc.player != player || mc.player.isDeadOrDying()) return "the player died at " + player.blockPosition().toShortString();
        return null;
    }

    @Override public float health(Minecraft mc) { return mc.player.getHealth(); }

    @Override public String blockedBy(Minecraft mc, Task task) {
        if (mc.screen == null) return mc.isPaused() ? "a menu" : null;
        return task.usesScreen(mc.screen) ? null : Screens.name(mc.screen);
    }

    @Override public boolean closeAutoPause(Minecraft mc) { return mc.screen != null && mod.closeAutoPause(mc); }

    @Override public void beginTick(Minecraft mc) { mod.controls().beginTick(mc); }

    @Override public void release(Minecraft mc) {
        mod.controls().clear();
        mod.input().releaseAll(mc);
    }
}
