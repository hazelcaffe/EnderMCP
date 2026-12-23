package io.github.hazelcaffle.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.act.Navigator;
import io.github.hazelcaffle.mcmcp.path.Goal;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import io.github.hazelcaffle.mcmcp.tool.Json;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;

/** Walks to a place. */
public final class GotoTask extends Task {
    private final String where;
    private final Navigator navigator;

    public GotoTask(McMcp mod, String where, Goal goal, PathOptions options) {
        super(mod);
        this.where = where;
        this.navigator = new Navigator(mod, goal, options);
    }

    @Override public String label() { return "going to " + where; }

    @Override public String tick(Minecraft mc) throws ToolException { return navigator.tick(mc) ? "arrived" : null; }

    @Override public JsonObject progress(Minecraft mc) { return Json.obj("position", mc.player.blockPosition()); }
}
