package io.github.hazelcaffe.mcmcp.path;

import java.util.function.LongConsumer;

/**
 * @param dig       may break blocks
 * @param pillar    how many blocks may be placed to climb up, or 0
 * @param maxFall   deepest fall onto solid ground, in blocks. Minecraft hurts the player above 3
 * @param onPillar  told where each block was placed to climb up, as {@code BlockPos.asLong}, or null
 */
public record PathOptions(boolean dig, int pillar, int maxFall, LongConsumer onPillar) {
    public PathOptions(boolean dig, int pillar, int maxFall) { this(dig, pillar, maxFall, null); }

    public PathOptions tellingPillars(LongConsumer onPillar) { return new PathOptions(dig, pillar, maxFall, onPillar); }

    public static final PathOptions WALK = new PathOptions(false, 0, 3);
}
