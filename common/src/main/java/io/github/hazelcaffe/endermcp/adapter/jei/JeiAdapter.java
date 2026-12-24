package io.github.hazelcaffe.endermcp.adapter.jei;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ScreenReader;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IIngredientListOverlay;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Adds what JEI knows: recipes of every machine of every mod that supports JEI, also those that aren't in Minecraft's
 * recipe list. Uses only this mod's public adapter API and JEI's, so it also serves as an example.
 */
public final class JeiAdapter implements EnderMcpAdapter {
    private static final int MAX_CHOICES = 6;

    @Override public String modId() { return "jei"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.tool("find_recipes")
                .description("Look up recipes in JEI: how to make an item, or what it is used for, in every machine of every installed mod. "
                        + "Knows machine recipes that find_recipes can't read in full. Each recipe lists its category, the machines for it, inputs and outputs.")
                .param(Param.string("item", "Item ID, such as minecraft:iron_ingot.").required())
                .param(Param.choice("mode", "make: recipes that give the item. use: recipes that need it, or run in it if it is a machine. Default make.", "make", "use"))
                .param(Param.string("category", "Only this JEI category ID, as given in earlier results."))
                .param(Param.integer("limit", "Most recipes to return. Default 10.", 1, 50))
                .param(Param.integer("offset", "How many to skip, to read on. Default 0.", 0, 100_000))
                .readOnly()
                .handler(JeiAdapter::recipes);

        registrar.tool("show")
                .description("Open JEI's own recipe screen for an item, so the player can see it. Close it with close_screen.")
                .param(Param.string("item", "Item ID.").required())
                .param(Param.choice("mode", "make or use, as in jei_find_recipes. Default make.", "make", "use"))
                .handler(JeiAdapter::show);

        registrar.screenReader(new ScreenReader() {
            @Override public boolean canRead(Screen screen) {
                IJeiRuntime jei = EnderMcpJeiPlugin.runtime();
                //#if MC < 1.21.2 || MC >= 26.3
                return jei != null && (jei.getGuiRuntime().getRecipesGui().isOpen() || jei.getGuiRuntime().getIngredientListOverlay().isListDisplayed());
                //#else
                //$$ return jei != null && (screen == jei.getRecipesGui() || jei.getIngredientListOverlay().isListDisplayed());
                //#endif
            }

            @Override public JsonObject read(Screen screen, Positions at) { return screen(EnderMcpJeiPlugin.runtime(), screen, at); }
        });
    }

    private static IJeiRuntime runtime() throws AdapterException {
        IJeiRuntime r = EnderMcpJeiPlugin.runtime();
        if (r == null) throw new AdapterException("JEI is still loading its recipes. Try again in a few seconds.");
        return r;
    }

    private static List<IFocus<?>> focus(IJeiRuntime jei, ToolCall call) throws AdapterException {
        ResourceLocation id = ResourceLocation.tryParse(call.string("item", ""));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) throw new AdapterException("There is no item '" + call.string("item", "") + "'. Use search_registry to find its ID.");
        Item item = BuiltInRegistries.ITEM.get(id);
        IFocusFactory f = jei.getJeiHelpers().getFocusFactory();
        ItemStack stack = new ItemStack(item);
        if (call.string("mode", "make").equals("make")) return List.of(f.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack));
        return List.of(f.createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, stack), f.createFocus(RecipeIngredientRole.CATALYST, VanillaTypes.ITEM_STACK, stack));
    }

    private static JsonElement recipes(ToolCall call) throws AdapterException {
        IJeiRuntime jei = runtime();
        List<IFocus<?>> focus = focus(jei, call);
        IRecipeManager manager = jei.getRecipeManager();
        int limit = call.integer("limit", 10), skip = call.integer("offset", 0), total = 0;
        String only = call.string("category", null);
        JsonArray list = new JsonArray();
        JsonObject counts = new JsonObject();
        for (IRecipeCategory<?> category : manager.createRecipeCategoryLookup().limitFocus(focus).get().toList()) {
            String id = category.getRecipeType().getUid().toString();
            if (only != null && !only.equals(id)) continue;
            int n = add(jei, category, focus, list, limit, skip - total);
            counts.addProperty(id, n);
            total += n;
        }
        JsonObject out = new JsonObject();
        out.add("recipes", list);
        out.addProperty("total", total);
        out.add("per_category", counts);
        if (total == 0) out.addProperty("note", "JEI knows no such recipe" + (only == null ? "." : " in this category."));
        else if (skip + list.size() < total) out.addProperty("next_offset", skip + list.size());
        return out;
    }

    /** Adds the recipes of one category and returns how many there are. */
    private static <T> int add(IJeiRuntime jei, IRecipeCategory<T> category, List<IFocus<?>> focus, JsonArray list, int limit, int skip) {
        IRecipeManager manager = jei.getRecipeManager();
        List<T> recipes = manager.createRecipeLookup(category.getRecipeType()).limitFocus(focus).get().toList();
        for (int i = Math.max(0, skip); i < recipes.size() && list.size() < limit; i++) {
            JsonObject o = new JsonObject();
            o.addProperty("category", category.getRecipeType().getUid().toString());
            try {
                ResourceLocation id = category.getRegistryName(recipes.get(i));
                if (id != null) o.addProperty("recipe_id", id.toString());
                List<String> machines = manager.createRecipeCatalystLookup(category.getRecipeType()).getItemStack().map(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString()).distinct().limit(5).toList();
                o.add("machines", array(machines));
                var layout = manager.createRecipeLayoutDrawable(category, recipes.get(i), jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup());
                if (layout.isPresent()) describe(jei, layout.get(), o);
                else o.addProperty("note", "JEI can't show this recipe.");
            } catch (RuntimeException | LinkageError e) {
                // One broken recipe of some mod must not hide the others.
                o.addProperty("note", "This recipe can't be read.");
            }
            list.add(o);
        }
        return recipes.size();
    }

    private static void describe(IJeiRuntime jei, IRecipeLayoutDrawable<?> layout, JsonObject o) {
        JsonArray in = new JsonArray(), out = new JsonArray();
        for (IRecipeSlotView slot : layout.getRecipeSlotsView().getSlotViews()) {
            if (slot.isEmpty()) continue;
            JsonArray to = switch (slot.getRole()) {
                case INPUT -> in;
                case OUTPUT -> out;
                default -> null;
            };
            if (to != null) to.add(slot(jei, slot));
        }
        o.add("inputs", in);
        o.add("outputs", out);
    }

    /** "2x #minecraft:planks", or a few of the items that fit. */
    private static String slot(IJeiRuntime jei, IRecipeSlotView slot) {
        Set<String> choices = new LinkedHashSet<>();
        slot.getAllIngredients().limit(200).forEach(i -> choices.add(name(jei, i)));
        //#if MC < 1.21.2 || MC >= 1.21.11
        var tag = slot.getTagKey();
        if (tag.isPresent() && choices.size() > 1) return slot.getAllIngredients().findFirst().map(i -> amount(jei, i)).orElse("") + "#" + tag.get().location();
        //#endif
        List<String> some = new ArrayList<>(choices);
        return some.size() <= MAX_CHOICES ? String.join(" or ", some) : String.join(" or ", some.subList(0, MAX_CHOICES)) + " or " + (some.size() - MAX_CHOICES) + " more";
    }

    private static <T> String amount(IJeiRuntime jei, ITypedIngredient<T> i) {
        IIngredientHelper<T> helper = jei.getIngredientManager().getIngredientHelper(i.getType());
        long n = helper.getAmount(i.getIngredient());
        return n > 0 ? n + "x " : "";
    }

    private static <T> String name(IJeiRuntime jei, ITypedIngredient<T> i) {
        return amount(jei, i) + jei.getIngredientManager().getIngredientHelper(i.getType()).getResourceLocation(i.getIngredient());
    }

    private static JsonArray array(List<String> strings) {
        JsonArray a = new JsonArray();
        strings.forEach(a::add);
        return a;
    }

    private static JsonElement show(ToolCall call) throws AdapterException {
        IJeiRuntime jei = runtime();
        JsonObject o = new JsonObject();
        //#if MC < 1.21.2 || MC >= 26.3
        IRecipesGui gui = jei.getGuiRuntime().getRecipesGui();
        gui.show(focus(jei, call));
        if (!gui.isOpen()) throw new AdapterException("JEI knows no such recipe, so its screen did not open.");
        o.addProperty("opened", true);
        o.addProperty("pages", gui.getPageCount());
        //#else
        //$$ var mc = call.minecraft();
        //$$ IRecipesGui gui = jei.getRecipesGui();
        //$$ gui.show(focus(jei, call));
        //$$ if (mc.screen != gui) throw new AdapterException("JEI knows no such recipe, so its screen did not open.");
        //$$ o.addProperty("opened", true);
        //#endif
        return o;
    }

    private static JsonObject screen(IJeiRuntime jei, Screen screen, ScreenReader.Positions at) {
        JsonObject o = new JsonObject();
        //#if MC < 1.21.2 || MC >= 26.3
        IRecipesGui gui = jei.getGuiRuntime().getRecipesGui();
        if (gui.isOpen()) {
            gui.getSelectedRecipeCategory().ifPresent(c -> o.addProperty("category", c.getRecipeType().getUid().toString()));
            o.addProperty("page", gui.getPageIndex() + 1);
            o.addProperty("pages", gui.getPageCount());
            JsonArray list = new JsonArray();
            for (IRecipeLayoutDrawable<?> layout : gui.getVisibleRecipeLayouts()) {
                JsonObject r = new JsonObject();
                describe(jei, layout, r);
                r.addProperty("x", at.x(layout.getRect().getX() + layout.getRect().getWidth() / 2.0));
                r.addProperty("y", at.y(layout.getRect().getY() + layout.getRect().getHeight() / 2.0));
                list.add(r);
            }
            o.add("recipes", list);
            return o;
        }
        IIngredientListOverlay overlay = jei.getGuiRuntime().getIngredientListOverlay();
        o.addProperty("search", jei.getGuiRuntime().getIngredientFilter().getFilterText());
        o.addProperty("page", overlay.getPageIndex() + 1);
        o.addProperty("pages", overlay.getPageCount());
        //#else
        //$$ // This JEI has no way to ask what its recipe screen shows, or on which page its list is.
        //$$ if (screen == jei.getRecipesGui()) {
        //$$     o.addProperty("note", "This is JEI's recipe screen, which can't be read here. jei_find_recipes tells the same recipes.");
        //$$     return o;
        //$$ }
        //$$ IIngredientListOverlay overlay = jei.getIngredientListOverlay();
        //$$ o.addProperty("search", jei.getIngredientFilter().getFilterText());
        //#endif
        var visible = overlay.getVisibleIngredients(VanillaTypes.ITEM_STACK);
        o.addProperty("items_shown", visible.size());
        o.add("first_items", array(visible.stream().limit(10).map(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString()).toList()));
        return o;
    }
}
