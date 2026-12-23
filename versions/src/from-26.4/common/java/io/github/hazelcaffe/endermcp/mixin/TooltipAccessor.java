package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(Tooltip.class)
public interface TooltipAccessor {
    @Accessor("title") Component endermcp$title();
    @Accessor("messages") List<Component> endermcp$messages();
}
