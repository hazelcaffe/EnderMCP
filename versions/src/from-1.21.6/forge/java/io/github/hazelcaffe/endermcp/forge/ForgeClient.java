package io.github.hazelcaffe.endermcp.forge;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Kept apart from the entry point so a dedicated server never loads client classes. Since 1.21.6 every event has its own bus. */
final class ForgeClient {
    private ForgeClient() {}

    static void init(FMLJavaModLoadingContext context) {
        EnderMcp.init(new ForgePlatform());
        EnderMcp mod = EnderMcp.get();
        //#if MC >= 1.21.9
        RegisterKeyMappingsEvent.BUS.addListener((RegisterKeyMappingsEvent e) -> {
        //#else
        //$$ RegisterKeyMappingsEvent.getBus(context.getModBusGroup()).addListener((RegisterKeyMappingsEvent e) -> {
        //#endif
            e.register(mod.panicKey());
            e.register(mod.resumeKey());
        });
        TickEvent.ClientTickEvent.Pre.BUS.addListener((TickEvent.ClientTickEvent.Pre e) -> mod.onClientTick());
        GameShuttingDownEvent.BUS.addListener((GameShuttingDownEvent e) -> mod.onClientStopping());
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> mod.onWorldChange());
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> mod.onWorldChange());
    }
}
