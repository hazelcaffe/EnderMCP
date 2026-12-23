package io.github.hazelcaffe.endermcp.version;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** What items were before they had components (1.20.5). */
public final class OldItems {
    /** Told in other ways, or not worth telling. */
    private static final Set<String> TOLD = Set.of("Damage", "Enchantments", "RepairCost");

    private OldItems() {}

    public static Map<Holder<Enchantment>, Integer> enchantments(ItemStack stack) {
        Map<Holder<Enchantment>, Integer> out = new LinkedHashMap<>();
        if (stack.isEnchanted()) EnchantmentHelper.getEnchantments(stack).forEach((e, level) -> out.put(BuiltInRegistries.ENCHANTMENT.wrapAsHolder(e), level));
        return out;
    }

    /** Whether there is a tag beyond damage, enchantments, the given name and the repair cost, such as a potion or lore. */
    public static boolean hasDetails(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) return false;
        for (String key : tag.getAllKeys()) {
            if (key.equals("display")) {
                if (!Set.of("Name").containsAll(tag.getCompound(key).getAllKeys())) return true;
            } else if (!TOLD.contains(key)) return true;
        }
        return false;
    }

    /** The points it adds, not the factor that it is stored as. */
    public static float saturation(FoodProperties food) { return food.getNutrition() * food.getSaturationModifier() * 2; }
}
