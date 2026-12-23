package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/** Clicks waiting to be made in one container. Only a few are made per tick, as a server may treat more as a flood. */
public final class Clicks {
    private static final int PER_TICK = 6;

    private record Click(int slot, int button, ClickType type) {}

    private final AbstractContainerMenu menu;
    private final Deque<Click> queue = new ArrayDeque<>();

    public Clicks(AbstractContainerMenu menu) { this.menu = menu; }

    public Clicks left(int slot) { return add(slot, 0, ClickType.PICKUP); }

    public Clicks right(int slot) { return add(slot, 1, ClickType.PICKUP); }

    /** Shift-click. */
    public Clicks quick(int slot) { return add(slot, 0, ClickType.QUICK_MOVE); }

    public Clicks add(int slot, int button, ClickType type) {
        queue.add(new Click(slot, button, type));
        return this;
    }

    /** Makes the next few clicks. Returns true when none are left. */
    public boolean tick(Minecraft mc) throws ToolException {
        if (queue.isEmpty()) return true;
        if (mc.player.containerMenu != menu) throw new ToolException("the container was closed too early");
        for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) {
            Click c = queue.removeFirst();
            mc.gameMode.handleInventoryMouseClick(menu.containerId, c.slot, c.button, c.type, mc.player);
        }
        return queue.isEmpty();
    }

    /** For tests: slot and button of each waiting click. */
    void forEachQueued(java.util.function.BiConsumer<Integer, Integer> action) { queue.forEach(c -> action.accept(c.slot, c.button)); }

    /** Whether a slot belongs to the player's main inventory or hotbar, not to armor or the off hand. */
    public static boolean isPlayerSlot(Slot s) { return s.container instanceof Inventory && s.getContainerSlot() < Inventory.INVENTORY_SIZE; }

    public static List<Slot> playerSlots(AbstractContainerMenu menu) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) if (isPlayerSlot(s)) out.add(s);
        return out;
    }

    /**
     * Queues the clicks that put the same number of items into every target slot: picks a stack up, drops what is needed
     * and puts the rest back. All matching stacks must hold the same item. Returns how many items were missing.
     */
    public int spread(List<Slot> sources, Predicate<ItemStack> match, List<Integer> targets, int each) {
        int[] need = new int[targets.size()];
        java.util.Arrays.fill(need, each);
        int t = 0;
        for (Slot source : sources) {
            if (t >= need.length || each == 0) break;
            if (!source.hasItem() || !match.test(source.getItem())) continue;
            int carried = source.getItem().getCount();
            left(source.index);
            while (carried > 0 && t < need.length) {
                int slot = targets.get(t);
                if (carried <= need[t]) {
                    left(slot);
                    need[t] -= carried;
                    carried = 0;
                } else {
                    for (int i = 0; i < need[t]; i++) right(slot);
                    carried -= need[t];
                    need[t] = 0;
                }
                if (need[t] == 0) t++;
            }
            if (carried > 0) left(source.index);
        }
        int missing = 0;
        for (int n : need) missing += n;
        return missing;
    }
}
