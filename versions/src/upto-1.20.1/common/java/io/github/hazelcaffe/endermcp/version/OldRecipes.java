package io.github.hazelcaffe.endermcp.version;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The recipe methods of 1.21.1, for games where a recipe carries its own ID. */
public final class OldRecipes {
    private final RecipeManager manager;

    private OldRecipes(RecipeManager manager) { this.manager = manager; }

    public static OldRecipes of(Minecraft mc) { return new OldRecipes(mc.level.getRecipeManager()); }

    public Optional<RecipeHolder<?>> byKey(ResourceLocation id) { return manager.byKey(id).<RecipeHolder<?>>map(r -> new RecipeHolder<>(r.getId(), r)); }

    public List<RecipeHolder<?>> getRecipes() {
        List<RecipeHolder<?>> out = new ArrayList<>();
        for (Recipe<?> r : manager.getRecipes()) out.add(new RecipeHolder<>(r.getId(), r));
        return out;
    }

    @SuppressWarnings("unchecked")
    public <T extends Recipe<?>> List<RecipeHolder<T>> getAllRecipesFor(RecipeType<T> type) {
        List<RecipeHolder<T>> out = new ArrayList<>();
        for (Recipe<?> r : manager.getRecipes()) if (r.getType() == type) out.add(new RecipeHolder<>(r.getId(), (T) r));
        return out;
    }
}
