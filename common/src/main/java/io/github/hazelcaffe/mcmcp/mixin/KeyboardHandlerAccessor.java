package io.github.hazelcaffe.mcmcp.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerAccessor {
    //#if MC >= 1.21.9
    //$$ @Invoker("charTyped") void mcmcp$typed(long window, net.minecraft.client.input.CharacterEvent event);
    //$$ @Invoker("keyPress") void mcmcp$key(long window, int action, net.minecraft.client.input.KeyEvent event);
    //#else
    @Invoker("charTyped") void mcmcp$type(long window, int codePoint, int modifiers);
    //#endif
}
