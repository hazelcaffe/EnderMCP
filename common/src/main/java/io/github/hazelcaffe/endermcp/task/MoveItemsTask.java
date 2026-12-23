package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Clicks;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Moves an exact number of items between the player and the open container: whole stacks by shift-click, the rest one by one. */
public final class MoveItemsTask extends Task {
    private static final int SETTLE_TICKS = 5;
    private static final int MAX_ROUNDS = 45;

    private final AbstractContainerMenu menu;
    private final String what;
    private final Predicate<ItemStack> match;
    private final Integer fromSlot;
    private final Integer toSlot;
    private final boolean toPlayer;
    private final int wanted;
    private final int before;
    private Clicks clicks;
    private int settle;
    private int rounds;
    private boolean shiftClicks = true;
    private int movedLastRound;

    public MoveItemsTask(EnderMcp mod, AbstractContainerMenu menu, String what, Predicate<ItemStack> match, Integer fromSlot, Integer toSlot, boolean toPlayer, int count) throws ToolException {
        super(mod);
        this.menu = menu;
        this.what = what;
        this.match = match;
        this.fromSlot = fromSlot;
        this.toSlot = toSlot;
        this.toPlayer = toPlayer;
        this.before = count(sources());
        if (before == 0) throw new ToolException("There is no " + what + " " + (toPlayer ? "in the container" : "in the player's inventory") + ". read_screen lists what is there.");
        if (!menu.getCarried().isEmpty()) throw new ToolException("The mouse cursor holds an item. Put it down with click_slot first.");
        this.wanted = Math.min(count, before);
    }

    private List<Slot> sources() {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) {
            if (fromSlot != null ? s.index != fromSlot : Clicks.isPlayerSlot(s) == toPlayer) continue;
            if (toSlot != null && s.index == toSlot || !s.isActive() || s instanceof ResultSlot && fromSlot == null) continue;
            if (s.hasItem() && match.test(s.getItem()) && s.mayPickup(mc().player)) out.add(s);
        }
        return out;
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static int count(List<Slot> slots) { return slots.stream().mapToInt(s -> s.getItem().getCount()).sum(); }

    private int moved() { return Math.max(0, before - count(sources())); }

    @Override public String label() { return "moving " + wanted + " " + what; }

    @Override public boolean usesScreen(Screen screen) { return screen instanceof AbstractContainerScreen<?> s && s.getMenu() == menu; }

    @Override public JsonObject progress(Minecraft mc) { return Json.obj("moved", mc.player.containerMenu == menu ? moved() : null, "wanted", wanted); }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (mc.player.containerMenu != menu) throw new ToolException("the container was closed");
        if (clicks != null) {
            if (!clicks.tick(mc)) return null;
            clicks = null;
            settle = SETTLE_TICKS;
        }
        // The server may correct what the client expected.
        if (settle > 0) {
            settle--;
            return null;
        }
        int moved = moved(), left = wanted - moved;
        if (left <= 0) return "moved " + moved;
        if (rounds > 0 && moved == movedLastRound) {
            // Some containers ignore shift-clicks. Place by hand there.
            if (!shiftClicks) throw new ToolException("moved only " + moved + "/" + wanted + ". The " + (toPlayer ? "inventory" : "container") + " is full or doesn't accept " + what);
            shiftClicks = false;
        }
        if (++rounds > MAX_ROUNDS) throw new ToolException("moved only " + moved + "/" + wanted);
        movedLastRound = moved;
        clicks = new Clicks(menu);
        if (toSlot != null) {
            Slot to = menu.getSlot(toSlot);
            List<Slot> sources = sources();
            if (sources.isEmpty()) throw new ToolException("moved only " + moved + "/" + wanted);
            place(sources, List.of(to), left);
            return null;
        }
        List<Slot> rest = new ArrayList<>();
        for (Slot s : sources()) {
            int n = s.getItem().getCount();
            if (shiftClicks && n <= left) {
                clicks.quick(s.index);
                left -= n;
            } else rest.add(s);
        }
        // A part of a stack is all that is left to move.
        if (left > 0 && !rest.isEmpty()) {
            List<Slot> targets = new ArrayList<>();
            for (Slot s : menu.slots) if (Clicks.isPlayerSlot(s) == toPlayer && s.isActive() && !(s instanceof ResultSlot)) targets.add(s);
            place(rest, targets, left);
        }
        return null;
    }

    /** Queues clicks that fill the targets one after the other, stacks that aren't full first. */
    private void place(List<Slot> sources, List<Slot> targets, int left) {
        for (Slot source : sources) {
            if (left <= 0) return;
            ItemStack stack = source.getItem();
            int carried = Math.min(left, stack.getCount()), kept = stack.getCount() - carried;
            List<int[]> drops = new ArrayList<>();
            for (int pass = 0; pass < 2; pass++)
                for (Slot t : targets) {
                    if (carried == 0 || t.index == source.index || !t.mayPlace(stack) || t.hasItem() == (pass == 1)) continue;
                    if (t.hasItem() && !ItemStack.isSameItemSameComponents(t.getItem(), stack)) continue;
                    int room = Math.min(t.getMaxStackSize(stack), stack.getMaxStackSize()) - t.getItem().getCount();
                    int n = Math.min(room, carried);
                    if (n <= 0) continue;
                    drops.add(new int[]{t.index, n});
                    carried -= n;
                }
            if (drops.isEmpty()) continue;
            clicks.left(source.index);
            boolean restStays = kept + carried > 0;
            for (int i = 0; i < drops.size(); i++) {
                int slot = drops.get(i)[0], n = drops.get(i)[1];
                left -= n;
                if (!restStays && i == drops.size() - 1) clicks.left(slot);
                else for (int k = 0; k < n; k++) clicks.right(slot);
            }
            if (restStays) clicks.left(source.index);
            // The targets have changed, so look again in the next round.
            return;
        }
    }

    /** Puts the item on the cursor back, if the task was stopped while carrying it. */
    @Override
    public void end(Minecraft mc) {
        if (mc.player == null || mc.player.containerMenu != menu || menu.getCarried().isEmpty() || clicks == null) return;
        for (Slot s : menu.slots)
            if (Clicks.isPlayerSlot(s) && !s.hasItem()) {
                try {
                    new Clicks(menu).left(s.index).tick(mc);
                } catch (ToolException e) {
                    EnderMcp.LOG.debug("Could not put the carried item back", e);
                }
                return;
            }
    }
}
