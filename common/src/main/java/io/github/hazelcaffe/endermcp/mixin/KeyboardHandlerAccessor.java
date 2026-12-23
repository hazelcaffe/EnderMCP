package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerAccessor {
    //#if MC >= 1.21.9
    //$$ @Invoker("charTyped") void endermcp$typed(long window, net.minecraft.client.input.CharacterEvent event);
    //$$ @Invoker("keyPress") void endermcp$key(long window, int action, net.minecraft.client.input.KeyEvent event);
    //#else
    @Invoker("charTyped") void endermcp$type(long window, int codePoint, int modifiers);
    //#endif
}
