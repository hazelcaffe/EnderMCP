package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Turns the player's head. */
public final class LookTask extends Task {
    private final String what;
    private final Entity entity;
    private final Vec3 point;

    public LookTask(EnderMcp mod, String what, Entity entity, Vec3 point) {
        super(mod);
        this.what = what;
        this.entity = entity;
        this.point = point;
    }

    @Override public String label() { return "looking at " + what; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (entity != null && entity.isRemoved()) throw new ToolException(what + " is gone");
        return Aim.at(mc.player, entity != null ? entity.getEyePosition() : point) ? "looking at " + what : null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        return Json.obj("yaw", net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()), "pitch", mc.player.getXRot());
    }
}
