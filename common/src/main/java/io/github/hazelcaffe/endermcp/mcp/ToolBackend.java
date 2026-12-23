package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonObject;

import java.util.List;

/** The protocol layer's view of the tools. Keeps HTTP and JSON-RPC code free of Minecraft. */
public interface ToolBackend {
    /** Tool definitions in a fixed order. */
    List<ToolDefinition> definitions();

    /** Runs a tool. Called on an HTTP thread. Must return an error result instead of throwing. */
    ToolResult call(String name, JsonObject arguments, String clientName);

    /** Called for every authenticated request, so the game can show who is connected. */
    default void onClientSeen(String clientName) {}

    record ToolDefinition(String name, String title, String description, JsonObject inputSchema,
                          boolean readOnly, boolean destructive) {}
}
