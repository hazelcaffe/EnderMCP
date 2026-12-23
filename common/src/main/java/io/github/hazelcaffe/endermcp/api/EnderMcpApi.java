package io.github.hazelcaffe.endermcp.api;

import io.github.hazelcaffe.endermcp.adapter.Adapters;

/** The entry point for other mods. Everything in this package is public API. Nothing outside of it is. */
public final class EnderMcpApi {
    /** Goes up when something in this package changes in a way that could break an adapter. */
    public static final int VERSION = 2;

    private EnderMcpApi() {}

    /**
     * Adds an adapter. It doesn't matter whether EnderMCP has initialised already. The tool list is fixed at the first
     * client tick, so register while mods are being initialised.
     *
     * @throws IllegalStateException if the tool list is fixed already
     */
    public static void registerAdapter(EnderMcpAdapter adapter) { Adapters.add(adapter); }
}
