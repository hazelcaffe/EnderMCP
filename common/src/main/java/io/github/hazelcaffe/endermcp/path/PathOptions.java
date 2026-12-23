package io.github.hazelcaffe.endermcp.path;

import net.minecraft.core.BlockPos;

import java.util.function.LongConsumer;

/**
 * @param dig       may break blocks
 * @param pillar    how many blocks may be placed to climb up, or 0
 * @param maxFall   deepest fall onto solid ground, in blocks. Minecraft hurts the player above 3
 * @param onPillar  told where each block was placed to climb up, as {@code BlockPos.asLong}, or null
 * @param keepFree  where no block may be placed to climb up, or null
 */
public record PathOptions(boolean dig, int pillar, int maxFall, LongConsumer onPillar, BlockPos keepFree) {
    public PathOptions(boolean dig, int pillar, int maxFall) { this(dig, pillar, maxFall, null, null); }

    public PathOptions tellingPillars(LongConsumer onPillar) { return new PathOptions(dig, pillar, maxFall, onPillar, keepFree); }

    public PathOptions keeping(BlockPos free) { return new PathOptions(dig, pillar, maxFall, onPillar, free); }

    public PathOptions withPillar(int blocks) { return new PathOptions(dig, blocks, maxFall, onPillar, keepFree); }

    public static final PathOptions WALK = new PathOptions(false, 0, 3);
}
