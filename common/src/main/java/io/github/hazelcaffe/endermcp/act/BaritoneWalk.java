package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import net.minecraft.core.BlockPos;

/** Walks with Baritone instead of the built-in pathfinder, if the player has installed it and allows it in the config. */
public final class BaritoneWalk {
    private final Baritone baritone;
    private final Object goal;
    private final PathOptions options;
    private boolean running;
    private int idle;

    private BaritoneWalk(BlockPos target, int x, int z, int range, PathOptions options) throws ReflectiveOperationException {
        this.baritone = new Baritone();
        this.goal = target != null ? Baritone.goal("GoalNear", target, range) : Baritone.goal("GoalXZ", x, z);
        this.options = options;
    }

    /** Returns null if Baritone isn't there, isn't wanted or doesn't fit. A null target means any height at x, z. */
    public static BaritoneWalk create(EnderMcp mod, BlockPos target, int x, int z, int range, PathOptions options) {
        if (!mod.config().useBaritone) return null;
        try {
            return new BaritoneWalk(target, x, z, range, options);
        } catch (ClassNotFoundException e) {
            EnderMcp.LOG.warn("useBaritone is on, but Baritone has no {}. Install an \"api\" build that fits this Minecraft. Using the built-in pathfinder", e.getMessage());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            EnderMcp.LOG.warn("This version of Baritone can't be used. Using the built-in pathfinder", e);
        }
        return null;
    }

    /** Starts or goes on. Returns false once Baritone has stopped, at the goal or not. */
    public boolean tick() {
        try {
            if (!running) {
                running = true;
                idle = 0;
                baritone.setting("allowBreak").change(options.dig());
                baritone.setting("allowPlace").change(options.pillar() > 0);
                baritone.setting("allowParkourPlace").change(false);
                baritone.setting("allowWaterBucketFall").change(false);
                baritone.setting("maxFallHeightNoWater").change(options.maxFall());
                baritone.walk(goal);
                return true;
            }
            idle = baritone.isBusy() ? 0 : idle + 1;
            if (idle < 3) return true;
            stop();
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            EnderMcp.LOG.warn("Baritone failed. Using the built-in pathfinder", e);
            stop();
            return false;
        }
    }

    /** Stops Baritone and gives the player their settings back. */
    public void stop() {
        if (!running) return;
        running = false;
        baritone.stop();
    }
}
