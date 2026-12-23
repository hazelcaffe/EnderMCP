package io.github.hazelcaffe.endermcp.neoforge;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

@Mod(value = EnderMcp.MOD_ID, dist = Dist.CLIENT)
public final class EnderMcpNeoForge {
    public EnderMcpNeoForge(IEventBus modBus) {
        EnderMcp.init(new NeoForgePlatform());
        EnderMcp mod = EnderMcp.get();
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
