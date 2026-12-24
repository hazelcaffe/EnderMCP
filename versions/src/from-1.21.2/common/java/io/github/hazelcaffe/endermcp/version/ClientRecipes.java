package io.github.hazelcaffe.endermcp.version;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Recipes for the client. Since 1.21.2 a server only tells which recipes the player has unlocked. In singleplayer they come
 * from the world itself. On a server they come from the data packs that Minecraft and the mods carry, so recipes that only
 * the server changed are not known.
 */
public final class ClientRecipes {
    private static HolderLookup.Provider preparedFor;
    private static CompletableFuture<List<RecipeHolder<?>>> prepared;

    private final Collection<RecipeHolder<?>> all;

    private ClientRecipes(Collection<RecipeHolder<?>> all) { this.all = all; }

    /** Reads the recipes in the background as soon as a server is joined, because it takes too long for one tick. */
    public static void prepare(Minecraft mc) {
        if (mc.level == null) {
            preparedFor = null;
            prepared = null;
        } else if (mc.getSingleplayerServer() == null && preparedFor != mc.level.registryAccess()) {
            HolderLookup.Provider registries = mc.level.registryAccess();
            preparedFor = registries;
            prepared = CompletableFuture.supplyAsync(() -> read(registries));
        }
    }

    public static ClientRecipes of(Minecraft mc) {
        if (mc.getSingleplayerServer() != null) return new ClientRecipes(mc.getSingleplayerServer().getRecipeManager().getRecipes());
        prepare(mc);
        return new ClientRecipes(prepared.join());
    }

    public Collection<RecipeHolder<?>> getOrderedRecipes() { return all; }

    public Collection<RecipeHolder<?>> getRecipes() { return all; }

    public java.util.Optional<RecipeHolder<?>> byKey(ResourceLocation id) {
        var key = ResourceKey.create(Registries.RECIPE, id);
        return all.stream().filter(h -> h.id().equals(key)).findFirst();
    }

    @SuppressWarnings("unchecked")
    public <T extends Recipe<?>> List<RecipeHolder<T>> getAllRecipesFor(RecipeType<T> type) {
        List<RecipeHolder<T>> out = new ArrayList<>();
        for (RecipeHolder<?> h : all) if (h.value().getType() == type) out.add((RecipeHolder<T>) h);
        return out;
    }

    //#if MC >= 26.3
    //$$ private static final com.mojang.serialization.Codec<Recipe<?>> CODEC = Recipe.DIRECT_CODEC;
    //#else
    private static final com.mojang.serialization.Codec<Recipe<?>> CODEC = Recipe.CODEC;
    //#endif

    private static List<RecipeHolder<?>> read(HolderLookup.Provider registries) {
        List<RecipeHolder<?>> out = new ArrayList<>();
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        repository.reload();
        // Everything but Minecraft's own experiments, which a world has to turn on.
        var packs = repository.getAvailablePacks().stream().filter(p -> p.getPackSource() != PackSource.FEATURE)
                //#if MC >= 26.3
                //$$ .flatMap(p -> p.open()).toList();
                //#else
                .map(p -> p.open()).toList();
                //#endif
        RegistryOps<com.google.gson.JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
        try (MultiPackResourceManager data = new MultiPackResourceManager(PackType.SERVER_DATA, packs)) {
            data.listResources("recipe", id -> id.getPath().endsWith(".json")).forEach((file, resource) -> {
                String path = file.getPath().substring("recipe/".length(), file.getPath().length() - ".json".length());
                try (BufferedReader in = resource.openAsReader()) {
                    CODEC.parse(ops, JsonParser.parseReader(in)).result().ifPresent(r ->
                            out.add(new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, ResourceLocation.fromNamespaceAndPath(file.getNamespace(), path)), r)));
                } catch (Exception e) {
                    EnderMcp.LOG.debug("Skipping recipe {}", file, e);
                }
            });
        }
        EnderMcp.LOG.info("Read {} recipes from data packs, because servers don't send them", out.size());
        return out;
    }

    // ---- What 1.21.1 answered by itself ----

    /** Row by row for shaped recipes, with null for an empty cell. */
    public static List<Ingredient> ingredients(Recipe<?> recipe) {
        if (!(recipe instanceof ShapedRecipe shaped)) return recipe.placementInfo().ingredients();
        List<Ingredient> cells = new ArrayList<>();
        shaped.getIngredients().forEach(i -> cells.add(i.orElse(null)));
        return cells;
    }

    //#if MC >= 1.21.4
    public static ItemStack[] items(Ingredient ingredient) { return ingredient.items().map(ItemStack::new).toArray(ItemStack[]::new); }
    //#else
    //$$ public static ItemStack[] items(Ingredient ingredient) { return ingredient.items().stream().map(ItemStack::new).toArray(ItemStack[]::new); }
    //#endif

    public static ItemStack result(Recipe<?> recipe, HolderLookup.Provider registries) { return show(recipe, d -> d.result()); }

    /** The block that makes it, such as a stonecutter. */
    public static ItemStack station(Recipe<?> recipe) { return show(recipe, d -> d.craftingStation()); }

    private static ItemStack show(Recipe<?> recipe, Function<net.minecraft.world.item.crafting.display.RecipeDisplay, SlotDisplay> part) {
        var displays = recipe.display();
        if (displays.isEmpty()) return ItemStack.EMPTY;
        return part.apply(displays.getFirst()).resolveForFirstStack(SlotDisplayContext.fromLevel(Minecraft.getInstance().level));
    }

    public static boolean fits(Recipe<?> recipe, int width, int height) {
        return recipe instanceof ShapedRecipe s ? s.getWidth() <= width && s.getHeight() <= height : recipe.placementInfo().ingredients().size() <= width * height;
    }
}
