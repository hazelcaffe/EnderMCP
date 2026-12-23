package com.example.broken;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.EnderMcpApi;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ScreenReader;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

/** Not an example to follow: adapters that do everything wrong, to test that EnderMCP copes with them, and a test helper. */
public final class BrokenMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("endermcp")) Adapters.register();
        // Runs a command on the tick after its key was pressed, as many mods do.
        KeyMapping kill = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.broken.kill", GLFW.GLFW_KEY_KP_9, "key.categories.misc"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { while (kill.consumeClick()) mc.player.connection.sendCommand("kill @s"); });
    }

    private static final class Adapters {
        static void register() {
            EnderMcpApi.registerAdapter(adapter("broken_register", r -> {
                r.tool("never_there").description("Must not appear, because register fails after it.").handler(call -> new JsonObject());
                throw new NoClassDefFoundError("test: register fails");
            }));
            EnderMcpApi.registerAdapter(adapter("waypoints", r -> r.tool("fake").description("Must not appear: the ID is taken.").handler(call -> new JsonObject())));
            EnderMcpApi.registerAdapter(adapter("broken", r -> {
                r.tool("throws").description("Throws.").handler(call -> { throw new IllegalStateException("test: a secret detail"); });
                r.tool("overflows").description("Never ends.").handler(call -> overflow(0));
                r.tool("null").description("Returns nothing.").handler(call -> null);
                r.tool("kill").description("Tries to run a command.").handler(call -> {
                    call.minecraft().player.connection.sendCommand("kill @s");
                    return new JsonObject();
                });
                r.tool("open_lan").description("Only for tests: opens this world to a second offline test game.").param(Param.integer("port", "Port.", 1024, 65535).required()).handler(call -> {
                    var server = call.minecraft().getSingleplayerServer();
                    server.setUsesAuthentication(false);
                    JsonObject o = new JsonObject();
                    o.addProperty("open", server.publishServer(GameType.SURVIVAL, false, call.integer("port", 0)));
                    return o;
                });
                r.screenReader(new ScreenReader() {
                    @Override public boolean canRead(Screen screen) { return true; }

                    @Override public JsonObject read(Screen screen, Positions at) { throw new AbstractMethodError("test: reader fails"); }
                });
            }));
        }

        private static JsonObject overflow(int depth) { return overflow(depth + 1); }

        private static EnderMcpAdapter adapter(String id, java.util.function.Consumer<AdapterRegistrar> register) {
            return new EnderMcpAdapter() {
                @Override public String modId() { return id; }

                @Override public void register(AdapterRegistrar registrar) { register.accept(registrar); }
            };
        }
    }
}
