package io.github.hazelcaffe.endermcp.path;

import net.minecraft.core.BlockPos;

import java.util.List;

/** Where a path should end. */
public interface Goal {
    /** Whether standing at this position is good enough. */
    boolean isReached(int x, int y, int z);

    /** A guess, never too high, of the ticks needed to get there. */
    double estimate(int x, int y, int z);

    /** Extra ticks that this position costs compared to a better one. The search weighs them against a longer way. */
    default double handicap(int x, int y, int z) { return 0; }

    /** Within a distance of a block, measured between block positions. 0 means exactly there. */
    static Goal near(BlockPos target, int range) {
        return new Goal() {
            @Override public boolean isReached(int x, int y, int z) {
                return target.distToLowCornerSqr(x, y, z) <= (double) range * range;
            }

            @Override public double estimate(int x, int y, int z) {
                return Math.max(0, cost(x - target.getX(), target.getY() - y, z - target.getZ()) - range * 1.5 * Moves.WALK);
            }
        };
    }

    /** Any height at a column. */
    static Goal column(int tx, int tz, int range) {
        return new Goal() {
            @Override public boolean isReached(int x, int y, int z) {
                return (long) (x - tx) * (x - tx) + (long) (z - tz) * (z - tz) <= (long) range * range;
            }

            @Override public double estimate(int x, int y, int z) {
                return Math.max(0, cost(x - tx, 0, z - tz) - range * 1.5 * Moves.WALK);
            }
        };
    }

    /** Whichever of several goals is cheapest to reach. */
    static Goal any(List<Goal> goals) {
        if (goals.size() == 1) return goals.getFirst();
        return new Goal() {
            @Override public boolean isReached(int x, int y, int z) {
                for (Goal g : goals) if (g.isReached(x, y, z)) return true;
                return false;
            }

            @Override public double estimate(int x, int y, int z) {
                double best = Double.POSITIVE_INFINITY;
                for (Goal g : goals) best = Math.min(best, g.estimate(x, y, z));
                return best;
            }

            @Override public double handicap(int x, int y, int z) {
                double best = Double.POSITIVE_INFINITY;
                for (Goal g : goals) if (g.isReached(x, y, z)) best = Math.min(best, g.handicap(x, y, z));
                return best;
            }
        };
    }

    private static double cost(int dx, int up, int dz) {
        int a = Math.abs(dx), b = Math.abs(dz);
        double flat = (Math.max(a, b) + (Math.sqrt(2) - 1) * Math.min(a, b)) * Moves.WALK;
        return flat + (up > 0 ? up * 2 : -up * 1.5);
    }
}
