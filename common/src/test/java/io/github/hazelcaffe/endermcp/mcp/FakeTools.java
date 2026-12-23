package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonObject;

import java.util.List;

/** Two tiny tools for protocol tests. */
final class FakeTools implements ToolBackend {
    String lastClient = "unset";
    int calls;

    @Override public List<ToolDefinition> definitions() {
        return List.of(
                new ToolDefinition("echo", "Echo", "Echoes text.", Schema.object().require("text", Schema.string("Text")).toJson(), true, false),
                new ToolDefinition("boom", "Boom", "Always fails.", Schema.object().toJson(), false, true));
    }

    @Override public ToolResult call(String name, JsonObject arguments, String clientName) {
        calls++;
        return name.equals("boom") ? ToolResult.error("It failed. Try echo.") : ToolResult.json(arguments);
    }

    @Override public void onClientSeen(String clientName) { lastClient = clientName; }
}
