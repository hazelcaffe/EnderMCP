package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.helpers.InventoryAction;
import appeng.menu.me.common.MEStorageMenu;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Clicks;
import io.github.hazelcaffe.endermcp.game.Ids.Matcher;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Puts items from the inventory into an ME network. */
final class PutTask extends TerminalTask {
    private static final int PATIENCE = 20;

    private final Matcher<ItemStack> match;
    private final int max;
    private int before = -1;
    private int have;
    private int waited = -1;
    private int singles;
    private Slot source;

    /** @param max how many, or everything that fits the description */
    PutTask(EnderMcp mod, BlockPos terminal, Matcher<ItemStack> match, int max) {
        super(mod, terminal, false);
        this.match = match;
        this.max = max;
    }

    @Override public String label() { return "putting " + match.label() + " into the ME network"; }

    @Override public JsonObject progress(Minecraft mc) { return Json.obj("stored", before < 0 ? 0 : before - have); }

    private int count(MEStorageMenu menu) {
        int n = match.test(menu.getCarried()) ? menu.getCarried().getCount() : 0;
        for (Slot s : Clicks.playerSlots(menu)) if (match.test(s.getItem())) n += s.getItem().getCount();
        return n;
    }

    @Override
    protected String inTerminal(Minecraft mc, MEStorageMenu menu) throws ToolException {
        int now = count(menu);
        if (before < 0) {
            if (!menu.getCarried().isEmpty()) throw new ToolException("the mouse cursor holds an item. Put it down with click_slot first");
            if (now == 0) throw new ToolException("the inventory has no " + match.label());
            before = have = now;
        }
        if (now != have) {
            have = now;
            waited = -1;
        }
        int left = Math.min(max, before) - (before - have);
        if (singles > 0) {
            for (int i = 0; i < 6 && singles > 0; i++, singles--) menu.handleInteraction(-1, InventoryAction.SPLIT_OR_PLACE_SINGLE);
            waited = 0;
            return null;
        }
        if (waited >= 0 && left > 0) {
            if (++waited < PATIENCE) return null;
            throw new ToolException("stored only " + (before - have) + "/" + Math.min(max, before) + ". The network's cells are full or don't accept it, or the network has no power");
        }
        if (left <= 0) {
            if (source != null && !menu.getCarried().isEmpty()) {
                new Clicks(menu).left(source.index).tick(mc);
                source = null;
                return null;
            }
            return "stored " + (before - have) + " " + match.label();
        }
        for (Slot s : Clicks.playerSlots(menu)) {
            if (!s.hasItem() || !match.test(s.getItem())) continue;
            waited = 0;
            if (s.getItem().getCount() <= left) new Clicks(menu).quick(s.index).tick(mc);
            else {
                new Clicks(menu).left(s.index).tick(mc);
                source = s;
                singles = left;
            }
            return null;
        }
        throw new ToolException("stored only " + (before - have) + "/" + Math.min(max, before));
    }

    @Override
    public void end(Minecraft mc) {
        if (mc.player != null && source != null && mc.player.containerMenu instanceof MEStorageMenu menu && !menu.getCarried().isEmpty()) {
            try {
                new Clicks(menu).left(source.index).tick(mc);
            } catch (ToolException e) {
                EnderMcp.LOG.debug("Could not put the carried item back", e);
            }
        }
        super.end(mc);
    }
}
