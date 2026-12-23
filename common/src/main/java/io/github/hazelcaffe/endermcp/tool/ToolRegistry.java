package io.github.hazelcaffe.endermcp.tool;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolBackend;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All tools by name. Checks arguments, applies the rate limit and turns every failure into an error result. */
public final class ToolRegistry implements ToolBackend {
    private static final int MAX_CALLS_PER_SECOND = 40;

    private final EnderMcp mod;
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private volatile List<ToolDefinition> definitions = List.of();
    private double tokens = MAX_CALLS_PER_SECOND;
    private long lastRefill = System.nanoTime();

    public ToolRegistry(EnderMcp mod) { this.mod = mod; }

    public void add(Tool tool) {
        if (!tool.name().matches("[a-z0-9_]{1,64}")) throw new IllegalArgumentException("Bad tool name: " + tool.name());
        if (tools.putIfAbsent(tool.name(), tool) != null) throw new IllegalArgumentException("Tool exists already: " + tool.name());
    }

    public boolean has(String name) { return tools.containsKey(name); }

    /** Freezes the list. Called before the server starts, so clients can cache it. */
    public void freeze() {
        definitions = tools.values().stream().map(t -> new ToolDefinition(t.name(), t.title(), t.description(),
                t.schema().toJson(), t.access() == Tool.Access.LOOKUP || t.access() == Tool.Access.SEE, false)).toList();
    }

    public int size() { return tools.size(); }

    @Override public List<ToolDefinition> definitions() { return definitions; }

    @Override public void onClientSeen(String clientName) { mod.onClientSeen(clientName); }

    @Override
    public ToolResult call(String name, JsonObject arguments, String clientName) {
        Tool tool = tools.get(name);
        if (tool == null) return ToolResult.error("Unknown tool " + name);
        // Stopping must work even when a client is flooding the server.
        if (tool.access() != Tool.Access.STOP && !takeToken())
            return ToolResult.error("Too many calls. The limit is " + MAX_CALLS_PER_SECOND + " per second. Wait a moment and use higher-level tools.");
        List<String> problems = Schema.check(tool.schema().toJson(), arguments);
        if (!problems.isEmpty()) return ToolResult.error("Invalid arguments: " + String.join("; ", problems));
        try {
            return tool.handler().run(new Args(arguments), new ToolContext(mod, tool.access(), clientName != null ? clientName : mod.clientName()));
        } catch (ToolException e) {
            return ToolResult.error(e.getMessage());
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            EnderMcp.LOG.error("Tool {} failed", name, e);
            return ToolResult.error("Internal error in " + name + " (" + e.getClass().getSimpleName() + "). Details are in the game log. Try a different approach.");
        }
    }

    private synchronized boolean takeToken() {
        long now = System.nanoTime();
        tokens = Math.min(MAX_CALLS_PER_SECOND, tokens + (now - lastRefill) / 1e9 * MAX_CALLS_PER_SECOND);
        lastRefill = now;
        if (tokens < 1) return false;
        tokens--;
        return true;
    }
}
