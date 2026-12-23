package io.github.hazelcaffe.endermcp.tools;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hazelcaffe.endermcp.adapter.Adapters;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.game.Recipes;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;
import io.github.hazelcaffe.endermcp.platform.Platform;
import io.github.hazelcaffe.endermcp.tool.Args;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.Tool;
import io.github.hazelcaffe.endermcp.tool.Tool.Access;
import io.github.hazelcaffe.endermcp.tool.ToolContext;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.material.Fluid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.stream.Stream;

final class LookupTools {
    private static final long SLICE_NANOS = 8_000_000;
    /** The data form of recipes that don't tell their items otherwise. Building it is slow, so it is kept. */
    private static final Map<Recipe<?>, String> OPAQUE = new WeakHashMap<>();

    private LookupTools() {}

    static void register(ToolRegistry tools) {
        tools.add(new Tool("list_mods", "List mods",
                "List the installed mods with ID, name and version. A mod's ID is usually the first part of its block and item IDs. own_tools tells which mods have tools of their own here, and what for.",
                page(Schema.object().prop("query", Schema.string("Only mods whose ID or name contains this text.").length(1, 100)), 100),
                Access.LOOKUP, LookupTools::mods));

        tools.add(new Tool("search_registry", "Search IDs",
                "Search the IDs and names of everything in the game, including modded content. Use it to find the exact ID that other tools need.",
                page(Schema.object()
                        .prop("query", Schema.string("Words that the ID or the display name must contain, such as \"iron ore\". Leave out to list everything.").length(1, 100))
                        .prop("registry", Schema.string("What to search.").oneOf("item", "block", "entity_type", "item_tag", "block_tag", "entity_tag",
                                "fluid", "mob_effect", "enchantment", "biome", "recipe_type").defaults("item"))
                        .prop("mod", Schema.string("Only IDs of this mod, such as minecraft or create.").length(1, 100)), 30),
                Access.LOOKUP, LookupTools::search));

        tools.add(new Tool("get_item_info", "Item info",
                "Describe an item: name, tooltip, tags, stack size, durability, food values, whether it burns as fuel. Give an item ID, or an inventory slot to describe the actual item there.",
                Schema.object()
                        .prop("item", Schema.string("Item ID, such as minecraft:iron_pickaxe.").length(1, 200))
                        .prop("slot", Schema.integer("Inventory slot from get_inventory, instead of an ID.").range(0, 40)),
                Access.SEE, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> itemInfo(mc, args)))));

        tools.add(new Tool("find_recipes", "Find recipes",
                "Find recipes of any type (crafting, smelting, and those of modded machines) by what they make or use. Crafting recipes say whether the player can craft them right now.",
                page(Schema.object()
                        .prop("output", Schema.string("ID of the item or fluid that the recipe makes.").length(1, 200))
                        .prop("input", Schema.string("ID of the item or fluid that the recipe uses.").length(1, 200))
                        .prop("type", Schema.string("Recipe type, such as minecraft:crafting or minecraft:smelting.").length(1, 200)), 10),
                Access.SEE, LookupTools::recipes));
    }

    private static Schema page(Schema s, int defaultLimit) {
        return s.prop("limit", Schema.integer("Most results to return.").range(1, 100).defaults(defaultLimit))
                .prop("offset", Schema.integer("How many results to skip, for the next page.").range(0, 1_000_000).defaults(0));
    }

    private static JsonObject paged(String key, List<? extends JsonElement> all, Args args, int defaultLimit) {
        int offset = Math.min(args.integer("offset", 0), all.size());
        int end = Math.min(all.size(), offset + args.integer("limit", defaultLimit));
        JsonObject o = Json.obj(key, all.subList(offset, end), "total", all.size());
        if (end < all.size()) Json.put(o, "next_offset", end);
        return o;
    }

    private static ToolResult mods(Args args, ToolContext ctx) {
        String q = args.str("query", "").toLowerCase(Locale.ROOT);
        List<JsonObject> found = ctx.mod().platform().mods().stream()
                .filter(m -> (m.id() + "\n" + m.name()).toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparing(Platform.ModInfo::id))
                .map(m -> Json.obj("id", m.id(), "name", m.name(), "version", m.version())).toList();
        JsonObject o = paged("mods", found, args, 100);
        Map<String, String> hints = Adapters.hints();
        if (!hints.isEmpty()) o.add("own_tools", new Gson().toJsonTree(hints));
        return ToolResult.json(o);
    }

    private static ToolResult search(Args args, ToolContext ctx) throws ToolException {
        String registry = args.str("registry", "item");
        String[] words = args.str("query", "").toLowerCase(Locale.ROOT).replace('_', ' ').split("[\\s:]+");
        String mod = args.has("mod") ? args.str("mod").toLowerCase(Locale.ROOT) : null;
        record Entry(String id, String name) {}
        List<Entry> found = ctx.onClient(mc -> {
            List<Entry> all = new ArrayList<>();
            switch (registry) {
                case "item" -> BuiltInRegistries.ITEM.entrySet().forEach(e -> all.add(new Entry(id(e.getKey().location()), e.getValue().getDescription().getString())));
                case "block" -> BuiltInRegistries.BLOCK.entrySet().forEach(e -> all.add(new Entry(id(e.getKey().location()), e.getValue().getName().getString())));
                case "entity_type" -> BuiltInRegistries.ENTITY_TYPE.entrySet().forEach(e -> all.add(new Entry(id(e.getKey().location()), e.getValue().getDescription().getString())));
                case "mob_effect" -> BuiltInRegistries.MOB_EFFECT.entrySet().forEach(e -> all.add(new Entry(id(e.getKey().location()), e.getValue().getDisplayName().getString())));
                case "item_tag" -> tags(BuiltInRegistries.ITEM).forEach(t -> all.add(new Entry("#" + t, null)));
                case "block_tag" -> tags(BuiltInRegistries.BLOCK).forEach(t -> all.add(new Entry("#" + t, null)));
                case "entity_tag" -> tags(BuiltInRegistries.ENTITY_TYPE).forEach(t -> all.add(new Entry("#" + t, null)));
                case "fluid" -> BuiltInRegistries.FLUID.keySet().forEach(k -> all.add(new Entry(id(k), null)));
                case "recipe_type" -> BuiltInRegistries.RECIPE_TYPE.keySet().forEach(k -> all.add(new Entry(id(k), null)));
                default -> {
                    String problem = ctx.mod().gate().worldProblem(mc);
                    if (problem != null) throw new ToolException("This registry belongs to a world. " + problem);
                    Registry<?> r = mc.level.registryAccess().registryOrThrow(registry.equals("biome") ? Registries.BIOME : Registries.ENCHANTMENT);
                    r.keySet().forEach(k -> all.add(new Entry(id(k), registry.equals("biome")
                            ? Component.translatable(k.toLanguageKey("biome")).getString() : Component.translatable(k.toLanguageKey("enchantment")).getString())));
                }
            }
            return all;
        });
        List<Entry> hits = found.stream().filter(e -> {
            String ns = e.id.startsWith("#") ? e.id.substring(1) : e.id;
            if (mod != null && !ns.startsWith(mod + ":")) return false;
            String text = (e.id.replace('_', ' ') + "\n" + (e.name == null ? "" : e.name)).toLowerCase(Locale.ROOT);
            for (String w : words) if (!text.contains(w)) return false;
            return true;
        }).sorted(Comparator.comparingInt((Entry e) -> e.id.length()).thenComparing(Entry::id)).toList();
        JsonObject o = paged("ids", hits.stream().map(e -> Json.of(e.name == null ? e.id : e.id + " (" + e.name + ")")).toList(), args, 30);
        if (hits.isEmpty()) Json.put(o, "note", "Nothing matches. Try fewer or shorter words, or another registry.");
        return ToolResult.json(o);
    }

    private static String id(ResourceLocation key) { return key.toString(); }

    private static <T> Stream<ResourceLocation> tags(Registry<T> registry) { return registry.getTagNames().map(TagKey::location); }

    private static JsonObject itemInfo(Minecraft mc, Args args) throws ToolException {
        if (args.has("item") == args.has("slot")) throw new ToolException("Give either item or slot, not both.");
        ItemStack stack = args.has("slot") ? mc.player.getInventory().getItem(args.integer("slot")) : new ItemStack(Ids.item(args.str("item")));
        if (stack.isEmpty()) throw new ToolException("Slot " + args.integer("slot") + " is empty.");
        Item item = stack.getItem();
        JsonObject o = Describe.stack(stack);
        if (!args.has("slot")) o.remove("count");
        Json.put(o, "name", item.getDescription().getString());
        JsonArray tooltip = new JsonArray();
        try {
            List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
            for (Component line : lines.subList(Math.min(1, lines.size()), Math.min(lines.size(), 40)))
                if (!line.getString().isBlank()) tooltip.add(Json.untrusted(line.getString()));
        } catch (RuntimeException | LinkageError e) {
            Json.put(o, "tooltip_error", "Another mod failed while making the tooltip.");
        }
        if (!tooltip.isEmpty()) o.add("tooltip_untrusted", tooltip);
        Json.put(o, "max_stack_size", stack.getMaxStackSize());
        if (item instanceof BlockItem b && !BuiltInRegistries.BLOCK.getKey(b.getBlock()).equals(BuiltInRegistries.ITEM.getKey(item)))
            Json.put(o, "places_block", Describe.id(b.getBlock()));
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null) Json.put(o, "food", Json.obj("nutrition", food.nutrition(), "saturation", food.saturation()));
        if (AbstractFurnaceBlockEntity.isFuel(stack)) Json.put(o, "furnace_fuel", true);
        JsonArray tags = new JsonArray();
        stack.getTags().map(t -> t.location().toString()).sorted().limit(40).forEach(tags::add);
        if (!tags.isEmpty()) o.add("tags", tags);
        Json.put(o, "in_inventory", mc.player.getInventory().countItem(item));
        return o;
    }

    private static ToolResult recipes(Args args, ToolContext ctx) throws ToolException {
        if (!args.has("output") && !args.has("input") && !args.has("type"))
            throw new ToolException("Say what to look for: output, input or type.");
        record Query(Thing output, Thing input, String type, List<RecipeHolder<?>> all) {}
        Query q = ctx.onClient(mc -> {
            String type = args.has("type") ? BuiltInRegistries.RECIPE_TYPE.getKey(Ids.find(BuiltInRegistries.RECIPE_TYPE, args.str("type"), "recipe type")).toString() : null;
            return new Query(args.has("output") ? Thing.find(args.str("output")) : null, args.has("input") ? Thing.find(args.str("input")) : null,
                    type, List.copyOf(mc.level.getRecipeManager().getOrderedRecipes()));
        });
        // Large modpacks have tens of thousands of recipes, so go through them over several ticks.
        List<RecipeHolder<?>> hits = new ArrayList<>();
        int[] next = {0};
        while (next[0] < q.all.size()) {
            ctx.onClient(mc -> {
                HolderLookup.Provider registries = mc.level.registryAccess();
                for (long end = System.nanoTime() + SLICE_NANOS; next[0] < q.all.size() && System.nanoTime() < end; next[0]++) {
                    RecipeHolder<?> h = q.all.get(next[0]);
                    if (q.type != null && !Recipes.type(h.value()).equals(q.type)) continue;
                    if (q.output != null && !makes(h.value(), q.output, registries)) continue;
                    if (q.input != null && !uses(h.value(), q.input, registries)) continue;
                    hits.add(h);
                }
                return null;
            });
        }
        return ToolResult.json(ctx.onClient(mc -> {
            StackedContents carried = new StackedContents();
            mc.player.getInventory().fillStackedContents(carried);
            int offset = Math.min(args.integer("offset", 0), hits.size());
            int end = Math.min(hits.size(), offset + args.integer("limit", 10));
            JsonArray list = new JsonArray();
            var tags = Recipes.tagsByContent();
            for (RecipeHolder<?> h : hits.subList(offset, end)) list.add(Recipes.describe(mc, h, carried, tags));
            JsonObject o = Json.obj("recipes", list, "total", hits.size());
            if (end < hits.size()) Json.put(o, "next_offset", end);
            //#if MC >= 1.21.2
            //$$ if (mc.getSingleplayerServer() == null) Json.put(o, "source", "Minecraft and the installed mods. Servers don't send recipes any more, so changes made by this server are unknown.");
            //#endif
            if (hits.isEmpty()) Json.put(o, "note", "No recipe found. It may come from mining, mobs, trading or a machine without recipes.");
            return o;
        }));
    }

    /** An item, a fluid, or a bucket and what is in it. */
    private record Thing(Item item, Fluid fluid) {
        static Thing find(String text) throws ToolException {
            Fluid fluid = BuiltInRegistries.FLUID.getOptional(Ids.parse(text)).orElse(null);
            if (fluid != null && !BuiltInRegistries.ITEM.containsKey(Ids.parse(text))) return new Thing(fluid.getBucket() == Items.AIR ? null : fluid.getBucket(), fluid);
            Item item = Ids.item(text);
            return new Thing(item, item == Items.AIR || item == Items.BUCKET ? null : BuiltInRegistries.FLUID.stream().filter(x -> x.getBucket() == item && x.isSource(x.defaultFluidState())).findFirst().orElse(null));
        }

        boolean isIn(Recipe<?> r, HolderLookup.Provider registries, boolean asResult) {
            String data = opaque(r, registries);
            return item != null && isIn(data, BuiltInRegistries.ITEM.getKey(item).toString(), asResult) || fluid != null && isIn(data, BuiltInRegistries.FLUID.getKey(fluid).toString(), asResult);
        }

        private static boolean isIn(String data, String id, boolean asResult) { return data.contains('"' + id + '"') && Recipes.mentions(JsonParser.parseString(data), id, asResult); }
    }

    /** Machine recipes can have several results, and fluids, which Minecraft's own methods don't tell. */
    private static boolean isMachine(Recipe<?> r) { return !Recipes.type(r).startsWith("minecraft:"); }

    private static boolean makes(Recipe<?> r, Thing thing, HolderLookup.Provider registries) {
        ItemStack out = Recipes.output(r, registries);
        if (thing.item != null && (out.isEmpty() ? opaque(r, registries).contains("\"" + BuiltInRegistries.ITEM.getKey(thing.item) + "\"") : out.is(thing.item))) return true;
        return isMachine(r) && thing.isIn(r, registries, true);
    }

    private static boolean uses(Recipe<?> r, Thing thing, HolderLookup.Provider registries) {
        List<Ingredient> inputs = Recipes.inputs(r);
        if (thing.item != null) {
            if (inputs.isEmpty() && opaque(r, registries).contains("\"" + BuiltInRegistries.ITEM.getKey(thing.item) + "\"")) return true;
            for (Ingredient i : inputs) if (Recipes.accepts(i, thing.item)) return true;
        }
        return isMachine(r) && thing.isIn(r, registries, false);
    }

    private static String opaque(Recipe<?> r, HolderLookup.Provider registries) {
        return OPAQUE.computeIfAbsent(r, x -> String.valueOf(Recipes.data(x, registries)));
    }
}
