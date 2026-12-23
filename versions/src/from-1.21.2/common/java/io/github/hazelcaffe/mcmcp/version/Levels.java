package io.github.hazelcaffe.mcmcp.version;

import net.minecraft.world.level.LevelHeightAccessor;

/** The upper ends of a world. Since 1.21.2 Minecraft's own methods include the last block, before that they did not. */
public final class Levels {
    private Levels() {}

    public static int maxBuildHeight(LevelHeightAccessor level) { return level.getMaxY() + 1; }
    public static int maxSection(LevelHeightAccessor level) { return level.getMaxSectionY() + 1; }
}
