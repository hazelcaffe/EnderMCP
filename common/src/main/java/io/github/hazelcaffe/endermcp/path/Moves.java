package io.github.hazelcaffe.endermcp.path;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules for getting from one position to the next, as a survival player can. Costs are in ticks.
 *
 * <p>A position is the block that the player's feet are in. There are three ways to be somewhere: standing on something,
 * floating in water, or holding on to a ladder.
 */
public final class Moves {
    static final double WALK = 3.6;
    private static final double JUMP = 3;
    private static final double DOOR = 10;
    private static final double NEAR_DANGER = 8;
    private static final double SWIM = 9;
    private static final double DIVE = 16;
    private static final double CLIMB_UP = 8.5;
    private static final double CLIMB_DOWN = 6.7;
    private static final double PILLAR = 14;
    private static final double SLOW = 12;
    /** Highest edge a player walks up without jumping. */
    private static final float STEP = 0.6f;
    /** A jump reaches 1.25. */
    private static final float JUMP_HEIGHT = 1.2f;
    private static final float BODY = 1.8f;
    private static final int WATER_FALL = 20;
    private static final int AVOID = Cell.LAVA | Cell.DANGER | Cell.UNKNOWN | Cell.PORTAL;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] CORNERS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    enum Stance { STAND, SWIM, CLIMB }

    /** Receives each possible move. */
    interface Sink {
        void add(int x, int y, int z, float height, PathStep.Kind kind, double cost, List<BlockPos> breaks);
    }

    private final PathWorld world;
    private final PathOptions options;

    public Moves(PathWorld world, PathOptions options) {
        this.world = world;
        this.options = options;
    }

    private Cell cell(int x, int y, int z) { return world.cell(x, y, z); }

    /** How a player can be at this position, or null. */
    Stance stance(int x, int y, int z) {
        Cell c = cell(x, y, z);
        if (c.any(AVOID)) return null;
        if (c.has(Cell.CLIMB)) return Stance.CLIMB;
        if (c.has(Cell.WATER) && !c.blocks()) return Stance.SWIM;
        return Float.isNaN(floor(x, y, z)) ? null : Stance.STAND;
    }

    /** The height of the ground within this position, from 0 to just below 1, or NaN without any. */
    float floor(int x, int y, int z) {
        Cell c = cell(x, y, z);
        if (c.any(AVOID)) return Float.NaN;
        if (c.blocks()) return c.top() < 1 && !c.has(Cell.HOT_FLOOR) ? c.top() : Float.NaN;
        Cell below = cell(x, y - 1, z);
        if (!below.blocks() || below.top() < 1 || below.any(Cell.HOT_FLOOR | Cell.DANGER | Cell.LAVA)) return Float.NaN;
        return below.top() - 1;
    }

    /** Cost of making room for the player's body with the feet at y + height. 0 if there is room, infinity if impossible. */
    private double room(int x, int y, int z, float height, List<BlockPos> breaks) {
        double cost = 0;
        // From the top down, so that a digging player can see each block.
        if (height > 2 - BODY) cost += clear(x, y + 2, z, height + BODY - 2, breaks);
        cost += clear(x, y + 1, z, height + BODY - 1, breaks);
        Cell feet = cell(x, y, z);
        if (feet.any(AVOID)) return Double.POSITIVE_INFINITY;
        if (feet.blocks() && feet.top() > height) cost += dig(x, y, z, feet, breaks);
        // Fences reach into the block above them.
        Cell below = cell(x, y - 1, z);
        if (below.blocks() && below.top() - 1 > height) return Double.POSITIVE_INFINITY;
        return cost;
    }

    /** Cost of freeing the lower part of a position, up to a height. */
    private double clear(int x, int y, int z, float upTo, List<BlockPos> breaks) {
        Cell c = cell(x, y, z);
        if (c.any(AVOID)) return Double.POSITIVE_INFINITY;
        if (!c.blocks() || c.bottom() >= upTo - 1e-3) return 0;
        return dig(x, y, z, c, breaks);
    }

    private double dig(int x, int y, int z, Cell c, List<BlockPos> breaks) {
        if (!options.dig() || c.digTicks() == Cell.NEVER) return Double.POSITIVE_INFINITY;
        // Never open up a fluid.
        if (isFluid(x, y + 1, z) || isFluid(x + 1, y, z) || isFluid(x - 1, y, z) || isFluid(x, y, z + 1) || isFluid(x, y, z - 1)
                || cell(x, y - 1, z).has(Cell.LAVA)) return Double.POSITIVE_INFINITY;
        breaks.add(new BlockPos(x, y, z));
        double cost = c.digTicks() + 6;
        for (int up = 1; up <= 8 && cell(x, y + up, z).has(Cell.FALLS); up++) cost += cell(x, y + up, z).digTicks() + 12;
        return cost;
    }

    private boolean isFluid(int x, int y, int z) { return cell(x, y, z).any(Cell.LAVA | Cell.WATER); }

    /** Doors let the player in and out along one axis. Returns the extra cost, or infinity. */
    private double doors(int x, int y, int z, boolean alongX) {
        double cost = 0;
        for (int up = 0; up < 2; up++) {
            Cell c = cell(x, y + up, z);
            if (!c.has(Cell.DOOR)) continue;
            if (c.has(Cell.DOOR_ALONG_X) != alongX) return Double.POSITIVE_INFINITY;
            if (c.has(Cell.DOOR_OPEN)) continue;
            if (!c.has(Cell.DOOR_BY_HAND)) return Double.POSITIVE_INFINITY;
            cost = DOOR;
        }
        return cost;
    }

    private boolean isDoor(int x, int y, int z) { return cell(x, y, z).has(Cell.DOOR) || cell(x, y + 1, z).has(Cell.DOOR); }

    /** Extra cost of a position: slow ground, and anything next to it that would hurt after a small misstep. */
    private double extra(int x, int y, int z) {
        double cost = cell(x, y, z).has(Cell.SLOW) || cell(x, y - 1, z).has(Cell.SLOW) ? SLOW : 0;
        for (int[] s : SIDES)
            for (int up = -1; up <= 0; up++)
                if (cell(x + s[0], y + up, z + s[1]).any(Cell.LAVA | Cell.DANGER)) {
                    cost += NEAR_DANGER;
                    break;
                }
        return cost;
    }

    /**
     * Lists every move from a position with the given ground height.
     *
     * @param placed   how many blocks the path has placed so far
     * @param onPlaced whether the player stands on a block that the path has just placed, so the world doesn't show it yet
     */
    void from(int x, int y, int z, float height, int placed, boolean onPlaced, Sink out) {
        Stance stance = stance(x, y, z);
        // The start of a path can be an odd spot, such as the edge of a block. Treat it as standing.
        if (stance == null) stance = Stance.STAND;
        for (int[] s : SIDES) sideways(x, y, z, height, stance, s[0], s[1], out);
        if (stance == Stance.STAND) for (int[] c : CORNERS) diagonal(x, y, z, height, c[0], c[1], out);
        vertical(x, y, z, height, stance, placed, onPlaced, out);
    }

    private void sideways(int x, int y, int z, float height, Stance stance, int dx, int dz, Sink out) {
        int nx = x + dx, nz = z + dz;
        boolean alongX = dx != 0;
        double leave = doors(x, y, z, alongX);
        if (leave == Double.POSITIVE_INFINITY) return;
        float from = y + height;
        // Holding a ladder or floating, the player can pull up onto anything as high as the top of this block.
        float highest = stance == Stance.STAND ? from + JUMP_HEIGHT : y + 1.01f;

        boolean found = false;
        for (int ny = y + 1; ny >= y; ny--) {
            float ground = landing(nx, ny, nz, true);
            if (Float.isNaN(ground)) continue;
            float to = ny + ground;
            if (to > highest || to < from - STEP) continue;
            List<BlockPos> breaks = new ArrayList<>(0);
            double cost = WALK + leave;
            boolean jump = to - from > STEP;
            if (jump || to > y + 1 - 1e-3) {
                // Room above the head for the jump.
                cost += (jump ? JUMP : 0) + clear(x, y + 2, z, Math.min(1, to + BODY - (y + 2)), breaks);
                if (to + BODY > y + 3 + 1e-3) cost += clear(x, y + 3, z, to + BODY - (y + 3), breaks);
            }
            double door = doors(nx, ny, nz, alongX);
            if (jump && door > 0) continue;
            cost += door + room(nx, ny, nz, ground, breaks);
            if (cost == Double.POSITIVE_INFINITY) continue;
            boolean swim = cell(nx, ny, nz).has(Cell.WATER);
            if (swim) cost += swimCost(nx, ny, nz) - WALK;
            out.add(nx, ny, nz, ground, swim ? PathStep.Kind.SWIM : jump ? PathStep.Kind.JUMP : PathStep.Kind.WALK, cost + extra(nx, ny, nz), breaks);
            found = true;
        }
        if (!found) down(x, y, z, height, nx, nz, alongX, leave, out);
    }

    private double swimCost(int x, int y, int z) { return cell(x, y + 1, z).has(Cell.WATER) ? DIVE : SWIM; }

    /**
     * The ground height at a position for someone arriving there, or NaN. Water and ladders count as ground at 0.
     * While digging, a full block counts too if what's below it can be stood on.
     */
    private float landing(int x, int y, int z, boolean mayDig) {
        Stance s = stance(x, y, z);
        if (s == Stance.STAND) return floor(x, y, z);
        if (s != null) return 0;
        Cell c = cell(x, y, z);
        if (!mayDig || !options.dig() || !c.blocks() || c.any(AVOID)) return Float.NaN;
        Cell below = cell(x, y - 1, z);
        return below.blocks() && below.top() == 1 && !below.any(Cell.HOT_FLOOR | Cell.DANGER) ? 0 : Float.NaN;
    }

    /** Over an edge. */
    private void down(int x, int y, int z, float height, int nx, int nz, boolean alongX, double leave, Sink out) {
        List<BlockPos> breaks = new ArrayList<>(0);
        if (isDoor(nx, y, nz) && doors(nx, y, nz, alongX) == Double.POSITIVE_INFINITY) return;
        double cost = WALK + leave + room(nx, y, nz, height, breaks);
        if (cost == Double.POSITIVE_INFINITY) return;
        fall(nx, y, nz, y + height, cost, breaks, out);
    }

    /** Drops down a column whose top part is free. */
    private void fall(int x, int y, int z, float from, double cost, List<BlockPos> breaks, Sink out) {
        for (int ny = y - 1; ny >= y - WATER_FALL; ny--) {
            Cell c = cell(x, ny, z);
            if (c.any(AVOID)) return;
            if (ny == y - 1 && c.blocks() && c.top() == 1) {
                // While digging, the first block in the way can go.
                cost += dig(x, ny, z, c, breaks);
                if (cost == Double.POSITIVE_INFINITY) return;
            }
            float ground = landing(x, ny, z, ny == y - 1);
            if (Float.isNaN(ground)) {
                if (c.has(Cell.DOOR) || c.blocks() && ny != y - 1) return;
                continue;
            }
            float drop = from - (ny + ground);
            boolean water = c.has(Cell.WATER);
            if (!water && drop > options.maxFall() + 0.01f) return;
            boolean shortStep = drop <= STEP;
            out.add(x, ny, z, ground, water ? PathStep.Kind.SWIM : shortStep ? PathStep.Kind.WALK : PathStep.Kind.FALL,
                    cost + 1 + 1.5 * drop + (water ? SWIM - WALK : 0) + extra(x, ny, z), breaks);
            return;
        }
    }

    private void diagonal(int x, int y, int z, float height, int dx, int dz, Sink out) {
        int nx = x + dx, nz = z + dz;
        float ground = floor(nx, y, nz);
        int ny = y;
        if (stance(nx, y, nz) != Stance.STAND || Math.abs(ground - height) > STEP) return;
        if (isDoor(x, y, z) || isDoor(nx, ny, nz)) return;
        // Both blocks beside the line must be free, and harmless.
        for (int side = 0; side < 2; side++) {
            int sx = side == 0 ? nx : x, sz = side == 0 ? z : nz;
            if (isDoor(sx, y, sz) || cell(sx, y - 1, sz).any(Cell.LAVA | Cell.DANGER | Cell.HOT_FLOOR)) return;
            float h = Math.max(ground, height);
            Cell feet = cell(sx, y, sz), head = cell(sx, y + 1, sz);
            if (feet.any(AVOID) || head.any(AVOID) || feet.blocks() && feet.top() > h || head.blocks() && head.bottom() < h + BODY - 1) return;
            if (cell(sx, y - 1, sz).blocks() && cell(sx, y - 1, sz).top() - 1 > h) return;
        }
        for (int up = 1; up <= 2; up++) {
            Cell c = cell(nx, ny + up, nz);
            if (c.any(AVOID) || c.blocks() && c.bottom() < ground + BODY - up) return;
        }
        out.add(nx, ny, nz, ground, PathStep.Kind.WALK, WALK * Math.sqrt(2) + extra(nx, ny, nz), List.of());
    }

    private void vertical(int x, int y, int z, float height, Stance stance, int placed, boolean onPlaced, Sink out) {
        Cell above = cell(x, y + 1, z), below = cell(x, y - 1, z);
        if (stance != Stance.STAND) {
            boolean swim = stance == Stance.SWIM;
            if (above.any(Cell.CLIMB | Cell.WATER) && !above.any(AVOID) && !above.blocks()) {
                Cell head = cell(x, y + 2, z);
                if (!head.any(AVOID) && (!head.blocks() || head.bottom() >= BODY - 1))
                    out.add(x, y + 1, z, 0, above.has(Cell.CLIMB) ? PathStep.Kind.CLIMB : PathStep.Kind.SWIM, swim ? SWIM : CLIMB_UP, List.of());
            }
            if (below.any(Cell.CLIMB | Cell.WATER) && !below.any(AVOID) && !below.blocks())
                out.add(x, y - 1, z, 0, below.has(Cell.CLIMB) ? PathStep.Kind.CLIMB : PathStep.Kind.SWIM, swim ? DIVE : CLIMB_DOWN, List.of());
            else if (stance == Stance.CLIMB && !below.blocks()) fall(x, y, z, y, 2, new ArrayList<>(0), out);
            return;
        }
        // Down a ladder that starts below the feet, or through a scaffolding.
        if (below.has(Cell.CLIMB) && !below.any(AVOID)) out.add(x, y - 1, z, 0, PathStep.Kind.CLIMB, CLIMB_DOWN, List.of());
        boolean onBlock = height == 0 && below.blocks() && below.top() == 1;
        if (options.dig() && onBlock) fall(x, y, z, y, 4, new ArrayList<>(1), out);
        if (placed < options.pillar() && (onBlock || onPlaced) && cell(x, y, z).flags() == 0 && !new BlockPos(x, y, z).equals(options.keepFree())) {
            List<BlockPos> breaks = new ArrayList<>(1);
            double cost = clear(x, y + 2, z, 1, breaks);
            if (cost < Double.POSITIVE_INFINITY && !cell(x, y + 1, z).blocks()) out.add(x, y + 1, z, 0, PathStep.Kind.PILLAR, cost + PILLAR, breaks);
        }
    }
}
