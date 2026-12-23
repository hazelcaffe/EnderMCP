package io.github.hazelcaffe.mcmcp.version;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.LinkedHashMap;
import java.util.Map;

/** What items were before they had components (1.20.5). */
public final class OldItems {
    private OldItems() {}

    public static Map<Holder<Enchantment>, Integer> enchantments(ItemStack stack) {
        Map<Holder<Enchantment>, Integer> out = new LinkedHashMap<>();
        if (stack.isEnchanted()) EnchantmentHelper.getEnchantments(stack).forEach((e, level) -> out.put(BuiltInRegistries.ENCHANTMENT.wrapAsHolder(e), level));
        return out;
    }

    /** The points it adds, not the factor that it is stored as. */
    public static float saturation(FoodProperties food) { return food.getNutrition() * food.getSaturationModifier() * 2; }
}
