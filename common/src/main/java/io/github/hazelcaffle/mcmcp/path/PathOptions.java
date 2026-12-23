package io.github.hazelcaffle.mcmcp.path;

/**
 * @param dig       may break blocks
 * @param pillar    how many blocks may be placed to climb up, or 0
 * @param maxFall   deepest fall onto solid ground, in blocks. Minecraft hurts the player above 3
 */
public record PathOptions(boolean dig, int pillar, int maxFall) {
    public static final PathOptions WALK = new PathOptions(false, 0, 3);
}
