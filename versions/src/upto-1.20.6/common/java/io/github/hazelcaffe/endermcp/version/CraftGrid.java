package io.github.hazelcaffe.endermcp.version;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Before 1.21 a recipe was matched against a whole crafting grid. */
public final class CraftGrid {
    private CraftGrid() {}

    /** A crafting grid that belongs to no screen, for asking whether a recipe matches. */
    public static CraftingContainer of(int width, int height, List<ItemStack> items) {
        AbstractContainerMenu nobody = new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return false; }
        };
        NonNullList<ItemStack> cells = NonNullList.withSize(width * height, ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) cells.set(i, items.get(i));
        return new TransientCraftingContainer(nobody, width, height, cells);
    }
}
