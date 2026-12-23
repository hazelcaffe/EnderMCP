package com.example.waypoints;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.EnderMcpApi;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ScreenReader;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;

import java.util.Map;

/** Teaches EnderMCP about waypoints. Only this class refers to EnderMCP. */
final class WaypointsAdapter implements EnderMcpAdapter {
    static void register() { EnderMcpApi.registerAdapter(new WaypointsAdapter()); }

    @Override public String modId() { return "waypoints"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        // The AI sees this tool as waypoints_list.
        registrar.tool("list")
                .description("List the saved waypoints with their coordinates. Pass the coordinates to goto to walk there.")
                .readOnly()
                .handler(call -> list());

        registrar.tool("save")
                .description("Save a waypoint. Without coordinates it is saved where the player stands. Returns all waypoints.")
                .param(Param.string("name", "Name of the place, up to 30 characters.").required())
                .param(Param.integer("x", "Block X.", -30_000_000, 30_000_000))
                .param(Param.integer("y", "Block Y.", -2048, 2047))
                .param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000))
                .handler(WaypointsAdapter::save);

        registrar.tool("open")
                .description("Open the waypoint list on the player's screen. Read it with read_screen.")
                .handler(call -> {
                    call.minecraft().setScreen(new WaypointScreen());
                    return list();
                });

        registrar.screenReader(new WaypointScreenReader());
    }

    private static JsonElement save(ToolCall call) throws AdapterException {
        String name = call.string("name", "").strip();
        if (name.isEmpty() || name.length() > 30) throw new AdapterException("The name must have 1 to 30 characters.");
        BlockPos here = call.minecraft().player.blockPosition();
        WaypointsMod.WAYPOINTS.put(name, new BlockPos(call.integer("x", here.getX()), call.integer("y", here.getY()), call.integer("z", here.getZ())));
        return list();
    }

    private static JsonObject list() {
        JsonObject result = new JsonObject();
        JsonArray all = new JsonArray();
        for (Map.Entry<String, BlockPos> e : WaypointsMod.WAYPOINTS.entrySet()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", e.getKey());
            o.addProperty("x", e.getValue().getX());
            o.addProperty("y", e.getValue().getY());
            o.addProperty("z", e.getValue().getZ());
            all.add(o);
        }
        result.add("waypoints", all);
        return result;
    }

    /** WaypointScreen draws its rows by hand, so read_screen alone would only find text and no buttons. */
    private static final class WaypointScreenReader implements ScreenReader {
        @Override public boolean canRead(Screen screen) { return screen instanceof WaypointScreen; }

        @Override
        public JsonObject read(Screen screen, Positions at) {
            WaypointScreen s = (WaypointScreen) screen;
            JsonArray rows = new JsonArray();
            int i = 0;
            for (String name : WaypointsMod.WAYPOINTS.keySet()) {
                JsonObject row = new JsonObject();
                row.addProperty("name", name);
                row.addProperty("selected", name.equals(s.selected()));
                // The middle of the row, as a position that works with click_at.
                row.addProperty("x", at.x(s.rowX() + WaypointScreen.ROW_WIDTH / 2.0));
                row.addProperty("y", at.y(s.rowY(i++) + WaypointScreen.ROW_HEIGHT / 2.0));
                rows.add(row);
            }
            JsonObject result = new JsonObject();
            result.addProperty("help", "Click a row with click_at to select that waypoint.");
            result.add("rows", rows);
            return result;
        }
    }
}
