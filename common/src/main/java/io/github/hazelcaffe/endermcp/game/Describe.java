package io.github.hazelcaffe.endermcp.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
//#if MC >= 1.20.5
import net.minecraft.core.component.DataComponentType;
//#endif
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Set;

/** Turns game objects into compact JSON, always by registry ID. */
public final class Describe {
    //#if MC >= 1.20.5
    /** Told in other ways, or not worth telling. */
    private static final Set<DataComponentType<?>> TOLD = Set.of(DataComponents.DAMAGE, DataComponents.ENCHANTMENTS, DataComponents.CUSTOM_NAME, DataComponents.REPAIR_COST);
    //#endif

    private Describe() {}

    public static String id(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    public static String id(Block block) { return BuiltInRegistries.BLOCK.getKey(block).toString(); }

    public static String id(Entity entity) { return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(); }

    /** ID and count, plus durability, enchantments and a custom name if there are any. */
    public static JsonObject stack(ItemStack stack) {
        JsonObject o = Json.obj("item", id(stack.getItem()), "count", stack.getCount());
        if (stack.isDamageableItem())
            Json.put(o, "durability", (stack.getMaxDamage() - stack.getDamageValue()) + "/" + stack.getMaxDamage());
        var enchantments = stack.getEnchantments();
        if (!enchantments.isEmpty()) {
            JsonArray list = new JsonArray();
            for (var e : enchantments.entrySet())
                list.add(e.getKey().unwrapKey().map(k -> k.location().toString()).orElse("unknown") + " " + e.getIntValue());
            o.add("enchantments", list);
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) Json.put(o, "name_untrusted", Json.untrusted(stack.getHoverName().getString()));
        if (isSpecial(stack)) Json.put(o, "details_untrusted", details(stack));
        return o;
    }

    /** Whether there is more to it than the kind of item, such as the recipe on a pattern or the effect of a potion. */
    private static boolean isSpecial(ItemStack stack) {
        //#if MC >= 1.20.5
        for (var c : stack.getComponentsPatch().entrySet()) if (c.getValue().isPresent() && !TOLD.contains(c.getKey())) return true;
        return false;
        //#else
        //$$ return io.github.hazelcaffe.endermcp.version.OldItems.hasDetails(stack);
        //#endif
    }

    /** The first lines of the tooltip below the name. */
    private static String details(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        try {
            String all = String.join(" / ", stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream()
                    .skip(1).map(l -> l.getString().strip()).filter(l -> !l.isEmpty()).limit(4).toList());
            return all.isEmpty() ? null : Json.untrusted(all.length() > 160 ? all.substring(0, 157) + "..." : all);
        } catch (RuntimeException e) {
            // Another mod's tooltip failed. The item is still there.
            return null;
        }
    }

    /** What the AI needs to pick a target: numeric ID, type, position, and what kind of thing it is. */
    public static JsonObject entity(Entity e, LocalPlayer from) {
        JsonObject o = Json.obj("id", e.getId(), "type", id(e), "position", e.blockPosition(), "distance", e.distanceTo(from));
        if (e instanceof Player p) Json.put(o, "name_untrusted", Json.untrusted(p.getGameProfile().getName()));
        else if (e.hasCustomName()) Json.put(o, "name_untrusted", Json.untrusted(e.getCustomName().getString()));
        if (e instanceof ItemEntity item) o.add("item", stack(item.getItem()));
        if (e instanceof LivingEntity living && !(e instanceof ArmorStand)) {
            Json.put(o, "health", living.getHealth() + "/" + living.getMaxHealth());
            if (living.isBaby()) Json.put(o, "baby", true);
            if (living.isDeadOrDying()) Json.put(o, "dead", true);
        }
        if (e instanceof Enemy) Json.put(o, "hostile", true);
        if (e instanceof TamableAnimal t && t.isTame()) Json.put(o, "tamed", t.isOwnedBy(from) ? "by the player" : "by someone else");
        return o;
    }

    public static boolean isCategory(Entity e, String category) {
        return switch (category) {
            case "hostile" -> e instanceof Enemy;
            case "living" -> e instanceof LivingEntity && !(e instanceof ArmorStand);
            case "player" -> e instanceof Player;
            case "item" -> e instanceof ItemEntity;
            default -> true;
        };
    }

    public static JsonObject state(BlockState state) {
        JsonObject props = new JsonObject();
        for (Property<?> p : state.getProperties()) props.addProperty(p.getName(), value(state, p));
        return props;
    }

    static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
