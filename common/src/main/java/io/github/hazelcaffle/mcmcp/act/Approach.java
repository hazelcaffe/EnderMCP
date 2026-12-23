package io.github.hazelcaffle.mcmcp.act;

import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.path.Goal;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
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

    private final McMcp mod;
    private final String what;
    private final Sight sight;
    private final PathOptions options;
    private final Entity entity;
    private Goal goal;
    private BlockPos entityWas;
    private Navigator navigator;
    private int misses;
    private int sinceRetarget;

    private Approach(McMcp mod, String what, Sight sight, Goal goal, Entity entity, PathOptions options) {
        this.mod = mod;
        this.what = what;
        this.sight = sight;
        this.goal = goal;
        this.entity = entity;
        this.options = options;
    }

    /** @param face only this side of the block, or null for any */
    public static Approach block(McMcp mod, LocalPlayer p, BlockPos pos, Direction face, String what, PathOptions options) {
        return new Approach(mod, what, q -> Aim.visiblePoint(q, pos, face), blockGoal(p, pos, face), null, options);
    }

    public static Approach spot(McMcp mod, String what, Sight sight, Goal goal, PathOptions options) {
        return new Approach(mod, what, sight, goal, null, options);
    }

    public static Approach entity(McMcp mod, Entity e, String what, PathOptions options) {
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
    public static Goal seeing(LocalPlayer p, BlockPos pos, EyeTest test) {
        Goal near = Goal.near(pos, 5);
        return new Goal() {
            @Override
            public boolean isReached(int x, int y, int z) {
                return pos.distToLowCornerSqr(x, y, z) < 36 && test.test(new Vec3(x + 0.5, y + p.getEyeHeight(), z + 0.5));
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
            return seen;
        }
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
