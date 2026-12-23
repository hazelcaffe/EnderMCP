package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.ChatLog;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Screens;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/** Goes to a block or entity and right-clicks it once, then tells what happened. */
public final class InteractTask extends Task {
    private static final int WATCH_TICKS = 12;

    private final String what;
    private final BlockPos pos;
    private final Direction face;
    private final Entity entity;
    private final Item item;
    private final boolean sneak;
    private final Map<Item, Integer> before;
    private BlockState blockBefore;
    private long chatBefore;
    private final PathOptions options;
    private Approach approach;
    private int sneaked;
    private int aiming;
    private int watched = -1;

    private InteractTask(EnderMcp mod, Minecraft mc, String what, BlockPos pos, Direction face, Entity entity, Item item, boolean sneak, PathOptions options) throws ToolException {
        super(mod);
        this.options = options;
        this.what = what;
        this.pos = pos;
        this.face = face;
        this.entity = entity;
        this.item = item;
        this.sneak = sneak;
        this.before = Items.totals(mc.player.getInventory());
        if (item != null && Items.find(mc.player.getInventory(), s -> s.is(item)) < 0 && !mc.player.getOffhandItem().is(item))
            throw new ToolException("You don't carry " + Describe.id(item) + ".");
    }

    public static InteractTask block(EnderMcp mod, Minecraft mc, BlockPos pos, Direction face, Item item, boolean sneak) throws ToolException { return block(mod, mc, pos, face, item, sneak, PathOptions.WALK); }

    static InteractTask block(EnderMcp mod, Minecraft mc, BlockPos pos, Direction face, Item item, boolean sneak, PathOptions options) throws ToolException {
        BlockState state = mc.level.getBlockState(pos);
        if (state.getShape(mc.level, pos).isEmpty())
            throw new ToolException("There is nothing to click at " + pos.toShortString() + " (" + Describe.id(state.getBlock()) + "). To use an item on water or air, use look_at and use_item.");
        return new InteractTask(mod, mc, Describe.id(state.getBlock()) + " at " + pos.toShortString(), pos, face, null, item, sneak, options);
    }

    public static InteractTask entity(EnderMcp mod, Minecraft mc, Entity entity, Item item, boolean sneak) throws ToolException {
        return new InteractTask(mod, mc, Describe.id(entity), null, null, entity, item, sneak, PathOptions.WALK);
    }

    @Override public String label() { return "using " + what; }

    /** Once clicked, any screen that opens is the result. */
    @Override public boolean usesScreen(Screen screen) { return watched >= 0; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (watched >= 0) {
            // A screen needs a moment more until its contents have arrived.
            if (mc.screen != null && watched >= 5) return "opened " + Screens.name(mc.screen);
            return ++watched < WATCH_TICKS ? null : "clicked " + what;
        }
        if (approach == null) approach = pos != null ? Approach.block(mod, p, pos, face, sneak, what, options) : Approach.entity(mod, entity, what, options);
        Vec3 point = approach.tick(mc);
        if (point == null) return null;
        mod.controls().take();
        if (item != null && !p.getMainHandItem().is(item) && !p.getOffhandItem().is(item)) {
            int slot = Items.find(p.getInventory(), s -> s.is(item));
            if (slot < 0) throw new ToolException("no " + Describe.id(item) + " left");
            Items.hold(mc, slot);
        } else if (item == null && !p.getMainHandItem().isEmpty()) {
            // Without an item the click should use the block, not place or use what happens to be in the hand.
            for (int i = 0; i < Inventory.getSelectionSize(); i++) if (p.getInventory().getItem(i).isEmpty()) p.getInventory().selected = i;
        }
        if (sneak) {
            mod.controls().sneak();
            if (sneaked++ < 3) return null;
        }
        boolean aimed = Aim.at(p, point);
        if (!(pos != null ? Aim.isOn(mc, pos, face) : Aim.isOn(mc, entity))) {
            if (aimed && ++aiming > 40) throw new ToolException("can't aim at " + what + ". Something is in the way");
            return null;
        }
        if (pos != null) blockBefore = mc.level.getBlockState(pos);
        chatBefore = mod.chat().lastId();
        Aim.use(mc);
        watched = 0;
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = new JsonObject();
        if (watched < 0) return o;
        if (mc.screen != null) Json.put(o, "open_screen", Screens.name(mc.screen));
        if (pos != null) {
            BlockState now = mc.level.getBlockState(pos);
            Json.put(o, "block_changed", now != blockBefore);
            if (now != blockBefore) {
                Json.put(o, "block", Describe.id(now.getBlock()));
                o.add("properties", Describe.state(now));
            }
        }
        JsonObject gained = CollectTask.gained(before, mc);
        if (gained.size() > 0) o.add("gained", gained);
        messages(o, chatBefore);
        if (o.size() == 1 && pos != null && !o.get("block_changed").getAsBoolean() && item != null && Items.count(mc.player.getInventory(), s -> s.is(item)) >= before.getOrDefault(item, 0) && !mc.player.isCreative())
            Json.put(o, "note", "Nothing seems to have happened. Some blocks react only to a click on a certain side: try face up");
        return o;
    }

    /** What the game said about it, such as "This chest is locked". */
    private void messages(JsonObject o, long since) {
        JsonArray list = new JsonArray();
        for (ChatLog.Entry e : mod.chat().after(since, 5)) if (e.kind() == ChatLog.Kind.SYSTEM) list.add(Json.untrusted(e.text()));
        if (!list.isEmpty()) o.add("messages_untrusted", list);
    }
}
