package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.path.Goal;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Walks until something can be clicked from where the player stands. */
public final class Approach {
    /** Where to look right now to click the thing, or null while it is out of reach or hidden. */
    @FunctionalInterface
    public interface Sight { Vec3 from(LocalPlayer player); }

    private static final int MAX_MISSES = 3;
    private static final int MAX_LOST = 60;

    private final EnderMcp mod;
    private final String what;
    private final Sight sight;
    private final PathOptions options;
    private final Entity entity;
    private Goal goal;
    private BlockPos entityWas;
    private Navigator navigator;
    private int misses;
    private int lost;
    private boolean saw;
    private int sinceRetarget;

    private Approach(EnderMcp mod, String what, Sight sight, Goal goal, Entity entity, PathOptions options) {
        this.mod = mod;
        this.what = what;
        this.sight = sight;
        this.goal = goal;
        this.entity = entity;
        this.options = options;
    }

    /** @param face only this side of the block, or null for any */
    public static Approach block(EnderMcp mod, LocalPlayer p, BlockPos pos, Direction face, String what, PathOptions options) { return block(mod, p, pos, face, false, what, options); }

    /** @param sneak whether the player will sneak for the click */
    public static Approach block(EnderMcp mod, LocalPlayer p, BlockPos pos, Direction face, boolean sneak, String what, PathOptions options) {
        double reach = p.blockInteractionRange();
        return new Approach(mod, what, q -> Aim.visiblePoint(q, Aim.eye(q, sneak), pos, face, reach - 0.05),
                seeing(p, pos, sneak, eye -> Aim.visiblePoint(p, eye, pos, face, reach - 0.4) != null), null, options);
    }

    public static Approach spot(EnderMcp mod, String what, Sight sight, Goal goal, PathOptions options) {
        return new Approach(mod, what, sight, goal, null, options);
    }

    public static Approach entity(EnderMcp mod, Entity e, String what, PathOptions options) {
        return new Approach(mod, what, q -> Aim.visiblePoint(q, e), Goal.near(e.blockPosition(), 2), e, options);
    }

    /** A place from which the block can be clicked. */
    public static Goal blockGoal(LocalPlayer p, BlockPos pos, Direction face) {
        double reach = p.blockInteractionRange() - 0.4;
        return seeing(p, pos, eye -> Aim.visiblePoint(p, eye, pos, face, reach) != null);
    }

    @FunctionalInterface
    public interface EyeTest { boolean test(Vec3 eye); }

    /** A place near a block where a test of the eye position passes. */
    public static Goal seeing(LocalPlayer p, BlockPos pos, EyeTest test) { return seeing(p, pos, false, test); }

    /** @param sneak whether the player will sneak there, which lowers the eyes */
    public static Goal seeing(LocalPlayer p, BlockPos pos, boolean sneak, EyeTest test) {
        Goal near = Goal.near(pos, 5);
        return new Goal() {
            @Override
            public boolean isReached(int x, int y, int z) {
                return pos.distToLowCornerSqr(x, y, z) < 36 && test.test(new Vec3(x + 0.5, y + Aim.eyeHeight(p, sneak), z + 0.5));
            }

            @Override public double estimate(int x, int y, int z) { return near.estimate(x, y, z); }
        };
    }

    /** Returns the point to look at once the thing can be clicked, or null while still on the way. */
    public Vec3 tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (entity != null && entity.isRemoved()) throw new ToolException(what + " is gone");
        boolean steady = navigator == null || navigator.canPause(p);
        Vec3 seen = steady ? sight.from(p) : null;
        if (seen != null) {
            navigator = null;
            misses = 0;
            saw = true;
            return seen;
        }
        // In sight, then not, again and again: something about it changes with every step.
        if (saw && entity == null && ++lost > MAX_LOST) throw new ToolException("can't keep " + what + " in view");
        saw = false;
        if (entity != null && ++sinceRetarget >= 10 && steady && (entityWas == null || entityWas.distManhattan(entity.blockPosition()) > 1)) {
            goal = Goal.near(entity.blockPosition(), 2);
            navigator = null;
        }
        if (navigator == null) {
            if (entity != null) {
                entityWas = entity.blockPosition();
                sinceRetarget = 0;
            }
            navigator = new Navigator(mod, goal, options);
        }
        try {
            if (!navigator.tick(mc)) return null;
        } catch (ToolException e) {
            throw new ToolException("can't get to " + what + ": " + e.getMessage());
        }
        navigator = null;
        if (sight.from(p) == null) {
            if (++misses > MAX_MISSES) throw new ToolException("can't see " + what + " from any place that can be reached. Something is in the way");
            if (entity != null) goal = Goal.near(entity.blockPosition(), misses > 1 ? 0 : 1);
        }
        return null;
    }
}
