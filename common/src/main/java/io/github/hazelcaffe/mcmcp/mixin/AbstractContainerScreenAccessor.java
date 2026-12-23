package io.github.hazelcaffe.mcmcp.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos") int mcmcp$left();

    @Accessor("topPos") int mcmcp$top();

    /** Screens with special slots override this, so it is called instead of sending a click directly. */
    //#if MC >= 26.4
    //$$ @Invoker("slotClicked") void mcmcp$clickSlot(net.minecraft.client.gui.components.inventory.SlotWidget slot, int slotId, int button, ClickType type);
    //#else
    @Invoker("slotClicked") void mcmcp$clickSlot(Slot slot, int slotId, int button, ClickType type);
    //#endif
}
