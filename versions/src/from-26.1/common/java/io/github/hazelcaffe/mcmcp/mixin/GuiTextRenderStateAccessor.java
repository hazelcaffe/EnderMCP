package io.github.hazelcaffe.mcmcp.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiTextRenderState.class)
public interface GuiTextRenderStateAccessor {
    @Accessor("font") Font mcmcp$font();
    @Accessor("text") FormattedCharSequence mcmcp$text();
    @Accessor("x") int mcmcp$x();
    @Accessor("y") int mcmcp$y();
}
