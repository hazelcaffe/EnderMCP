package io.github.hazelcaffe.endermcp.version;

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

    //#if MC >= 26.4
    //$$ /** A fluid only names its bucket. Air if it has none. */
    //$$ public static Item bucket(net.minecraft.world.level.material.Fluid fluid) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(fluid.getBucket()); }
    //#endif

    /** Whether eating it does more than fill the hunger bar. */
    public static boolean hasSideEffects(ItemStack food) {
        Consumable eaten = food.get(DataComponents.CONSUMABLE);
        return eaten != null && !eaten.onConsumeEffects().isEmpty();
    }

    //#if MC >= 26.3
    //$$ public static boolean isFuel(ItemStack stack) { return stack.has(DataComponents.COOKING_FUEL); }
    //$$ /** The client knows only the name of the burn time, whose number is in the server's data. These are Minecraft's own. */
    //$$ public static int burnTicks(ItemStack stack) {
    //$$     var fuel = stack.get(DataComponents.COOKING_FUEL);
    //$$     if (fuel == null) return 0;
    //$$     if (!(fuel.burnTime() instanceof net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt.Reference r)) return 200;
    //$$     return switch (r.key().identifier().toString()) {
    //$$         case "minecraft:cooking/time_lava_bucket" -> 20000;
    //$$         case "minecraft:cooking/time_coal_block" -> 16000;
    //$$         case "minecraft:cooking/time_dried_kelp_block" -> 4001;
    //$$         case "minecraft:cooking/time_blaze_rod" -> 2400;
    //$$         case "minecraft:cooking/time_coal" -> 1600;
    //$$         case "minecraft:cooking/time_boats" -> 1200;
    //$$         case "minecraft:cooking/time_hanging_signs" -> 800;
    //$$         default -> 200;
    //$$     };
    //$$ }
    //#else
    // Every caller runs on the client thread in a world, and the fuels belong to the world now.
    public static boolean isFuel(ItemStack stack) { return Minecraft.getInstance().level.fuelValues().isFuel(stack); }
    public static int burnTicks(ItemStack stack) { return Minecraft.getInstance().level.fuelValues().burnDuration(stack); }
    //#endif
}
