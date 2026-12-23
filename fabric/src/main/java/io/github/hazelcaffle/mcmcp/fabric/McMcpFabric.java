package io.github.hazelcaffle.mcmcp.fabric;

import io.github.hazelcaffle.mcmcp.McMcp;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class McMcpFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        McMcp.init(new FabricPlatform());
        McMcp mod = McMcp.get();
        KeyBindingHelper.registerKeyBinding(mod.panicKey());
        KeyBindingHelper.registerKeyBinding(mod.resumeKey());
        ClientTickEvents.START_CLIENT_TICK.register(client -> mod.onClientTick());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> mod.onClientStopping());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> mod.onWorldChange());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(mod::onWorldChange));
    }
}
