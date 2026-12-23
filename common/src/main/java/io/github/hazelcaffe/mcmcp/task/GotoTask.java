package io.github.hazelcaffe.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.act.BaritoneWalk;
import io.github.hazelcaffe.mcmcp.act.Navigator;
import io.github.hazelcaffe.mcmcp.path.Goal;
import io.github.hazelcaffe.mcmcp.path.PathOptions;
import io.github.hazelcaffe.mcmcp.tool.Json;
import io.github.hazelcaffe.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Walks to a place. */
public final class GotoTask extends Task {
    private final String where;
    private final Navigator navigator;
    /** Null unless Baritone walks. Where it stops short, the built-in pathfinder takes over. */
    private BaritoneWalk baritone;
    private boolean usedBaritone;

    /** @param target null for any height at x, z */
    public GotoTask(McMcp mod, BlockPos target, int x, int z, int range, PathOptions options) {
        super(mod);
        this.where = target != null ? target.toShortString() : "x=" + x + " z=" + z;
        this.navigator = new Navigator(mod, target != null ? Goal.near(target, range) : Goal.column(x, z, range), options);
        this.baritone = BaritoneWalk.create(mod, target, x, z, range, options);
        this.usedBaritone = baritone != null;
    }

    @Override public String label() { return "going to " + where; }

    @Override public String tick(Minecraft mc) throws ToolException {
        if (baritone != null) {
            if (baritone.tick()) return null;
            baritone = null;
        }
        return navigator.tick(mc) ? "arrived" : null;
    }

    @Override public void waiting(Minecraft mc) { if (baritone != null) baritone.stop(); }

    @Override public void end(Minecraft mc) { if (baritone != null) baritone.stop(); }

    @Override public JsonObject progress(Minecraft mc) { return Json.obj("position", mc.player.blockPosition(), "walked_by", usedBaritone ? "baritone" : null); }
}
