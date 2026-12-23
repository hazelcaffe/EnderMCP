package io.github.hazelcaffe.endermcp.adapter.create;

import com.google.gson.JsonObject;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsPacket;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Goes to a machine and sets one of its boxes: a filter by clicking with the item, a value as its own dial does. */
final class BoxTask extends Task {
    private static final int CONFIRM_TICKS = 30;

    private final BlockPos pos;
    private final int index;
    private final Direction side;
    private final String what;
    /** What a filter gets: an item, or null to clear it. */
    private final Item item;
    private final ValueSettings value;
    private Approach approach;
    private int waited = -1;
    private int clicks;

    /** @param index which box of the block, @param value null for a filter */
    BoxTask(EnderMcp mod, Minecraft mc, BlockPos pos, int index, Item item, ValueSettings value) throws ToolException {
        super(mod);
        this.pos = pos;
        this.index = index;
        this.item = item;
        this.value = value;
        this.side = box(mc).side();
        this.what = Describe.id(mc.level.getBlockState(pos).getBlock()) + " at " + pos.toShortString();
        if (item != null && Items.find(mc.player.getInventory(), s -> s.is(item)) < 0) throw new ToolException("You don't carry " + Describe.id(item) + ". Setting a filter doesn't use the item up, but you need one in the inventory.");
    }

    @Override public String label() { return "setting " + what; }

    /** Looked up again every time, as the block may have changed. */
    private Boxes.Box box(Minecraft mc) throws ToolException {
        if (mc.level.getBlockEntity(pos) instanceof SmartBlockEntity be) {
            var boxes = Boxes.of(be);
            if (index < boxes.size()) return boxes.get(index);
        }
        throw new ToolException("the block at " + pos.toShortString() + " has changed");
    }

    private boolean isSet(Boxes.Box box) {
        if (value != null) return box.behaviour().getValueSettings().equals(value);
        ItemStack now = box.filter().getFilter(side == null ? Direction.UP : side);
        return item == null ? now.isEmpty() : now.is(item);
    }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        Boxes.Box box = box(mc);
        mod.controls().take();
        if (waited >= 0) {
            if (isSet(box)) return value != null ? "set" : item == null ? "cleared the filter" : "set the filter to " + Describe.id(item);
            if (++waited < CONFIRM_TICKS) return null;
            if (value != null) return "sent the new value, but the machine shows " + CreateAdapter.format(box, box.behaviour().getValueSettings()) + ". It may limit it";
            if (clicks >= 3) throw new ToolException("the machine did not take " + (item == null ? "it" : Describe.id(item)) + " as its filter");
            waited = -1;
        }
        if (value == null && isSet(box)) return "the filter was set like this already";
        if (approach == null) {
            approach = Approach.spot(mod, what, q -> Boxes.visible(q, q.getEyePosition(), pos, box, q.blockInteractionRange() - 0.1),
                    Approach.seeing(p, pos, eye -> Boxes.visible(p, eye, pos, box, p.blockInteractionRange() - 0.5) != null), PathOptions.WALK);
        }
        Vec3 point = approach.tick(mc);
        if (point == null) return null;
        if (value == null && !hold(mc, p)) return null;
        if (!Aim.at(p, point) || !Boxes.isOn(mc, pos, box)) return null;
        if (value != null) CatnipServices.NETWORK.sendToServer(new ValueSettingsPacket(pos, value.row(), value.value(), null, null, Direction.UP, false, box.behaviour().netId()));
        else Aim.use(mc);
        clicks++;
        waited = 0;
        return null;
    }

    private boolean hold(Minecraft mc, LocalPlayer p) throws ToolException {
        ItemStack held = p.getMainHandItem();
        if (item == null ? held.isEmpty() : held.is(item)) return true;
        int slot = item == null ? emptySlot(p) : Items.find(p.getInventory(), s -> s.is(item));
        if (slot < 0) throw new ToolException(item == null ? "clearing a filter needs an empty hand, and the hotbar is full. Put something away first" : "no " + Describe.id(item) + " left");
        if (item == null) p.getInventory().selected = slot;
        else Items.hold(mc, slot);
        return false;
    }

    private static int emptySlot(LocalPlayer p) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).isEmpty()) return i;
        return -1;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        try {
            return CreateAdapter.settings(mc, box(mc), index);
        } catch (ToolException e) {
            return new JsonObject();
        }
    }
}
