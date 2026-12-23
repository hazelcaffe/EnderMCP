package com.example.broken;

import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.api.AdapterRegistrar;
import io.github.hazelcaffle.mcmcp.api.McMcpAdapter;
import io.github.hazelcaffle.mcmcp.api.McMcpApi;
import io.github.hazelcaffle.mcmcp.api.ScreenReader;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Not an example to follow: adapters that do everything wrong, to test that mc-mcp copes with them. */
public final class BrokenMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("mcmcp")) Adapters.register();
    }

    private static final class Adapters {
        static void register() {
            McMcpApi.registerAdapter(adapter("broken_register", r -> {
                r.tool("never_there").description("Must not appear, because register fails after it.").handler(call -> new JsonObject());
                throw new NoClassDefFoundError("test: register fails");
            }));
            McMcpApi.registerAdapter(adapter("waypoints", r -> r.tool("fake").description("Must not appear: the ID is taken.").handler(call -> new JsonObject())));
            McMcpApi.registerAdapter(adapter("broken", r -> {
                r.tool("throws").description("Throws.").handler(call -> { throw new IllegalStateException("test: a secret detail"); });
                r.tool("overflows").description("Never ends.").handler(call -> overflow(0));
                r.tool("null").description("Returns nothing.").handler(call -> null);
                r.tool("kill").description("Tries to run a command.").handler(call -> {
                    call.minecraft().player.connection.sendCommand("kill @s");
                    return new JsonObject();
                });
                r.screenReader(new ScreenReader() {
                    @Override public boolean canRead(Screen screen) { return true; }

                    @Override public JsonObject read(Screen screen, Positions at) { throw new AbstractMethodError("test: reader fails"); }
                });
            }));
        }

        private static JsonObject overflow(int depth) { return overflow(depth + 1); }

        private static McMcpAdapter adapter(String id, java.util.function.Consumer<AdapterRegistrar> register) {
            return new McMcpAdapter() {
                @Override public String modId() { return id; }

                @Override public void register(AdapterRegistrar registrar) { register.accept(registrar); }
            };
        }
    }
}
