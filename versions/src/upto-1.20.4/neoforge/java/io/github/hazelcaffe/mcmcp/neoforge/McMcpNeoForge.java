package io.github.hazelcaffe.mcmcp.neoforge;

import io.github.hazelcaffe.mcmcp.McMcp;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.event.TickEvent;

/** NeoForge up to 1.20.4: a mod can't name its side, and both halves of a tick share an event. */
@Mod(McMcp.MOD_ID)
public final class McMcpNeoForge {
    public McMcpNeoForge(IEventBus modBus) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        McMcp.init(new NeoForgePlatform());
        McMcp mod = McMcp.get();
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(mod.panicKey());
            e.register(mod.resumeKey());
        });
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.START) mod.onClientTick();
        });
        game.addListener((GameShuttingDownEvent e) -> mod.onClientStopping());
        game.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> mod.onWorldChange());
        game.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> mod.onWorldChange());
    }
}
