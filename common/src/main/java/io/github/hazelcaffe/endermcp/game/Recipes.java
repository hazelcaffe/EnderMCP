package io.github.hazelcaffe.endermcp.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads recipes of any type, also from mods this mod knows nothing about. What a recipe doesn't tell through
 * Minecraft's own methods is read from its data form, the same JSON a data pack would contain.
 */
public final class Recipes {
    private static final int MAX_DATA = 1500;

    private Recipes() {}

    public static ItemStack output(Recipe<?> recipe, HolderLookup.Provider registries) {
        try {
            ItemStack out = recipe.getResultItem(registries);
            return out == null ? ItemStack.EMPTY : out;
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }

    /** Ingredients that aren't empty. */
    public static List<Ingredient> inputs(Recipe<?> recipe) {
        List<Ingredient> out = new ArrayList<>();
        try {
            for (Ingredient i : recipe.getIngredients()) if (i != null && !i.isEmpty()) out.add(i);
        } catch (Throwable t) {
            // A broken recipe from another mod. Its data form may still be readable.
        }
        return out;
    }

    public static boolean accepts(Ingredient ingredient, Item item) {
        try {
            for (ItemStack s : ingredient.getItems()) if (s.is(item)) return true;
        } catch (Throwable t) {
            return false;
        }
        return false;
    }

    /** The recipe as data pack JSON, or null if it can't be written. */
    public static JsonElement data(Recipe<?> recipe, HolderLookup.Provider registries) {
        try {
            return Recipe.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), recipe).result().orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Whether an ID stands among the results of a recipe in its data form, or else among what it needs. */
    public static boolean mentions(JsonElement data, String id, boolean asResult) { return mentions(data, id, asResult, false); }

    private static boolean mentions(JsonElement e, String id, boolean wanted, boolean result) {
        if (e.isJsonPrimitive()) return wanted == result && e.getAsJsonPrimitive().isString() && e.getAsString().equals(id);
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) if (mentions(x, id, wanted, result)) return true;
        } else if (e.isJsonObject()) {
            for (var x : e.getAsJsonObject().entrySet())
                if (!x.getKey().equals("type") && mentions(x.getValue(), id, wanted, result || x.getKey().contains("result") || x.getKey().contains("output"))) return true;
        }
        return false;
    }

    /**
     * Tags by the exact set of items they hold. Servers send ingredients as plain item lists, so this is the only way to
     * say "any planks" again instead of listing them all.
     */
    public static Map<Set<Item>, String> tagsByContent() {
        Map<Set<Item>, String> out = new HashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> {
            Set<Item> items = new HashSet<>();
            pair.getSecond().forEach(h -> items.add(h.value()));
            if (items.size() > 1) out.merge(items, "#" + pair.getFirst().location(), (a, b) -> rank(a).compareTo(rank(b)) <= 0 ? a : b);
        });
        return out;
    }

    private static String rank(String tag) {
        return (tag.startsWith("#minecraft:") ? "0" : tag.startsWith("#c:") ? "1" : "2") + String.format("%03d", tag.length()) + tag;
    }

    /** A tag, an ID, or a list of alternatives. */
    public static String describe(Ingredient ingredient, Map<Set<Item>, String> tags) {
        Set<Item> items = new LinkedHashSet<>();
        for (ItemStack s : ingredient.getItems()) items.add(s.getItem());
        if (items.isEmpty()) return "unknown";
        if (tags.containsKey(items)) return tags.get(items);
        List<String> ids = items.stream().map(Describe::id).toList();
        return ids.size() <= 6 ? String.join(" or ", ids) : String.join(" or ", ids.subList(0, 6)) + " or " + (ids.size() - 6) + " more";
    }

    public static String type(Recipe<?> recipe) {
        var key = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        return key == null ? recipe.getType().toString() : key.toString();
    }

    public static JsonObject describe(Minecraft mc, RecipeHolder<?> holder, StackedContents carried, Map<Set<Item>, String> tags) {
        Recipe<?> recipe = holder.value();
        HolderLookup.Provider registries = mc.level.registryAccess();
        JsonObject o = Json.obj("recipe_id", holder.id().toString(), "type", type(recipe));
        ItemStack out = output(recipe, registries);
        List<Ingredient> inputs = inputs(recipe);
        if (!out.isEmpty()) o.add("output", Describe.stack(out));
        if (!inputs.isEmpty()) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Ingredient i : inputs) counts.merge(describe(i, tags), 1, Integer::sum);
            JsonArray list = new JsonArray();
            counts.forEach((name, n) -> list.add(n + "x " + name));
            o.add("inputs", list);
        }
        try {
            if (recipe instanceof CraftingRecipe crafting && !recipe.isSpecial()) {
                if (recipe instanceof ShapedRecipe shaped) Json.put(o, "shape", shaped.getWidth() + "x" + shaped.getHeight());
                Json.put(o, "needs_crafting_table", !crafting.canCraftInDimensions(2, 2));
                Json.put(o, "can_craft_now", carried.canCraft(recipe, null));
            } else {
                // A crafting table is what recipes say that never thought about it.
                ItemStack station = recipe.getToastSymbol();
                if (!(recipe instanceof CraftingRecipe) && station != null && !station.isEmpty() && !station.is(Items.CRAFTING_TABLE)) Json.put(o, "station", Describe.id(station.getItem()));
            }
            if (recipe instanceof AbstractCookingRecipe cooking) Json.put(o, "seconds", cooking.getCookingTime() / 20.0);
        } catch (Throwable t) {
            EnderMcp.LOG.debug("Can't read all of recipe {}", holder.id(), t);
        }
        // Minecraft's own methods told too little, as with smithing and many machine recipes. Show the raw data as well.
        if (out.isEmpty() || inputs.isEmpty() || !BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()).getNamespace().equals("minecraft")) {
            JsonElement data = data(recipe, registries);
            if (data != null && data.toString().length() <= MAX_DATA) o.add("data", data);
            else if (data != null) Json.put(o, "data_cut", data.toString().substring(0, MAX_DATA));
            else if (out.isEmpty() || inputs.isEmpty()) Json.put(o, "note", "This recipe is made by code, so its details can't be read.");
        }
        return o;
    }
}
