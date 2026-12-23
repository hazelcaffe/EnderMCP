package io.github.hazelcaffe.endermcp.path;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/** An A* search that can be spread over several ticks. */
public final class PathSearch {
    private static final int MAX_NODES = 80_000;
    /** A path that doesn't reach the goal must at least get this many blocks closer to be worth walking. */
    private static final double MIN_PROGRESS = 3 * Moves.WALK;

    private static final class Node {
        final int x, y, z;
        final double estimate;
        double cost = Double.POSITIVE_INFINITY;
        double total;
        float height;
        int placed;
        Node parent;
        PathStep.Kind kind;
        List<BlockPos> breaks = List.of();
        boolean closed;

        Node(int x, int y, int z, double estimate) { this.x = x; this.y = y; this.z = z; this.estimate = estimate; }
    }

    /**
     * A queue entry. Nodes that got cheaper are added again, and outdated entries are skipped.
     *
     * @param end the path ends at this node, with the goal's handicap in the total
     */
    private record Entry(Node node, double total, boolean end) implements Comparable<Entry> {
        @Override public int compareTo(Entry o) { return Double.compare(total, o.total); }
    }

    /**
     * @param complete whether the last step reaches the goal
     * @param cutOff   the search stopped at the edge of what is loaded or at its size limit, so a way may still exist
     */
    public record Result(List<PathStep> steps, boolean complete, boolean cutOff) {}

    private final Moves moves;
    private final PathWorld world;
    private final Goal goal;
    private final Node start;
    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final PriorityQueue<Entry> open = new PriorityQueue<>();
    private Node best;
    private Entry cheapestEnd;
    private Result result;
    private boolean sawEdge;

    public PathSearch(PathWorld world, PathOptions options, BlockPos from, float height, Goal goal) {
        this.world = world;
        this.moves = new Moves(world, options);
        this.goal = goal;
        start = node(from.getX(), from.getY(), from.getZ());
        start.cost = 0;
        start.total = start.estimate;
        start.height = height;
        best = start;
        open.add(new Entry(start, start.total, false));
    }

    private Node node(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        Node n = nodes.get(key);
        if (n == null) nodes.put(key, n = new Node(x, y, z, goal.estimate(x, y, z)));
        return n;
    }

    /** Searches until the time is up. Returns null while unfinished. */
    public Result run(long nanos) {
        if (result != null) return result;
        long end = System.nanoTime() + nanos;
        for (int i = 0; ; i++) {
            Entry e = open.poll();
            if (e == null) return result = finish(best, false);
            Node n = e.node;
            if (e.end) return result = finish(n, true);
            if (n.closed || e.total > n.total) continue;
            n.closed = true;
            if (goal.isReached(n.x, n.y, n.z)) {
                double handicap = goal.handicap(n.x, n.y, n.z);
                if (handicap <= 0) return result = finish(n, true);
                Entry last = new Entry(n, n.cost + handicap, true);
                if (cheapestEnd == null || last.total < cheapestEnd.total) open.add(cheapestEnd = last);
            }
            if (n.estimate < best.estimate - 1e-6) best = n;
            if (nodes.size() > MAX_NODES) {
                sawEdge = true;
                return result = cheapestEnd != null ? finish(cheapestEnd.node, true) : finish(best, false);
            }
            if (!sawEdge && (world.cell(n.x + 1, n.y, n.z).has(Cell.UNKNOWN) || world.cell(n.x - 1, n.y, n.z).has(Cell.UNKNOWN)
                    || world.cell(n.x, n.y, n.z + 1).has(Cell.UNKNOWN) || world.cell(n.x, n.y, n.z - 1).has(Cell.UNKNOWN))) sawEdge = true;
            moves.from(n.x, n.y, n.z, n.height, n.placed, n.kind == PathStep.Kind.PILLAR, (x, y, z, height, kind, cost, breaks) -> {
                Node to = node(x, y, z);
                double total = n.cost + cost;
                if (to.closed || total >= to.cost) return;
                to.cost = total;
                to.total = total + to.estimate;
                to.height = height;
                to.parent = n;
                to.kind = kind;
                to.breaks = breaks;
                to.placed = n.placed + (kind == PathStep.Kind.PILLAR ? 1 : 0);
                open.add(new Entry(to, to.total, false));
            });
            if ((i & 15) == 15 && System.nanoTime() > end) return null;
        }
    }

    private Result finish(Node last, boolean complete) {
        if (!complete && start.estimate - last.estimate < MIN_PROGRESS) return new Result(List.of(), false, sawEdge);
        List<PathStep> steps = new ArrayList<>();
        for (Node n = last; n.parent != null; n = n.parent) steps.add(new PathStep(new BlockPos(n.x, n.y, n.z), n.height, n.kind, n.breaks));
        Collections.reverse(steps);
        return new Result(steps, complete, sawEdge);
    }

    /** Whether the world still allows this step from the given position. Used to notice changes while walking. */
    public static boolean isStillPossible(PathWorld world, PathOptions options, BlockPos from, float height, PathStep step) {
        boolean[] found = {false};
        new Moves(world, options).from(from.getX(), from.getY(), from.getZ(), height, 0, false, (x, y, z, h, kind, cost, breaks) -> {
            if (step.pos().getX() == x && step.pos().getY() == y && step.pos().getZ() == z) found[0] = true;
        });
        return found[0];
    }

    public int visited() { return nodes.size(); }
}
