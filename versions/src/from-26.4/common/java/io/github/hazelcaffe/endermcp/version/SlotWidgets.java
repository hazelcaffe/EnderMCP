package io.github.hazelcaffe.endermcp.version;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

/** Since 26.4 a container screen has a widget for every slot, and clicks go to that. */
public final class SlotWidgets {
    private SlotWidgets() {}

    public static SlotWidget of(AbstractContainerScreen<?> screen, Slot slot) {
        for (GuiEventListener child : screen.children())
            if (child instanceof SlotGroup group)
                for (GuiEventListener w : group.children()) if (w instanceof SlotWidget s && s.slot() == slot) return s;
        // Mods may draw their slots themselves.
        return new SlotWidget(slot, Minecraft.getInstance(), 0, 0, 0, SlotWidget.defaultTooltip(Minecraft.getInstance()));
    }
}
