package io.github.hazelcaffe.mcmcp.forge;

import io.github.hazelcaffe.mcmcp.McMcp;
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
