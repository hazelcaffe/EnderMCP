# Adapters

An adapter teaches EnderMCP about your mod. It can do three things:

- **Tools**: add MCP tools of your own, such as `yourmod_open_map`.
- **Reserved keys**: keys of your mod that `press_key` must refuse, because the player should decide.
- **A hint**: one sentence that the AI reads as soon as it connects, so it knows that your tools exist and when to use them.
- **Screen readers**: explain screens that `read_screen` can't understand by itself, such as ones drawn by hand.

You often don't need one. Blocks, items, entities, tags, recipes, and screens made of slots and widgets work without any
adapter.

## Setup

Add the EnderMCP jar for your loader to the compile classpath only. Don't bundle it. With Fabric Loom:

```groovy
dependencies {
    modCompileOnly files('libs/endermcp-fabric-1.21.1-0.2.0.jar')
}
```

With ModDevGradle or ForgeGradle use `compileOnly` and the jar for that loader. The API is the package
`io.github.hazelcaffe.endermcp.api`. Nothing outside of it is meant for other mods.

Register the adapter while your client mod initialises, and only if the mod `endermcp` is loaded. Keep everything that uses
the API in a class of its own, so that your mod also runs without EnderMCP. The tool list is fixed at the first client tick.

## A complete example

This is a small Fabric mod that remembers places. Its code is in [`example/`](../example), every build compiles it, and the
in-game tests use it. On NeoForge and Forge only the entry point differs: check `ModList.get().isLoaded("endermcp")` in the
client part of your mod class.

The mod itself:

```java
package com.example.waypoints;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.TreeMap;

/** A tiny mod that remembers places. */
public final class WaypointsMod implements ClientModInitializer {
    static final Map<String, BlockPos> WAYPOINTS = new TreeMap<>();

    @Override
    public void onInitializeClient() {
        // The check comes first, so that no EnderMCP class is loaded when it isn't installed.
        if (FabricLoader.getInstance().isModLoaded("endermcp")) WaypointsAdapter.register();
    }
}
```

A screen without any widgets:

```java
package com.example.waypoints;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Draws everything itself and has no widgets, like many screens of real mods. */
final class WaypointScreen extends Screen {
    static final int ROW_WIDTH = 160, ROW_HEIGHT = 14;
    private String selected;

    WaypointScreen() { super(Component.literal("Waypoints")); }

    String selected() { return selected; }

    int rowX() { return (width - ROW_WIDTH) / 2; }

    int rowY(int row) { return 40 + row * (ROW_HEIGHT + 2); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 20, 0xFFFFFF);
        int row = 0;
        for (String name : WaypointsMod.WAYPOINTS.keySet()) {
            int y = rowY(row++);
            g.fill(rowX(), y, rowX() + ROW_WIDTH, y + ROW_HEIGHT, name.equals(selected) ? 0xFF2E7D32 : 0xFF444444);
            g.drawString(font, name, rowX() + 4, y + 3, 0xFFFFFF);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        List<String> names = List.copyOf(WaypointsMod.WAYPOINTS.keySet());
        for (int i = 0; i < names.size(); i++) {
            if (x >= rowX() && x < rowX() + ROW_WIDTH && y >= rowY(i) && y < rowY(i) + ROW_HEIGHT) {
                selected = names.get(i);
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }
}
```

The adapter:

```java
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
```

The AI now has the tools `waypoints_list`, `waypoints_save` and `waypoints_open`. When the screen is open, `read_screen`
contains this as well:

```json
"waypoints": {
  "help": "Click a row with click_at to select that waypoint.",
  "rows": [ { "name": "home", "selected": false, "x": 512, "y": 75 } ]
}
```

## Rules

- **Threads**: handlers and screen readers run on the client thread. Be quick, or the game stutters. EnderMCP logs a warning
  when a handler takes more than 100 ms.
- **Names**: your mod ID is put in front of each tool name, with `-` replaced by `_`. Names have lower-case letters, digits
  and underscores.
- **Arguments** are checked against your parameters before the handler runs. Wrong calls never reach you.
- **Expected problems**: throw `AdapterException` with a message that says what went wrong and what to try instead. The AI
  reads it.
- **Unexpected problems**: anything else you throw is caught and logged. The AI is told that your tool failed, and nothing
  else breaks. If `register` throws, nothing of the adapter is used.
- **Actions**: a tool without `readOnly()` is refused while AI control is off and while a task is running. During the call,
  commands, chat messages and links that your code sends are blocked. This protects the player's approval prompt, so
  don't offer a way around it.
- **Long actions**: finish the tool with `task(...)` instead of `handler(...)` and return an
  [`AdapterTask`](../common/src/main/java/io/github/hazelcaffe/endermcp/api/AdapterTask.java). It is asked on every tick until
  it says how it ended. The AI can watch and cancel it like any other task, and the panic key stops it.
- **Read-only tools** still work while the player has paused the AI. Use `readOnly()` only if nothing changes.
- **Untrusted text**: if you return text that other players can write, end the field name with `_untrusted`.
- **Size**: results over 100,000 characters are refused.
- **Descriptions** are written for an AI. Say what the tool does, when to use it and what it returns.

A larger example is EnderMCP's own [JEI adapter](../common/src/main/java/io/github/hazelcaffe/endermcp/adapter/jei/JeiAdapter.java),
which uses the same API. The adapters in [`compat/`](../compat) do too, for Applied Energistics 2, Create, Litematica and
others. They also use parts of EnderMCP outside of the API, which other mods shouldn't.
