package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.path.Cell;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Finds and moves things in the player's inventory, with the same clicks a player makes. */
public final class Items {
    public static final int OFFHAND = Inventory.SLOT_OFFHAND;

    private Items() {}

    /** The first matching slot, hotbar first, or -1. */
    public static int find(Inventory inv, Predicate<ItemStack> match) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) if (!inv.getItem(i).isEmpty() && match.test(inv.getItem(i))) return i;
        return -1;
    }

    public static int count(Inventory inv, Predicate<ItemStack> match) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (!inv.getItem(i).isEmpty() && match.test(inv.getItem(i))) n += inv.getItem(i).getCount();
        return n;
    }

    /** Puts the item of a hotbar or inventory slot in the main hand. */
    public static void hold(Minecraft mc, int slot) throws ToolException {
        Inventory inv = mc.player.getInventory();
        if (slot >= Inventory.getSelectionSize()) {
            requireNoContainer(mc);
            int hotbar = inv.getSuitableHotbarSlot();
            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, slot, hotbar, ClickType.SWAP, mc.player);
            slot = hotbar;
        }
        inv.selected = slot;
    }

    /** Inventory clicks go to the open menu, so the player's own one must be it. */
    public static void requireNoContainer(Minecraft mc) throws ToolException {
        if (mc.player.containerMenu != mc.player.inventoryMenu) throw new ToolException("A container is open. Call close_screen first.");
        if (!mc.player.inventoryMenu.getCarried().isEmpty())
            throw new ToolException("The mouse cursor holds " + Describe.id(mc.player.inventoryMenu.getCarried().getItem()) + ". Put it down with click_slot first.");
    }

    /** How many ticks breaking a block takes with a certain item, without looking at status effects. */
    private static float ticks(ItemStack stack, BlockState state) {
        float hardness = state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (hardness < 0) return Cell.NEVER;
        if (hardness == 0) return 1;
        boolean drops = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
        return (float) Math.ceil(hardness * (drops ? 30 : 100) / Math.max(1, stack.getDestroySpeed(state)));
    }

    /** The slot of the best tool for a block, or -1 if an empty hand is as good. Never picks an enchanted tool that is about to break. */
    public static int bestTool(LocalPlayer player, BlockState state) {
        Inventory inv = player.getInventory();
        int best = -1;
        float time = ticks(ItemStack.EMPTY, state);
        boolean drops = !state.requiresCorrectToolForDrops();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty() || isNearlyBroken(s)) continue;
            boolean d = !state.requiresCorrectToolForDrops() || s.isCorrectToolForDrops(state);
            float t = ticks(s, state);
            if (d && !drops || d == drops && t < time - 0.01f) {
                best = i;
                time = t;
                drops = d;
            }
        }
        return best;
    }

    private static boolean isNearlyBroken(ItemStack s) {
        return s.isDamageableItem() && s.isEnchanted() && s.getMaxDamage() - s.getDamageValue() <= 5;
    }

    public static float digTicks(LocalPlayer player, BlockState state) {
        int slot = bestTool(player, state);
        return ticks(slot < 0 ? ItemStack.EMPTY : player.getInventory().getItem(slot), state);
    }

    /** Whether breaking the block with something the player carries gives its drops. */
    public static boolean canHarvest(LocalPlayer player, BlockState state) {
        if (state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 0) return false;
        if (!state.requiresCorrectToolForDrops() || player.getAbilities().instabuild) return true;
        return find(player.getInventory(), s -> !isNearlyBroken(s) && s.isCorrectToolForDrops(state)) >= 0;
    }

    public static boolean hasRoomFor(Inventory inv, ItemStack stack) {
        return inv.getFreeSlot() >= 0 || inv.getSlotWithRemainingSpace(stack) >= 0;
    }

    /** Everything carried, by item. Used to tell what a task gained. */
    public static Map<Item, Integer> totals(Inventory inv) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) if (!inv.getItem(i).isEmpty()) out.merge(inv.getItem(i).getItem(), inv.getItem(i).getCount(), Integer::sum);
        return out;
    }

    /** What there is more of now than before, by ID. */
    public static Map<String, Integer> gained(Map<Item, Integer> before, Inventory inv) {
        Map<String, Integer> out = new LinkedHashMap<>();
        totals(inv).forEach((item, n) -> {
            int more = n - before.getOrDefault(item, 0);
            if (more > 0) out.put(Describe.id(item), more);
        });
        return out;
    }
}
