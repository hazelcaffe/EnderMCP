package io.github.hazelcaffe.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.act.Aim;
import io.github.hazelcaffe.mcmcp.act.Breaker;
import io.github.hazelcaffe.mcmcp.act.Breath;
import io.github.hazelcaffe.mcmcp.act.Collector;
import io.github.hazelcaffe.mcmcp.act.Items;
import io.github.hazelcaffe.mcmcp.act.Navigator;
import io.github.hazelcaffe.mcmcp.act.Vein;
import io.github.hazelcaffe.mcmcp.game.BlockScan;
import io.github.hazelcaffe.mcmcp.game.Describe;
import io.github.hazelcaffe.mcmcp.game.Ids;
import io.github.hazelcaffe.mcmcp.path.Goal;
import io.github.hazelcaffe.mcmcp.path.PathOptions;
import io.github.hazelcaffe.mcmcp.tool.Json;
import io.github.hazelcaffe.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds, reaches and breaks a number of blocks, and picks up what they drop. */
public final class MineTask extends Task {
    private static final int SCAN_LIMIT = 64;
    private static final int GOALS = 24;
    /** How long to wait before believing that the server accepted a broken block. */
    private static final int CONFIRM_TICKS = 15;
    /** Where whole veins go at once, the next block waits until none has vanished for so many ticks. */
    private static final int VEIN_TICKS = 5;
    /** How long the player may take to sink to the ground of the water. */
    private static final int SETTLE_TICKS = 40;
    /** Breaking takes five times as long with the head under water. A dry spot is worth a detour of this many ticks. */
    private static final double UNDER_WATER = 60;

    private record Broken(BlockPos pos, Block block, long tick) {}

    private final Ids.Matcher<BlockState> match;
    private final int wanted;
    private final int radius;
    private final PathOptions options;
    private final Map<Item, Integer> before;
    private final BlockPos center;
    private final Set<BlockPos> skipped = new HashSet<>();
    private final Deque<Broken> unconfirmed = new ArrayDeque<>();
    private final Set<BlockPos> dropSpots = new HashSet<>();
    private List<BlockPos> targets = List.of();
    private BlockPos scannedFrom;
    private BlockScan scan;
    private Navigator navigator;
    private Breaker breaker;
    private Collector collector;
    private int mined;
    private int refused;
    private long tick;
    private int nextToLava;
    private Block needsTool;
    private final Breath breath = new Breath();
    private int settling;
    /** The player stands where the path search wanted it to. */
    private boolean arrived;
    private int futile;
    private int interrupted;
    private final Vein vein;
    private final boolean sneak;
    /** Blocks that went together with a broken one. */
    private int extra;

    public MineTask(McMcp mod, Minecraft mc, Ids.Matcher<BlockState> match, int wanted, int radius, boolean sneak, PathOptions options) {
        super(mod);
        this.match = match;
        this.wanted = wanted;
        this.radius = radius;
        this.sneak = sneak;
        this.vein = new Vein(match);
        this.options = options;
        this.before = Items.totals(mc.player.getInventory());
        this.center = mc.player.blockPosition();
    }

    @Override public String label() { return "mining " + wanted + " " + match.label(); }

    @Override
    public JsonObject progress(Minecraft mc) {
        return Json.obj("mined", mined, "wanted", wanted, "collected", CollectTask.gained(before, mc));
    }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        tick++;
        LocalPlayer p = mc.player;
        confirm(mc.level);
        for (BlockPos gone : vein.tick(mc.level, CONFIRM_TICKS)) {
            mined++;
            extra++;
            dropSpots.add(gone);
        }
        mod.controls().take();

        try {
            if (breath.tick(mod, p)) {
                // Some blocks take longer than one breath.
                if (breaker != null && ++interrupted >= 2) skipped.add(breaker.pos());
                breaker = null;
                navigator = null;
                arrived = false;
                return null;
            }
        } catch (ToolException e) {
            throw new ToolException(e.getMessage() + ", mined " + mined + "/" + wanted);
        }
        if (breaker != null) {
            BlockPos pos = breaker.pos();
            if (sneak) mod.controls().sneak();
            try {
                if (!breaker.tick(mc)) return null;
                count(mc.level, pos, breaker.block());
            } catch (ToolException e) {
                skipped.add(pos);
            }
            breaker = null;
        }
        if (collector != null) {
            if (!collector.tick(mc)) return null;
            boolean full = collector.ranOutOfRoom();
            collector = null;
            dropSpots.clear();
            if (full) throw new ToolException("inventory full, mined " + mined + "/" + wanted);
        }
        if (mined >= wanted) {
            // Wait until the server has confirmed the last ones, then fetch the drops.
            if (!unconfirmed.isEmpty() || vein.isGoing(CONFIRM_TICKS) || startCollecting(mc)) return null;
            return "mined " + mined + "/" + wanted + (mined > wanted ? ". Something on this server, such as a vein miner mod, breaks connected blocks together, so it became more than asked for" : "");
        }

        if (settling > 0) {
            settling--;
            if (p.onGround()) settling = 0;
            else {
                if (p.isInWater()) mod.controls().sneak();
                return null;
            }
        }
        if (extra > 0 && vein.isGoing(VEIN_TICKS)) return null;
        boolean steady = navigator == null || navigator.canPause(p);
        // With the head under water, only from the spot that the path search found to be the best.
        if (steady && (navigator == null || tick % 4 == 0) && p.onGround() && (arrived || !p.isUnderWater())) {
            BlockPos next = nearestVisible(mc);
            if (next != null) {
                navigator = null;
                futile = 0;
                breaker = new Breaker(mod, mc, next);
                vein.before(mc.level, next);
                return null;
            }
        }
        if (navigator != null) {
            try {
                if (!navigator.tick(mc)) return null;
                // Arrived, but nothing can be hit from here after all, or it keeps going wrong.
                if (nearestVisible(mc) == null || ++futile > 3) skipNearby(p);
                arrived = true;
                if (!p.onGround()) settling = SETTLE_TICKS;
            } catch (ToolException e) {
                navigator = null;
                if (!dropSpots.isEmpty() && startCollecting(mc)) return null;
                throw new ToolException(e.getMessage() + ", mined " + mined + "/" + wanted);
            }
            navigator = null;
            return null;
        }
        if (startCollecting(mc)) return null;
        if (!scan(mc)) return null;
        if (targets.isEmpty()) throw new ToolException(whyNothing());
        List<Goal> goals = new ArrayList<>();
        for (BlockPos t : targets.subList(0, Math.min(GOALS, targets.size()))) goals.add(goal(p, t));
        arrived = false;
        navigator = new Navigator(mod, Goal.any(goals), options, skipped::contains, (pos, block) -> {
            if (match.test(block.defaultBlockState())) count(mc.level, pos, block);
        });
        return null;
    }

    private void count(Level level, BlockPos pos, Block block) {
        interrupted = 0;
        if (!vein.broken(level, pos)) return;
        mined++;
        dropSpots.add(pos);
        unconfirmed.add(new Broken(pos, block, tick));
    }

    /** On a protected area the server puts blocks back. Don't count those. */
    private void confirm(Level level) throws ToolException {
        while (!unconfirmed.isEmpty() && tick - unconfirmed.peekFirst().tick >= CONFIRM_TICKS) {
            Broken b = unconfirmed.removeFirst();
            if (level.getBlockState(b.pos).getBlock() != b.block) continue;
            mined--;
            skipped.add(b.pos);
            if (++refused >= 3) throw new ToolException("the server puts the blocks back, so this area is probably protected. Mined " + mined + "/" + wanted);
        }
    }

    private boolean startCollecting(Minecraft mc) {
        if (dropSpots.isEmpty()) return false;
        Set<BlockPos> spots = Set.copyOf(dropSpots);
        Collector c = new Collector(mod, e -> {
            for (BlockPos s : spots) if (e.blockPosition().closerThan(s, 6)) return true;
            return false;
        }, options);
        // The drop appears a moment after the block is gone.
        if (!c.hasWork(mc) && !c.ranOutOfRoom()) {
            if (!unconfirmed.isEmpty() || vein.isGoing(CONFIRM_TICKS)) return true;
            dropSpots.clear();
            return false;
        }
        collector = c;
        return true;
    }

    /** Looks for targets around the player. Returns true when the list is up to date. */
    private boolean scan(Minecraft mc) {
        BlockPos here = mc.player.blockPosition();
        targets = targets.stream().filter(t -> !skipped.contains(t) && match.test(mc.level.getBlockState(t))).toList();
        if (scan == null) {
            if (!targets.isEmpty() && scannedFrom != null && here.closerThan(scannedFrom, 12)) return true;
            nextToLava = 0;
            needsTool = null;
            scannedFrom = here;
            scan = new BlockScan(mc.level, here, radius, SCAN_LIMIT, match, pos -> accept(mc, pos));
        }
        if (!scan.run(BlockScan.SLICE_NANOS)) return false;
        targets = scan.results();
        scan = null;
        return true;
    }

    private boolean accept(Minecraft mc, BlockPos pos) {
        if (skipped.contains(pos) || !pos.closerThan(center, radius)) return false;
        for (Direction d : Direction.values())
            if (mc.level.getFluidState(pos.relative(d)).is(FluidTags.LAVA)) {
                nextToLava++;
                return false;
            }
        BlockState state = mc.level.getBlockState(pos);
        if (!Items.canHarvest(mc.player, state)) {
            needsTool = state.getBlock();
            return false;
        }
        return true;
    }

    private String whyNothing() {
        String counted = ", mined " + mined + "/" + wanted;
        if (needsTool != null) return Describe.id(needsTool) + " drops nothing with the tools you carry. Get a better tool first" + counted;
        StringBuilder sb = new StringBuilder("no ").append(mined > 0 ? "more " : "").append(match.label()).append(" within ").append(radius).append(" blocks").append(counted);
        if (nextToLava > 0) sb.append(". ").append(nextToLava).append(" next to lava were left alone");
        if (!skipped.isEmpty()) sb.append(". ").append(skipped.size()).append(" could not be reached");
        return sb.append(". Use a larger radius, or goto somewhere else and call mine again").toString();
    }

    private BlockPos nearestVisible(Minecraft mc) {
        LocalPlayer p = mc.player;
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos t : targets) {
            double d = t.getCenter().distanceToSqr(p.getEyePosition());
            if (d >= nearest || d > 36 || skipped.contains(t) || !match.test(mc.level.getBlockState(t)) || !isSafeBelow(mc, t)) continue;
            if (Aim.visiblePoint(p, t, null) == null) continue;
            best = t;
            nearest = d;
        }
        return best;
    }

    /** Breaking the block one stands on is fine only above a short drop onto something solid. */
    private static boolean isSafeBelow(Minecraft mc, BlockPos pos) {
        LocalPlayer p = mc.player;
        if (pos.getY() >= p.getY() || !p.getBoundingBox().move(0, -0.1, 0).intersects(new net.minecraft.world.phys.AABB(pos))) return true;
        for (int i = 1; i <= 3; i++) {
            BlockPos below = pos.below(i);
            if (mc.level.getFluidState(below).is(FluidTags.LAVA)) return false;
            if (!mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) return true;
        }
        return false;
    }

    private void skipNearby(LocalPlayer p) {
        futile = 0;
        BlockPos nearest = null;
        for (BlockPos t : targets) {
            if (t.getCenter().distanceToSqr(p.getEyePosition()) <= 30) skipped.add(t);
            if (nearest == null || t.distSqr(p.blockPosition()) < nearest.distSqr(p.blockPosition())) nearest = t;
        }
        // Always give up on something, so that this ends.
        if (nearest != null) skipped.add(nearest);
    }

    /** Somewhere the block can be hit from. While digging, also right next to it. */
    private Goal goal(LocalPlayer p, BlockPos target) {
        double reach = p.blockInteractionRange() - 0.4;
        Goal near = Goal.near(target, 5);
        return new Goal() {
            @Override
            public boolean isReached(int x, int y, int z) {
                if (!near.isReached(x, y, z) && !target.closerThan(new BlockPos(x, y, z), 5.5)) return false;
                if (isAfloat(p.level(), new BlockPos(x, y, z))) return false;
                int dx = Math.abs(x - target.getX()), dz = Math.abs(z - target.getZ()), up = target.getY() - y;
                if (dx + dz == 0 && up == -1) return false;
                if (options.dig() && (dx + dz == 0 && up >= 0 && up <= 2 || dx + dz == 1 && (up == 0 || up == 1))) return true;
                return Aim.visiblePoint(p, new Vec3(x + 0.5, y + p.getEyeHeight(), z + 0.5), target, null, reach) != null;
            }

            @Override public double estimate(int x, int y, int z) { return near.estimate(x, y, z); }

            @Override public double handicap(int x, int y, int z) {
                return p.level().getFluidState(new BlockPos(x, y + 1, z)).is(FluidTags.WATER) ? UNDER_WATER : 0;
            }
        };
    }

    /** In water or on a ladder without ground under the feet. Breaking takes a stand. */
    private static boolean isAfloat(Level level, BlockPos pos) {
        BlockState in = level.getBlockState(pos);
        if (in.getFluidState().isEmpty() && !in.is(BlockTags.CLIMBABLE)) return false;
        return in.getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }
}
