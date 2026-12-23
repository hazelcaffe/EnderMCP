package io.github.hazelcaffe.endermcp.path;

/**
 * What the pathfinder knows about one block position.
 *
 * @param flags    the constants below
 * @param bottom   lowest point of the collision shape, from 0 to 1. Only meaningful with {@link #SOLID}
 * @param top      highest point of the collision shape, up to 1.5 for fences
 * @param digTicks how long breaking it takes with the best carried tool, or infinity if it must not be broken
 */
public record Cell(int flags, float bottom, float top, float digTicks) {
    /** Has a collision shape. */
    public static final int SOLID = 1;
    public static final int WATER = 1 << 1;
    public static final int LAVA = 1 << 2;
    /** Ladders, vines and the like. */
    public static final int CLIMB = 1 << 3;
    /** Hurts whoever touches it: fire, cactus, berry bushes, powder snow. */
    public static final int DANGER = 1 << 4;
    /** Hurts whoever stands on it: magma, campfires. */
    public static final int HOT_FLOOR = 1 << 5;
    /** A door or fence gate. It lets the player through along one axis only. */
    public static final int DOOR = 1 << 6;
    public static final int DOOR_OPEN = 1 << 7;
    /** Opens with a click, unlike iron doors. */
    public static final int DOOR_BY_HAND = 1 << 8;
    /** The door is passed along x. Otherwise along z. */
    public static final int DOOR_ALONG_X = 1 << 9;
    /** Falls when the block below it goes. */
    public static final int FALLS = 1 << 10;
    /** Slows the player down a lot. */
    public static final int SLOW = 1 << 11;
    /** The chunk isn't loaded, or the position is outside the world. */
    public static final int UNKNOWN = 1 << 12;
    /** Stepping in would take the player to another dimension. */
    public static final int PORTAL = 1 << 13;
    /** Can be walked through, but no block can be placed there: torches, rails, buttons. */
    public static final int FILLED = 1 << 14;

    public static final float NEVER = Float.POSITIVE_INFINITY;
    public static final Cell AIR = new Cell(0, 0, 0, 0);
    public static final Cell OUTSIDE = new Cell(UNKNOWN, 0, 0, NEVER);

    public boolean has(int flag) { return (flags & flag) != 0; }

    public boolean any(int mask) { return (flags & mask) != 0; }

    /** Collides with a player who walks through, apart from doors, which are handled on their own. */
    boolean blocks() { return (flags & (SOLID | DOOR | CLIMB)) == SOLID; }
}
