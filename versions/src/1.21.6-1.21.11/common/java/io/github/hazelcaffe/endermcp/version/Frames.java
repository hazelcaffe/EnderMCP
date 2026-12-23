package io.github.hazelcaffe.endermcp.version;

import io.github.hazelcaffe.endermcp.mixin.GameRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** For drawing over everything else on the GUI. */
public final class Frames {
    private Frames() {}

    public static GuiGraphics graphics(Minecraft mc) {
        var state = ((GameRendererAccessor) mc.gameRenderer).endermcp$guiState();
        //#if MC >= 1.21.11
        return new GuiGraphics(mc, state, 0, 0);
        //#else
        //$$ return new GuiGraphics(mc, state);
        //#endif
    }
}
