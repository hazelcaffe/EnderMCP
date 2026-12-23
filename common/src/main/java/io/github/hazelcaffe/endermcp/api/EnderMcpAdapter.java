package io.github.hazelcaffe.endermcp.api;

/**
 * What another mod implements to add its own tools and screen readers. See docs/ADAPTERS.md for a complete example.
 *
 * <p>Pass an instance to {@link EnderMcpApi#registerAdapter} while your client mod initialises, and only if the mod
 * {@code endermcp} is loaded.
 */
public interface EnderMcpAdapter {
    /**
     * Your mod ID. Every tool name starts with it, so two mods can't get in each other's way.
     */
    String modId();

    /**
     * Registers the tools and screen readers. Called once on the client thread, shortly before the MCP server starts.
     * No world is open then. If this throws, nothing of this adapter is used.
     */
    void register(AdapterRegistrar registrar);
}
