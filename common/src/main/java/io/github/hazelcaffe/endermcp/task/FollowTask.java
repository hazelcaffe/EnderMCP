package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Navigator;
import io.github.hazelcaffe.endermcp.path.Goal;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Stays close to an entity for a while. */
public final class FollowTask extends Task {
    private static final int MAX_FAILURES = 5;

    private final String what;
    private final Entity target;
    private final int distance;
    private final int ticks;
    private int tick;
    private int failures;
    private int rest;
    private Navigator navigator;
    private BlockPos goal;

    public FollowTask(EnderMcp mod, String what, Entity target, int distance, int seconds) {
        super(mod);
        this.what = what;
        this.target = target;
        this.distance = distance;
        this.ticks = seconds * 20;
    }

    @Override public String label() { return "following " + what; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (++tick > ticks) return "followed " + what + " for " + ticks / 20 + " seconds";
        if (target.isRemoved()) throw new ToolException(what + " is gone or too far away");
        if (rest > 0) {
            rest--;
            return null;
        }
        boolean near = mc.player.distanceTo(target) <= distance + 1;
        if (navigator == null) {
            if (near) {
                Aim.at(mc.player, target.getEyePosition());
                return null;
            }
            goal = target.blockPosition();
            navigator = new Navigator(mod, Goal.near(goal, distance), PathOptions.WALK);
        } else if (goal.distManhattan(target.blockPosition()) > 2 && navigator.canPause(mc.player) && tick % 5 == 0) {
            navigator = null;
            return null;
        }
        try {
            if (navigator.tick(mc) || near && navigator.canPause(mc.player)) {
                navigator = null;
                failures = 0;
            }
        } catch (ToolException e) {
            navigator = null;
            // It may be jumping or in the air for a moment.
            if (++failures >= MAX_FAILURES) throw new ToolException("can't get to " + what + ": " + e.getMessage());
            rest = 20;
        }
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        return Json.obj("target", target.blockPosition(), "distance", mc.player.distanceTo(target), "seconds_left", Math.max(0, ticks - tick) / 20);
    }
}
