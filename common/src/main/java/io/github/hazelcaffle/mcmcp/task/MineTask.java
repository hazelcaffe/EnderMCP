package io.github.hazelcaffle.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.act.Aim;
import io.github.hazelcaffle.mcmcp.act.Breaker;
import io.github.hazelcaffle.mcmcp.act.Collector;
import io.github.hazelcaffle.mcmcp.act.Items;
import io.github.hazelcaffle.mcmcp.act.Navigator;
import io.github.hazelcaffle.mcmcp.game.BlockScan;
import io.github.hazelcaffle.mcmcp.game.Describe;
import io.github.hazelcaffle.mcmcp.game.Ids;
import io.github.hazelcaffle.mcmcp.path.Goal;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import io.github.hazelcaffle.mcmcp.tool.Json;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

    public MineTask(McMcp mod, Minecraft mc, Ids.Matcher<BlockState> match, int wanted, int radius, PathOptions options) {
        super(mod);
        this.match = match;
        this.wanted = wanted;
        this.radius = radius;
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
        mod.controls().take();

        if (breaker != null) {
            BlockPos pos = breaker.pos();
            try {
                if (!breaker.tick(mc)) return null;
                count(pos, breaker.block());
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
            if (!unconfirmed.isEmpty() || startCollecting(mc)) return null;
            return "mined " + mined + "/" + wanted;
        }

        boolean steady = navigator == null || navigator.canPause(p);
        if (steady && (navigator == null || tick % 4 == 0) && p.onGround()) {
            BlockPos next = nearestVisible(mc);
            if (next != null) {
                navigator = null;
                breaker = new Breaker(mod, mc, next);
                return null;
            }
        }
        if (navigator != null) {
            try {
                if (!navigator.tick(mc)) return null;
                // Arrived, but nothing can be hit from here after all.
                if (nearestVisible(mc) == null) skipNearby(p);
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
        navigator = new Navigator(mod, Goal.any(goals), options, skipped::contains, (pos, block) -> {
            if (match.test(block.defaultBlockState())) count(pos, block);
        });
        return null;
    }

    private void count(BlockPos pos, Block block) {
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
            if (!unconfirmed.isEmpty()) return true;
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
        for (BlockPos t : targets) if (t.getCenter().distanceToSqr(p.getEyePosition()) <= 30) skipped.add(t);
    }

    /** Somewhere the block can be hit from. While digging, also right next to it. */
    private Goal goal(LocalPlayer p, BlockPos target) {
        double reach = p.blockInteractionRange() - 0.4;
        Goal near = Goal.near(target, 5);
        return new Goal() {
            @Override
            public boolean isReached(int x, int y, int z) {
                if (!near.isReached(x, y, z) && !target.closerThan(new BlockPos(x, y, z), 5.5)) return false;
                int dx = Math.abs(x - target.getX()), dz = Math.abs(z - target.getZ()), up = target.getY() - y;
                if (dx + dz == 0 && up == -1) return false;
                if (options.dig() && (dx + dz == 0 && up >= 0 && up <= 2 || dx + dz == 1 && (up == 0 || up == 1))) return true;
                return Aim.visiblePoint(p, new Vec3(x + 0.5, y + p.getEyeHeight(), z + 0.5), target, null, reach) != null;
            }

            @Override public double estimate(int x, int y, int z) { return near.estimate(x, y, z); }
        };
    }
}
