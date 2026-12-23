package io.github.hazelcaffle.mcmcp.forge;

import io.github.hazelcaffle.mcmcp.McMcp;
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
        McMcp.init(new ForgePlatform());
        McMcp mod = McMcp.get();
        context.getModEventBus().addListener((RegisterKeyMappingsEvent e) -> {
            e.register(mod.panicKey());
            e.register(mod.resumeKey());
        });
        IEventBus game = MinecraftForge.EVENT_BUS;
        game.addListener((TickEvent.ClientTickEvent.Pre e) -> mod.onClientTick());
        game.addListener((GameShuttingDownEvent e) -> mod.onClientStopping());
        game.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> mod.onWorldChange());
        game.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> mod.onWorldChange());
    }
}
