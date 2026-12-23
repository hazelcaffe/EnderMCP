package io.github.hazelcaffe.mcmcp.version;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** For drawing over everything else on the GUI. */
public final class Frames {
    private Frames() {}

    public static GuiGraphicsExtractor graphics(Minecraft mc) {
        return new GuiGraphicsExtractor(mc, mc.gameRenderer.gameRenderState().guiRenderState, 0, 0);
    }
}
