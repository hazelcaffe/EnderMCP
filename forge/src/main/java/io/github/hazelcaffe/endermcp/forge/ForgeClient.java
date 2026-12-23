package io.github.hazelcaffe.endermcp.forge;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Kept apart from the entry point so a dedicated server never loads client classes. */
final class ForgeClient {
    private ForgeClient() {}

    static void init(FMLJavaModLoadingContext context) {
        EnderMcp.init(new ForgePlatform());
        EnderMcp mod = EnderMcp.get();
        context.getModEventBus().addListener((RegisterKeyMappingsEvent e) -> {
            e.register(mod.panicKey());
            e.register(mod.resumeKey());
        });
        IEventBus game = MinecraftForge.EVENT_BUS;
        //#if MC >= 1.20.5
        game.addListener((TickEvent.ClientTickEvent.Pre e) -> mod.onClientTick());
        //#else
        //$$ game.addListener((TickEvent.ClientTickEvent e) -> { if (e.phase == TickEvent.Phase.START) mod.onClientTick(); });
        //#endif
        game.addListener((GameShuttingDownEvent e) -> mod.onClientStopping());
        game.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> mod.onWorldChange());
        game.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> mod.onWorldChange());
    }
}
