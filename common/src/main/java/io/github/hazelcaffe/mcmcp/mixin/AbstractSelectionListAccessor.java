package io.github.hazelcaffe.mcmcp.mixin;

import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractSelectionList.class)
public interface AbstractSelectionListAccessor {
    @Invoker("getRowTop") int mcmcp$rowTop(int index);

    @Accessor("itemHeight") int mcmcp$rowHeight();
    //#if MC < 1.20.3
    //$$ @Accessor("y0") int mcmcp$top();
    //$$ @Accessor("y1") int mcmcp$bottom();
    //#endif
}
