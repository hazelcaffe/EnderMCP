package io.github.hazelcaffe.endermcp.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft's own left and right click. Using them means reach, cooldowns and other mods' hooks all apply. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Invoker("startAttack") boolean endermcp$startAttack();

    @Invoker("startUseItem") void endermcp$startUseItem();

    @Accessor("missTime") void endermcp$setMissTime(int ticks);
    //#if MC >= 26.1
    //$$ @Invoker("pick") void endermcp$pick(float partialTick);
    //#endif
}
