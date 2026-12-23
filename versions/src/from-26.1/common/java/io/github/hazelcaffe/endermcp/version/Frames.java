package io.github.hazelcaffe.endermcp.version;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** For drawing over everything else on the GUI. */
public final class Frames {
    private Frames() {}

    public static GuiGraphicsExtractor graphics(Minecraft mc) {
        //#if MC >= 26.2
        return new GuiGraphicsExtractor(mc, mc.gameRenderer.gameRenderState().guiRenderState, 0, 0);
        //#else
        //$$ return new GuiGraphicsExtractor(mc, mc.gameRenderer.getGameRenderState().guiRenderState, 0, 0);
        //#endif
    }
}
