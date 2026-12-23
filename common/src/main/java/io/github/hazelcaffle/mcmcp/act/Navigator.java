package io.github.hazelcaffle.mcmcp.act;

import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.game.Describe;
import io.github.hazelcaffle.mcmcp.path.Cell;
import io.github.hazelcaffle.mcmcp.path.Goal;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import io.github.hazelcaffle.mcmcp.path.PathSearch;
import io.github.hazelcaffle.mcmcp.path.PathStep;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Gets the player to a goal: searches a path, walks it, and searches again when the world changes or the player gets stuck. */
public final class Navigator {
    private static final long SEARCH_NANOS = 6_000_000;
    private static final int MAX_FRUITLESS = 4;

    private final McMcp mod;
    private final PathOptions options;
    private final Predicate<BlockPos> mustStay;
    private final BiConsumer<BlockPos, Block> onBroken;
    private Goal goal;
    private PathSearch search;
    private Walker walker;
    private BlockPos start;
    private float startHeight;
    private boolean complete;
    private double bestEstimate = Double.MAX_VALUE;
    private int fruitless;
    private int airborne;
    private int noAir;

    /**
     * @param mustStay positions that may never be dug
     * @param onBroken told about each block that was dug on the way
     */
    public Navigator(McMcp mod, Goal goal, PathOptions options, Predicate<BlockPos> mustStay, BiConsumer<BlockPos, Block> onBroken) {
        this.mod = mod;
        this.goal = goal;
        this.options = options;
        this.mustStay = mustStay;
        this.onBroken = onBroken;
    }

    public Navigator(McMcp mod, Goal goal, PathOptions options) { this(mod, goal, options, p -> false, (pos, block) -> {}); }

    /** Replaces the goal, for one that moves. The current path is dropped at the next good moment. */
    public void retarget(Goal goal) {
        this.goal = goal;
        bestEstimate = Double.MAX_VALUE;
        fruitless = 0;
        complete = false;
        walker = null;
        search = null;
    }

    /** Whether the player could stop here without falling or leaving something half done. */
    public boolean canPause(LocalPlayer p) { return walker == null || walker.canPause(p); }

    /** Returns true once the goal is reached. Throws with a reason if it can't be. */
    public boolean tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        mod.controls().take();
        if (p.isPassenger()) throw new ToolException("the player is riding " + Describe.id(p.getVehicle()) + ". Get off first with press_key sneak");
        if (p.isSleeping()) throw new ToolException("the player is in bed. Get up first with close_screen");
        if (p.getAbilities().flying) {
            // Same as pressing jump twice in creative mode.
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }
        if (p.getAirSupply() < 40 && p.isUnderWater()) {
            if (++noAir > 100) throw new ToolException("the player is running out of air");
            mod.controls().jump();
            walker = null;
            search = null;
            return false;
        }
        if (walker != null) {
            switch (walker.tick(mc)) {
                case WALKING -> { return false; }
                case ARRIVED -> {
                    walker = null;
                    if (complete) return true;
                }
                case BLOCKED -> {
                    walker = null;
                    fruitless++;
                }
            }
        }
        if (search == null && !begin(mc)) return false;
        PathSearch.Result r = search.run(SEARCH_NANOS);
        if (r == null) return false;
        search = null;
        if (r.complete() && r.steps().isEmpty()) return true;
        if (r.steps().isEmpty()) throw new ToolException(noWay(p, r.cutOff()));
        complete = r.complete();
        BlockPos end = r.steps().getLast().pos();
        double estimate = goal.estimate(end.getX(), end.getY(), end.getZ());
        if (estimate < bestEstimate - 1) {
            bestEstimate = estimate;
            fruitless = 0;
        } else if (!complete) fruitless++;
        if (fruitless >= MAX_FRUITLESS)
            throw new ToolException("stuck at " + p.blockPosition().toShortString() + " after several attempts. Something keeps blocking the way" + hint());
        walker = new Walker(mod, r.steps(), start, startHeight, options, mustStay, onBroken);
        return false;
    }

    private String noWay(LocalPlayer p, boolean cutOff) {
        return "no way found from " + p.blockPosition().toShortString() + (cutOff ? " within the loaded area" : "") + hint();
    }

    private String hint() {
        String s = "";
        if (!options.dig()) s = "allow_dig";
        if (options.pillar() == 0) s += (s.isEmpty() ? "" : " or ") + "allow_pillar";
        return s.isEmpty() ? "" : ". Try " + s + ", or another target";
    }

    /** Starts a search from where the player stands. Returns false while in the air. */
    private boolean begin(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (!p.onGround() && !p.isInWater() && !p.onClimbable()) {
            if (++airborne > 200) throw new ToolException("the player has been in the air for too long");
            return false;
        }
        airborne = 0;
        LevelPathWorld world = new LevelPathWorld(p, options.dig(), mustStay);
        PathOptions now = new PathOptions(options.dig(), Math.min(options.pillar(), Walker.fillers(p)), options.maxFall());
        start = standing(p, world, now);
        search = new PathSearch(world, now, start, startHeight, goal);
        return true;
    }

    /** The position the player stands in. At the edge of a block that is the one next to the middle of the feet. */
    private BlockPos standing(LocalPlayer p, LevelPathWorld world, PathOptions options) {
        BlockPos here = BlockPos.containing(p.getX(), p.getY() + 1e-4, p.getZ());
        startHeight = (float) Math.max(0, p.getY() - here.getY());
        if (p.isInWater() || p.onClimbable() || isGround(world, here)) return here;
        BlockPos best = here;
        double nearest = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos c = here.offset(dx, 0, dz);
                double d = Mth.lengthSquared(c.getX() + 0.5 - p.getX(), c.getZ() + 0.5 - p.getZ());
                if (d < nearest && p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(c)) && isGround(world, c)) {
                    best = c;
                    nearest = d;
                }
            }
        return best;
    }

    private static boolean isGround(LevelPathWorld world, BlockPos pos) {
        Cell c = world.cell(pos.getX(), pos.getY(), pos.getZ()), below = world.cell(pos.getX(), pos.getY() - 1, pos.getZ());
        return c.has(Cell.SOLID) && c.top() < 1 || below.has(Cell.SOLID) && below.top() >= 1;
    }
}
