package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft's own mouse input, so other mods' screen events see the AI's clicks like any others. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Accessor("xpos") void endermcp$setX(double x);

    @Accessor("ypos") void endermcp$setY(double y);

    //#if MC >= 26.4
    //$$ @Accessor("xpos") double endermcp$x();
    //$$ @Accessor("ypos") double endermcp$y();
    //#endif
    //#if MC >= 1.21.9
    //$$ @Invoker("onButton") void endermcp$button(long window, net.minecraft.client.input.MouseButtonInfo button, int action);
    //#else
    @Invoker("onPress") void endermcp$press(long window, int button, int action, int modifiers);
    //#endif

    @Invoker("onScroll") void endermcp$scroll(long window, double x, double y);
}
