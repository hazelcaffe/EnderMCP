package io.github.hazelcaffe.endermcp.fabric;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class EnderMcpFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EnderMcp.init(new FabricPlatform());
        EnderMcp mod = EnderMcp.get();
        KeyBindingHelper.registerKeyBinding(mod.panicKey());
        KeyBindingHelper.registerKeyBinding(mod.resumeKey());
        ClientTickEvents.START_CLIENT_TICK.register(client -> mod.onClientTick());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> mod.onClientStopping());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> mod.onWorldChange());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(mod::onWorldChange));
    }
}
