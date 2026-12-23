package io.github.hazelcaffe.mcmcp.version;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;

/** Facts about items that moved in 1.21.2. */
public final class ItemInfo {
    private ItemInfo() {}

    public static Component name(Item item) { return item.getName(item.getDefaultInstance()); }
    public static Component name(EntityType<?> type) { return type.getDescription(); }

    /** Whether eating it does more than fill the hunger bar. */
    public static boolean hasSideEffects(ItemStack food) {
        Consumable eaten = food.get(DataComponents.CONSUMABLE);
        return eaten != null && !eaten.onConsumeEffects().isEmpty();
    }

    // Every caller runs on the client thread in a world, and the fuels belong to the world now.
    public static boolean isFuel(ItemStack stack) { return Minecraft.getInstance().level.fuelValues().isFuel(stack); }
    public static int burnTicks(ItemStack stack) { return Minecraft.getInstance().level.fuelValues().burnDuration(stack); }
}
