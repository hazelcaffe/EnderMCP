package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A widget no longer tells its tooltip since 1.21.6. */
@Mixin(AbstractWidget.class)
public interface TooltipHolderAccessor {
    @Accessor("tooltip") WidgetTooltipHolder endermcp$tooltip();
}
