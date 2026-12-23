package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiTextRenderState.class)
public interface GuiTextRenderStateAccessor {
    @Accessor("font") Font endermcp$font();
    @Accessor("text") FormattedCharSequence endermcp$text();
    @Accessor("x") int endermcp$x();
    @Accessor("y") int endermcp$y();
}
