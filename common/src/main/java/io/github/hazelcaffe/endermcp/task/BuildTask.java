package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Collector;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.act.Navigator;
import io.github.hazelcaffe.endermcp.act.Placement;
import io.github.hazelcaffe.endermcp.act.Walker;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Wanted;
import io.github.hazelcaffe.endermcp.game.Worlds;
import io.github.hazelcaffe.endermcp.path.Goal;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Builds a plan block by block, from the bottom up and the nearest first, with the items in the inventory. What can't be
 * placed yet is tried again after the rest.
 */
public final class BuildTask extends Task {
    public static final int MAX_BLOCKS = 20_000;
    private static final Direction[] HELPER_SIDES = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP};
    private static final int MAX_SWEEP_TICKS = 20 * 60;
    private static final int MAX_TRIES = 3;
    private static final int MAX_LISTED = 8;
    /** After so many failures in a row it is not just an awkward corner any more. */
    private static final int MAX_FAILURES = 15;

    private final String what;
    private final Map<BlockPos, Wanted> plan;
    private final boolean replace;
    private final PathOptions options;
    private final Map<BlockPos, String> problems = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> tries = new HashMap<>();
    private final Set<BlockPos> skipped = new HashSet<>();
    private final int alreadyThere;
    /** Blocks that only served for climbing. They go away again at the end. */
    private final Set<BlockPos> pillars = new LinkedHashSet<>();
    private boolean tidying;
    private boolean finished;
    private final Set<BlockPos> stubborn = new HashSet<>();
    private Navigator climbing;
    /** Where drops may lie. */
    private AABB dropped;
    private Collector collector;
    private int sweeping;
    /** Tried again after coming down. */
    private final Set<BlockPos> again = new HashSet<>();
    /** Sides where a helping block has been tried. */
    private final Map<BlockPos, Set<Direction>> helped = new HashMap<>();
    private boolean helping;
    /** Doors that would not come out with the wanted hinge, and how they should have been. */
    private final Map<BlockPos, Wanted> hinges = new HashMap<>();
    private BlockPos at;
    private Task step;
    private int failures;
    private boolean progressed;
    private int done;

    /** @param replace whether to break blocks that are in the way, or that should be air */
    public BuildTask(EnderMcp mod, Minecraft mc, String what, Map<BlockPos, Wanted> plan, boolean replace, boolean partial, PathOptions options) throws ToolException {
        super(mod);
        this.what = what;
        this.plan = withOtherHalves(plan);
        this.replace = replace;
        this.options = options.tellingPillars(pos -> pillars.add(BlockPos.of(pos)));
        if (plan.isEmpty()) throw new ToolException("There is nothing to build.");
        if (plan.size() > MAX_BLOCKS) throw new ToolException("That is " + plan.size() + " blocks. Build at most " + MAX_BLOCKS + " at a time.");
        this.alreadyThere = countDone(mc);
        Map<String, Integer> missing = missing(mc);
        if (!missing.isEmpty() && !partial)
            throw new ToolException("Not enough material. Missing: " + list(missing) + ". Get it first, or set partial to build as much as possible.");
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) if (!e.getValue().state().isAir() && e.getValue().item() == null && !e.getValue().comesWithOther())
            problems.put(e.getKey(), Describe.id(e.getValue().state().getBlock()) + " can't be placed as a block. Do it by hand, such as with a bucket");
    }

    /** A door needs the space above it, and a bed the one next to it, even if the plan has something else there. */
    private static Map<BlockPos, Wanted> withOtherHalves(Map<BlockPos, Wanted> plan) {
        Map<BlockPos, Wanted> out = new LinkedHashMap<>(plan);
        plan.forEach((pos, w) -> {
            Wanted.Other other = w.other(pos);
            if (other != null) out.put(other.pos(), other.wanted());
        });
        return out;
    }

    /**
     * What is still needed beyond what the player carries, by item ID.
     *
     * @param replace whether blocks that are in the way will be broken. If not, nothing is needed there
     */
    public static Map<String, Integer> missing(Minecraft mc, Map<BlockPos, Wanted> plan, boolean replace) {
        Map<Item, Integer> need = new HashMap<>();
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) {
            Wanted w = e.getValue();
            if (w.state().isAir() || w.comesWithOther() || w.item() == null) continue;
            BlockState now = mc.level.getBlockState(e.getKey());
            // A block that is only turned the wrong way comes back when it is broken.
            if (!now.canBeReplaced() && !w.needsMore(now) && (!replace || now.is(w.state().getBlock()))) continue;
            if (w.itemsFrom(now) > 0) need.merge(w.item(), w.itemsFrom(now), Integer::sum);
        }
        Map<String, Integer> out = new TreeMap<>();
        need.forEach((item, count) -> {
            int left = mc.player.isCreative() && Items.count(mc.player.getInventory(), s -> s.is(item)) > 0 ? 0 : count - Items.count(mc.player.getInventory(), s -> s.is(item));
            if (left > 0) out.put(Describe.id(item), left);
        });
        return out;
    }

    private Map<String, Integer> missing(Minecraft mc) { return missing(mc, plan, replace); }

    private static String list(Map<String, Integer> items) {
        StringBuilder b = new StringBuilder();
        items.forEach((id, n) -> b.append(b.isEmpty() ? "" : ", ").append(n).append(' ').append(id));
        return b.toString();
    }

    private boolean isDone(Minecraft mc, BlockPos pos, Wanted w) {
        BlockState now = mc.level.getBlockState(pos);
        return w.test(now) && !w.needsMore(now) || w.state().isAir() && now.canBeReplaced();
    }

    private int countDone(Minecraft mc) {
        int n = 0;
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) if (isDone(mc, e.getKey(), e.getValue())) n++;
        return n;
    }

    @Override public String label() { return "building " + what + " (" + plan.size() + " blocks)"; }

    @Override public boolean usesScreen(net.minecraft.client.gui.screens.Screen screen) { return step != null && step.usesScreen(screen); }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        mod.controls().take();
        if (tidying) return tidy(mc);
        if (step != null) {
            try {
                if (step.tick(mc) == null) return null;
                failures = 0;
                progressed = true;
                if (helping) {
                    helping = false;
                    step = null;
                    return null;
                }
                problems.remove(at);
                if (mc.screen != null && step.usesScreen(mc.screen)) mc.player.closeContainer();
                if (mc.screen != null) mc.setScreen(null);
                // Something keeps changing it, or it comes out differently every time.
                if (tries.merge(at, 1, Integer::sum) >= maxTries(plan.get(at)) && !isDone(mc, at, plan.get(at))) problems.put(at, "does not come out as planned");
            } catch (ToolException e) {
                step.end(mc);
                if (helping) {
                    helping = false;
                    step = null;
                    return null;
                }
                if (takeAnyHinge()) {
                    step = null;
                    return null;
                }
                // From the top of the scaffolding there may be no way to anywhere else.
                if (!pillars.isEmpty() && again.add(at)) {
                    step = null;
                    tidying = true;
                    return null;
                }
                skipped.add(at);
                problems.put(at, e.getMessage());
                if (++failures >= MAX_FAILURES) return done(mc);
            }
            step = null;
            return null;
        }
        at = next(mc);
        if (at != null) {
            try {
                step = step(mc, at, plan.get(at));
            } catch (ToolException e) {
                if (takeAnyHinge()) return null;
                skipped.add(at);
                problems.put(at, e.getMessage());
            }
            return null;
        }
        if (skipped.isEmpty() || !progressed) return help(mc) ? null : done(mc);
        // Another round for what did not work before.
        skipped.clear();
        progressed = false;
        return null;
    }

    /** A door with its hinge on the wrong side is better than none. Returns whether that is worth a try. */
    private boolean takeAnyHinge() {
        Wanted any = plan.get(at).withAnyHinge();
        if (any == null || tidying) return false;
        hinges.put(at, plan.put(at, any));
        return true;
    }

    /** Where there is nothing to place a block against, or only on the wrong side, puts a block there that goes away again later. */
    private boolean help(Minecraft mc) {
        int slot = options.pillar() == 0 ? -1 : Walker.findFiller(mc.player);
        if (slot < 0) return false;
        BlockItem filler = (BlockItem) mc.player.getInventory().getItem(slot).getItem();
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) {
            BlockPos pos = e.getKey();
            Wanted w = e.getValue();
            if (w.state().isAir() || w.item() == null || w.comesWithOther() || isDone(mc, pos, w) || !mc.level.getBlockState(pos).canBeReplaced() || !has(mc, w.item())) continue;
            Set<Direction> tried = helped.computeIfAbsent(pos, k -> EnumSet.noneOf(Direction.class));
            for (Direction d : HELPER_SIDES) {
                BlockPos side = pos.relative(d);
                Wanted planned = plan.get(side);
                if (tried.contains(d) || planned != null && !planned.state().isAir() || !mc.level.getBlockState(side).canBeReplaced()) continue;
                boolean reachable = false;
                for (Direction n : Direction.values()) reachable |= Placement.canClick(mc, side.relative(n));
                if (!reachable || !Placement.wouldHelp(mc.player, new Placement.Wish((BlockItem) w.item(), pos, null, null, w.first()::test), d)) continue;
                tried.add(d);
                try {
                    step = new PlaceTask(mod, mc, filler, side, null, null, null, options, 2);
                } catch (ToolException x) {
                    continue;
                }
                pillars.add(side);
                helping = true;
                skipped.clear();
                return true;
            }
        }
        return false;
    }

    private BlockPos next(Minecraft mc) {
        LocalPlayer p = mc.player;
        BlockPos best = null;
        double bestCost = Double.MAX_VALUE;
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) {
            BlockPos pos = e.getKey();
            if (skipped.contains(pos) || tries.getOrDefault(pos, 0) >= maxTries(e.getValue())) continue;
            Wanted w = e.getValue();
            // Clearing goes from the top down and comes first, building from the bottom up. Doors follow after the walls beside them, which can force the hinge.
            double cost = (w.state().isAir() ? -100_000 - pos.getY() * 100.0 : pos.getY() * 100.0 + (w.withAnyHinge() != null ? 250 : 0)) + Math.min(99, Math.sqrt(p.distanceToSqr(pos.getCenter())));
            if (cost < bestCost && Worlds.chunk(mc.level, pos.getX() >> 4, pos.getZ() >> 4) != null && !isDone(mc, pos, w) && canDoNow(mc, pos, w)) {
                best = pos;
                bestCost = cost;
            }
        }
        return best;
    }

    private static int maxTries(Wanted w) { return MAX_TRIES + w.items() + w.clicks(); }

    private boolean canDoNow(Minecraft mc, BlockPos pos, Wanted w) {
        BlockState now = mc.level.getBlockState(pos);
        if (w.state().isAir()) return replace;
        if (w.item() == null || w.comesWithOther()) return false;
        if (w.needsMore(now)) return has(mc, w.item());
        if (w.needsClick(now)) return true;
        // What came out wrong just now may go again.
        if (!now.canBeReplaced()) return replace || tries.containsKey(pos) || pillars.contains(pos);
        if (!has(mc, w.item()) || !w.state().canSurvive(mc.level, pos)) return false;
        if (w.state().getBlock() instanceof FallingBlock && FallingBlock.isFree(mc.level.getBlockState(pos.below()))) return false;
        for (Direction d : Direction.values()) if (Placement.canClick(mc, pos.relative(d))) return true;
        return false;
    }

    private static boolean has(Minecraft mc, Item item) { return Items.find(mc.player.getInventory(), s -> s.is(item)) >= 0; }

    private Task step(Minecraft mc, BlockPos pos, Wanted w) throws ToolException {
        BlockState now = mc.level.getBlockState(pos);
        if (w.needsMore(now)) {
            // A second slab goes onto the open side of the first, and snow onto snow.
            Direction face = now.getBlock() instanceof SlabBlock ? now.getValue(SlabBlock.TYPE) == SlabType.TOP ? Direction.DOWN : Direction.UP : now.getBlock() instanceof SnowLayerBlock ? Direction.UP : null;
            return InteractTask.block(mod, mc, pos, face, w.item(), false, options);
        }
        if (w.needsClick(now)) return InteractTask.block(mod, mc, pos, null, null, false, options);
        // What came out wrong is needed again.
        if (!now.canBeReplaced()) return breaking(mc, pos, options, tries.containsKey(pos));
        return new PlaceTask(mod, mc, w.item(), pos, null, null, w.first().matcher(), options, 2);
    }

    /** @param collect whether to pick up the drops at once. Otherwise that happens in one go at the end. */
    private Task breaking(Minecraft mc, BlockPos pos, PathOptions options, boolean collect) throws ToolException {
        dropped = dropped == null ? new AABB(pos).inflate(6) : dropped.minmax(new AABB(pos).inflate(6));
        return new BreakTask(mod, mc, pos, options, collect);
    }

    private String done(Minecraft mc) throws ToolException {
        step = null;
        finished = tidying = true;
        pillars.addAll(stubborn);
        return null;
    }

    /** Takes the climbing blocks away, each column by standing on top of it, which also brings the player back down. */
    private String tidy(Minecraft mc) throws ToolException {
        if (climbing != null) {
            try {
                if (!climbing.tick(mc)) return null;
            } catch (ToolException e) {
                // Then from wherever it can be reached.
            }
            climbing = null;
        }
        if (step != null) {
            try {
                if (step.tick(mc) == null) return null;
            } catch (ToolException e) {
                step.end(mc);
                // Perhaps it works from where the player ends up later.
                if (!finished) stubborn.add(at);
            }
            pillars.remove(at);
            step = null;
            return null;
        }
        BlockPos last = at;
        at = pillars.stream().filter(p -> !plan.containsKey(p) && !mc.level.getBlockState(p).canBeReplaced()).max(Comparator.comparingInt(BlockPos::getY)).orElse(null);
        if (at == null) {
            pillars.clear();
            tidying = finished;
            return finished ? finish(mc) : null;
        }
        step = breaking(mc, at, new PathOptions(false, 0, 3), false);
        BlockPos top = at.above();
        // From below a column can be broken without getting on it.
        if (mc.player.getY() > at.getY() + 0.5 && (last == null || !last.equals(top)) && !mc.player.blockPosition().equals(top) && mc.level.getBlockState(top).canBeReplaced())
            climbing = new Navigator(mod, Goal.near(top, 0), new PathOptions(false, 0, 3));
        return null;
    }

    private String finish(Minecraft mc) throws ToolException {
        if (dropped != null && ++sweeping < MAX_SWEEP_TICKS) {
            if (collector == null) collector = new Collector(mod, e -> dropped.contains(e.position()), PathOptions.WALK);
            if (!collector.tick(mc)) return null;
        }
        done = countDone(mc);
        if (done == plan.size()) return "finished. All " + done + " blocks are right";
        Map<String, Integer> missing = missing(mc);
        throw new ToolException("built what was possible: " + done + " of " + plan.size() + " blocks are right" + (missing.isEmpty() ? "" : ". Missing: " + list(missing)) + ". See problems");
    }

    @Override public void end(Minecraft mc) { if (step != null) step.end(mc); }

    @Override
    public JsonObject progress(Minecraft mc) {
        done = countDone(mc);
        JsonObject o = Json.obj("blocks", plan.size(), "right", done, "placed_now", done - alreadyThere);
        if (climbing != null) Json.put(o, "now", "climbing down");
        else if (step != null) Json.put(o, "now", (tidying || helping ? "temporary block: " : "") + step.label());
        else if (collector != null) Json.put(o, "now", "picking up drops");
        JsonArray list = new JsonArray();
        int inTheWay = 0, floating = 0;
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) {
            BlockPos pos = e.getKey();
            Wanted w = e.getValue();
            if (isDone(mc, pos, w) || w.comesWithOther()) continue;
            String problem = problems.get(pos);
            BlockState now = mc.level.getBlockState(pos);
            if (problem == null && !now.canBeReplaced() && !replace) {
                inTheWay++;
                problem = Describe.id(now.getBlock()) + (now.is(w.state().getBlock()) ? " is there, but turned the wrong way" : " is in the way") + ". Set replace to remove it";
            } else if (problem == null && step == null && has(mc, w.item() == null ? net.minecraft.world.item.Items.AIR : w.item())) {
                floating++;
                problem = "there is nothing to place it against or on";
            }
            if (problem != null && list.size() < MAX_LISTED) list.add(Json.obj("position", pos, "block", Describe.id(w.state().getBlock()), "problem", problem));
        }
        long turned = hinges.entrySet().stream().filter(e -> isDone(mc, e.getKey(), plan.get(e.getKey())) && !e.getValue().test(mc.level.getBlockState(e.getKey()))).count();
        if (turned > 0) Json.put(o, "note", turned + " doors have their hinge on the other side than planned, because of the blocks next to them");
        if (inTheWay > 0) Json.put(o, "in_the_way", inTheWay);
        if (floating > 0) Json.put(o, "without_support", floating);
        if (!list.isEmpty()) o.add("problems", list);
        return o;
    }
}
