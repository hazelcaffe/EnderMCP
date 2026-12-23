package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Before 1.20.2 there is no other way to see what goes into a smithing recipe. */
@Mixin(SmithingTransformRecipe.class)
public interface SmithingTransformRecipeAccessor {
    @Accessor("template") Ingredient endermcp$template();
    @Accessor("base") Ingredient endermcp$base();
    @Accessor("addition") Ingredient endermcp$addition();
}
