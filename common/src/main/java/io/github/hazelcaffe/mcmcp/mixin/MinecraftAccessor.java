package io.github.hazelcaffe.mcmcp.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft's own left and right click. Using them means reach, cooldowns and other mods' hooks all apply. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Invoker("startAttack") boolean mcmcp$startAttack();

    @Invoker("startUseItem") void mcmcp$startUseItem();

    @Accessor("missTime") void mcmcp$setMissTime(int ticks);
    //#if MC >= 26.1
    //$$ @Invoker("pick") void mcmcp$pick(float partialTick);
    //#endif
}
