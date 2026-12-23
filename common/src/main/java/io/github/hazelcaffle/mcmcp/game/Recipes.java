package io.github.hazelcaffle.mcmcp.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** A tag, an ID, or a list of alternatives. */
    public static String describe(Ingredient ingredient, HolderLookup.Provider registries) {
        ItemStack[] items = ingredient.getItems();
        if (items.length == 1) return Describe.id(items[0].getItem());
        try {
            JsonElement e = Ingredient.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), ingredient).result().orElse(null);
            if (e instanceof JsonObject o && o.has("tag") && o.size() == 1) return "#" + o.get("tag").getAsString();
        } catch (Throwable t) {
            // Fall through to listing the items.
        }
        if (items.length == 0) return "unknown";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(items.length, 6); i++) sb.append(i == 0 ? "" : " or ").append(Describe.id(items[i].getItem()));
        return items.length > 6 ? sb + " or " + (items.length - 6) + " more" : sb.toString();
    }

    public static String type(Recipe<?> recipe) {
        var key = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        return key == null ? recipe.getType().toString() : key.toString();
    }

    public static JsonObject describe(Minecraft mc, RecipeHolder<?> holder, StackedContents carried) {
        Recipe<?> recipe = holder.value();
        HolderLookup.Provider registries = mc.level.registryAccess();
        JsonObject o = Json.obj("recipe_id", holder.id().toString(), "type", type(recipe));
        ItemStack out = output(recipe, registries);
        List<Ingredient> inputs = inputs(recipe);
        if (!out.isEmpty()) o.add("output", Describe.stack(out));
        if (!inputs.isEmpty()) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Ingredient i : inputs) counts.merge(describe(i, registries), 1, Integer::sum);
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
                ItemStack station = recipe.getToastSymbol();
                if (!(recipe instanceof CraftingRecipe) && station != null && !station.isEmpty()) Json.put(o, "station", Describe.id(station.getItem()));
            }
            if (recipe instanceof AbstractCookingRecipe cooking) Json.put(o, "seconds", cooking.getCookingTime() / 20.0);
        } catch (Throwable t) {
            McMcp.LOG.debug("Can't read all of recipe {}", holder.id(), t);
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
