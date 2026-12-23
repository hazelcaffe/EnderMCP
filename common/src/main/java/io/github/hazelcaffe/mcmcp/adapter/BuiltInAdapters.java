package io.github.hazelcaffe.mcmcp.adapter;

import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.act.Baritone;
import io.github.hazelcaffe.mcmcp.adapter.baritone.BaritoneAdapter;
import io.github.hazelcaffe.mcmcp.adapter.jei.JeiAdapter;
import io.github.hazelcaffe.mcmcp.platform.Platform;

/** The adapters that come with mc-mcp. Each one is only touched when its mod is there. */
public final class BuiltInAdapters {
    private BuiltInAdapters() {}

    public static void add(Platform platform) {
        if (platform.isModLoaded("jei")) Adapters.addBuiltIn("jei", () -> new JeiAdapter());
        if (Baritone.isUsable()) Adapters.addBuiltIn("baritone", () -> new BaritoneAdapter());
        // On NeoForge and Forge, Baritone spells its mod ID like this.
        else if (platform.isModLoaded("baritone") || platform.isModLoaded("baritoe"))
            McMcp.LOG.warn("This build of Baritone can't be used by other mods. Install its \"api\" build, whose file name starts with baritone-api");
    }
}
