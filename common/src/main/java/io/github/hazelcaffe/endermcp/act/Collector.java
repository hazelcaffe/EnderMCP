package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.path.Goal;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Walks over dropped items until none that match are left in reach. */
public final class Collector {
    private static final int MAX_TICKS_PER_ITEM = 20 * 30;
    private static final int PICKUP_TICKS = 25;

    private final EnderMcp mod;
    private final Predicate<ItemEntity> match;
    private final PathOptions options;
    private final Set<Integer> givenUp = new HashSet<>();
    private Navigator navigator;
    private ItemEntity target;
    private boolean exact;
    private int ticks;
    private int near;
    private boolean noRoom;

    public Collector(EnderMcp mod, Predicate<ItemEntity> match, PathOptions options) {
        this.mod = mod;
        this.match = match;
        this.options = options;
    }

    /** Whether something was left behind because the inventory has no room for it. */
    public boolean ranOutOfRoom() { return noRoom; }

    /** How many items couldn't be reached. */
    public int unreachable() { return givenUp.size(); }

    private List<ItemEntity> candidates(Minecraft mc) {
        List<ItemEntity> out = new ArrayList<>();
        noRoom = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ItemEntity item) || !item.isAlive() || givenUp.contains(e.getId()) || !match.test(item)) continue;
            if (Items.hasRoomFor(mc.player.getInventory(), item.getItem())) out.add(item);
            else noRoom = true;
        }
        LocalPlayer p = mc.player;
        out.sort(Comparator.comparingDouble(p::distanceToSqr));
        return out;
    }

    public boolean hasWork(Minecraft mc) { return !candidates(mc).isEmpty(); }

    /** Returns true when nothing is left to pick up. */
    public boolean tick(Minecraft mc) {
        if (target != null && (!target.isAlive() || !Items.hasRoomFor(mc.player.getInventory(), target.getItem()))) target = null;
        if (target == null) {
            List<ItemEntity> items = candidates(mc);
            if (items.isEmpty()) return true;
            target = items.getFirst();
            ticks = near = 0;
            exact = false;
            navigator = new Navigator(mod, Goal.near(target.blockPosition(), 1), options);
        }
        if (++ticks > MAX_TICKS_PER_ITEM) return giveUp();
        if (navigator != null) {
            try {
                if (navigator.tick(mc)) navigator = null;
            } catch (ToolException e) {
                return giveUp();
            }
            return false;
        }
        // Close enough for the item to jump over, but new drops can't be picked up for half a second.
        if (++near <= PICKUP_TICKS) return false;
        if (exact) return giveUp();
        exact = true;
        near = 0;
        navigator = new Navigator(mod, Goal.near(target.blockPosition(), 0), options);
        return false;
    }

    private boolean giveUp() {
        givenUp.add(target.getId());
        target = null;
        navigator = null;
        return false;
    }
}
