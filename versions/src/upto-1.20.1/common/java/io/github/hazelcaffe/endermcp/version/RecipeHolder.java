package io.github.hazelcaffe.endermcp.version;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;

/** Before 1.20.2 a recipe knew its ID by itself. */
public record RecipeHolder<T extends Recipe<?>>(ResourceLocation id, T value) {}
