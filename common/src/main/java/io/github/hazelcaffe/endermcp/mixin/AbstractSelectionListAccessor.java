package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractSelectionList.class)
public interface AbstractSelectionListAccessor {
    @Invoker("getRowTop") int endermcp$rowTop(int index);

    //#if MC < 1.21.9
    @Accessor("itemHeight") int endermcp$rowHeight();
    //#endif
    //#if MC < 1.20.3
    //$$ @Accessor("y0") int endermcp$top();
    //$$ @Accessor("y1") int endermcp$bottom();
    //#endif
}
