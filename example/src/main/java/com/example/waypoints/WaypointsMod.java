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
