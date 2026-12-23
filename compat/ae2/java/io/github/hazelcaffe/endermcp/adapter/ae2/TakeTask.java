package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.stacks.AEItemKey;
import appeng.helpers.InventoryAction;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Clicks;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Ids.Matcher;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Takes an exact number of items out of an ME network: whole stacks by shift-click, the rest one by one. */
final class TakeTask extends TerminalTask {
    private static final int PATIENCE = 20;

    private final Matcher<ItemStack> match;
    private final int wanted;
    private int before = -1;
    private int have;
    private int waited = -1;
    private int singles;

    TakeTask(EnderMcp mod, BlockPos terminal, Matcher<ItemStack> match, int wanted) {
        super(mod, terminal, false);
        this.match = match;
        this.wanted = wanted;
    }

    @Override public String label() { return "taking " + wanted + " " + match.label() + " from the ME network"; }

    @Override public JsonObject progress(Minecraft mc) { return Json.obj("taken", before < 0 ? 0 : have - before, "wanted", wanted); }

    @Override
    protected String inTerminal(Minecraft mc, MEStorageMenu menu) throws ToolException {
        int now = Items.count(mc.player.getInventory(), match);
        ItemStack carried = menu.getCarried();
        if (before < 0) {
            if (!carried.isEmpty()) throw new ToolException("the mouse cursor holds an item. Put it down with click_slot first");
            List<GridInventoryEntry> all = items(menu);
            long stored = all.stream().mapToLong(GridInventoryEntry::getStoredAmount).sum();
            if (stored < wanted)
                throw new ToolException("the network holds only " + stored + " " + match.label() + "." + (all.stream().anyMatch(GridInventoryEntry::isCraftable) ? " It can craft more: use ae2_craft" : " It has no pattern to craft more"));
            before = have = now;
        }
        if (now != have) {
            have = now;
            waited = -1;
        }
        int left = wanted - (have - before) - carried.getCount();
        if (singles > 0) {
            for (int i = 0; i < 6 && singles > 0; i++, singles--) click(menu, carried, InventoryAction.PICKUP_SINGLE);
            waited = 0;
            return null;
        }
        if (waited >= 0 && left > 0) {
            if (++waited < PATIENCE) return null;
            throw new ToolException("took only " + (have - before) + "/" + wanted + ". " + (Items.hasRoomFor(mc.player.getInventory(), items(menu).isEmpty() ? carried : ((AEItemKey) items(menu).getFirst().getWhat()).toStack())
                    ? "The network may be out of power" : "The inventory is full"));
        }
        if (!carried.isEmpty()) {
            if (left > 0) return null;
            putDown(mc, menu, carried);
            return null;
        }
        if (left <= 0) return "took " + (have - before) + " " + match.label();
        List<GridInventoryEntry> all = items(menu);
        if (all.isEmpty()) throw new ToolException("took only " + (have - before) + "/" + wanted + ". No more is stored");
        AEItemKey key = (AEItemKey) all.getFirst().getWhat();
        waited = 0;
        if (left >= Math.min(key.getMaxStackSize(), all.getFirst().getStoredAmount())) menu.handleInteraction(all.getFirst().getSerial(), InventoryAction.SHIFT_CLICK);
        else singles = left;
        return null;
    }

    private List<GridInventoryEntry> items(MEStorageMenu menu) {
        return entries(menu, k -> k instanceof AEItemKey i && match.test(i.getReadOnlyStack())).stream().filter(e -> e.getStoredAmount() > 0 || e.isCraftable()).toList();
    }

    private void click(MEStorageMenu menu, ItemStack carried, InventoryAction action) {
        for (GridInventoryEntry e : items(menu)) {
            if (!carried.isEmpty() && !((AEItemKey) e.getWhat()).matches(carried)) continue;
            menu.handleInteraction(e.getSerial(), action);
            return;
        }
    }

    private void putDown(Minecraft mc, MEStorageMenu menu, ItemStack carried) throws ToolException {
        Slot empty = null;
        for (Slot s : Clicks.playerSlots(menu)) {
            if (!s.hasItem()) empty = empty == null ? s : empty;
            else if (ItemStack.isSameItemSameComponents(s.getItem(), carried) && s.getItem().getCount() + carried.getCount() <= carried.getMaxStackSize()) {
                new Clicks(menu).left(s.index).tick(mc);
                return;
            }
        }
        if (empty == null) throw new ToolException("took only " + (have - before) + "/" + wanted + ". The inventory is full");
        new Clicks(menu).left(empty.index).tick(mc);
    }

    /** What is on the cursor goes back into the network. */
    @Override
    public void end(Minecraft mc) {
        if (mc.player != null && mc.player.containerMenu instanceof MEStorageMenu menu && before >= 0 && !menu.getCarried().isEmpty()) menu.handleInteraction(-1, InventoryAction.PICKUP_OR_SET_DOWN);
        super.end(mc);
    }
}
