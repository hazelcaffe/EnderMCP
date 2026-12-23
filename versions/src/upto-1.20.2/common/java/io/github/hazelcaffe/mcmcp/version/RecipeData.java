package io.github.hazelcaffe.mcmcp.version;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.mcmcp.game.Describe;
import io.github.hazelcaffe.mcmcp.mixin.SmithingTransformRecipeAccessor;
import io.github.hazelcaffe.mcmcp.mixin.SmithingTrimRecipeAccessor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Before 1.20.3 a recipe could not be written as data by the client. */
public final class RecipeData {
    private RecipeData() {}

    /** Close to what the data pack says. Recipes of mods are read from their fields, whose names say what they are. */
    public static JsonElement of(Recipe<?> recipe) {
        JsonObject o = new JsonObject();
        if (recipe instanceof SmithingTransformRecipeAccessor r) {
            o.add("template", r.mcmcp$template().toJson());
            o.add("base", r.mcmcp$base().toJson());
            o.add("addition", r.mcmcp$addition().toJson());
        } else if (recipe instanceof SmithingTrimRecipeAccessor r) {
            o.add("template", r.mcmcp$template().toJson());
            o.add("base", r.mcmcp$base().toJson());
            o.add("addition", r.mcmcp$addition().toJson());
        } else {
            for (Class<?> c = recipe.getClass(); c != null && !c.getName().startsWith("net.minecraft."); c = c.getSuperclass())
                for (Field f : c.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers())) field(o, f, recipe);
        }
        return o.size() == 0 ? null : o;
    }

    private static void field(JsonObject o, Field f, Object recipe) {
        try {
            f.setAccessible(true);
            Object v = f.get(recipe);
            if (v instanceof Ingredient i) o.add(f.getName(), i.toJson());
            else if (v instanceof ItemStack s) o.add(f.getName(), Describe.stack(s));
            else if (v instanceof Number n) o.addProperty(f.getName(), n);
            else if (v instanceof Boolean b) o.addProperty(f.getName(), b);
            else if (v instanceof String s && !s.isEmpty()) o.addProperty(f.getName(), s);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Left out.
        }
    }
}
