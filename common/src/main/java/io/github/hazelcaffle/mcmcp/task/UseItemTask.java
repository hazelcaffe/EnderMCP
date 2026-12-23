package io.github.hazelcaffle.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.act.Aim;
import io.github.hazelcaffle.mcmcp.act.Items;
import io.github.hazelcaffle.mcmcp.game.Describe;
import io.github.hazelcaffle.mcmcp.game.Screens;
import io.github.hazelcaffle.mcmcp.tool.Json;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/** Right-clicks with an item where the player looks, and can hold the button down, as for a bow or a shield. */
public final class UseItemTask extends Task {
    private static final int AFTER_TICKS = 6;

    private final Item item;
    private final Vec3 at;
    private final int holdTicks;
    private final Map<Item, Integer> before;
    private boolean clicked;
    private int ticks;

    public UseItemTask(McMcp mod, Minecraft mc, Item item, Vec3 at, double holdSeconds) throws ToolException {
        super(mod);
        this.item = item;
        this.at = at;
        this.holdTicks = (int) Math.ceil(holdSeconds * 20);
        this.before = Items.totals(mc.player.getInventory());
        if (item != null && Items.find(mc.player.getInventory(), s -> s.is(item)) < 0) throw new ToolException("You don't carry " + Describe.id(item) + ".");
        if (item == null && mc.player.getMainHandItem().isEmpty()) throw new ToolException("The main hand is empty. Name the item to use.");
    }

    @Override public String label() { return "using " + (item == null ? "the held item" : Describe.id(item)); }

    @Override public boolean usesScreen(Screen screen) { return clicked; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        mod.controls().take();
        if (!clicked) {
            if (item != null && !p.getMainHandItem().is(item)) {
                Items.hold(mc, Items.find(p.getInventory(), s -> s.is(item)));
                return null;
            }
            if (at != null && !Aim.at(p, at)) return null;
            mc.gameRenderer.pick(1);
            if (holdTicks > 0) mod.controls().use();
            Aim.use(mc);
            clicked = true;
            return null;
        }
        if (++ticks < holdTicks) {
            if (mc.screen != null) return "opened " + Screens.name(mc.screen);
            mod.controls().use();
            return null;
        }
        if (ticks < holdTicks + AFTER_TICKS) return null;
        return mc.screen != null ? "opened " + Screens.name(mc.screen) : "used";
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("held", mc.player.getMainHandItem().isEmpty() ? null : Describe.stack(mc.player.getMainHandItem()));
        JsonObject gained = CollectTask.gained(before, mc);
        if (!gained.isEmpty()) o.add("gained", gained);
        return o;
    }
}
