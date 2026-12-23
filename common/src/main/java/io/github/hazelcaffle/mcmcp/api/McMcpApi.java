package io.github.hazelcaffle.mcmcp.api;

import io.github.hazelcaffle.mcmcp.adapter.Adapters;

/** The entry point for other mods. Everything in this package is public API. Nothing outside of it is. */
public final class McMcpApi {
    /** Goes up when something in this package changes in a way that could break an adapter. */
    public static final int VERSION = 1;

    private McMcpApi() {}

    /**
     * Adds an adapter. It doesn't matter whether mc-mcp has initialised already. The tool list is fixed at the first
     * client tick, so register while mods are being initialised.
     *
     * @throws IllegalStateException if the tool list is fixed already
     */
    public static void registerAdapter(McMcpAdapter adapter) { Adapters.add(adapter); }
}
