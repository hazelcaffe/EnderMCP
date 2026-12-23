package io.github.hazelcaffle.mcmcp.neoforge;

import io.github.hazelcaffle.mcmcp.McMcp;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

@Mod(value = McMcp.MOD_ID, dist = Dist.CLIENT)
public final class McMcpNeoForge {
    public McMcpNeoForge(IEventBus modBus) {
        McMcp.init(new NeoForgePlatform());
        McMcp mod = McMcp.get();
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(mod.panicKey());
            e.register(mod.resumeKey());
        });
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener((ClientTickEvent.Pre e) -> mod.onClientTick());
        game.addListener((GameShuttingDownEvent e) -> mod.onClientStopping());
        game.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> mod.onWorldChange());
        game.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> mod.onWorldChange());
    }
}
