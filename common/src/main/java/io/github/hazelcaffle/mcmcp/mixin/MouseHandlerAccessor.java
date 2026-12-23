package io.github.hazelcaffle.mcmcp.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft's own mouse input, so other mods' screen events see the AI's clicks like any others. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Accessor("xpos") void mcmcp$setX(double x);

    @Accessor("ypos") void mcmcp$setY(double y);

    @Invoker("onPress") void mcmcp$press(long window, int button, int action, int modifiers);

    @Invoker("onScroll") void mcmcp$scroll(long window, double x, double y);
}
