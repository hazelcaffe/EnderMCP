package io.github.hazelcaffe.endermcp.path;

import io.github.hazelcaffe.endermcp.path.PathStep.Kind;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PathSearchTest {
    private static final PathOptions DIG = new PathOptions(true, 0, 3);

    private static PathSearch.Result find(GridWorld w, PathOptions options, Goal goal) {
        Moves moves = new Moves(w, options);
        float h = moves.floor(w.start.getX(), w.start.getY(), w.start.getZ());
        PathSearch search = new PathSearch(w, options, w.start, Float.isNaN(h) ? 0 : h, goal);
        PathSearch.Result r = null;
        while (r == null) r = search.run(1_000_000);
        // Every step must be possible from the one before.
        BlockPos at = w.start;
        float height = Float.isNaN(h) ? 0 : h;
        if (options.pillar() == 0) for (PathStep s : r.steps()) {
            assertTrue(PathSearch.isStillPossible(w, options, at, height, s), () -> "impossible step " + s);
            at = s.pos();
            height = s.height();
        }
        return r;
    }

    private static PathSearch.Result find(GridWorld w, PathOptions options) { return find(w, options, Goal.near(w.goal, 0)); }

    private static List<PathStep> path(GridWorld w, PathOptions options) {
        PathSearch.Result r = find(w, options);
        assertTrue(r.complete(), "no path");
        assertEquals(w.goal, r.steps().getLast().pos());
        return r.steps();
    }

    private static void noPath(GridWorld w, PathOptions options) { assertFalse(find(w, options).complete(), "must not find a path"); }

    private static boolean uses(List<PathStep> path, Kind kind) { return path.stream().anyMatch(s -> s.kind() == kind); }

    @Test void walksStraight() {
        assertEquals(4, path(new GridWorld("#####", "S...G", "....."), PathOptions.WALK).size());
    }

    @Test void walksAroundAWall() {
        List<PathStep> p = path(new GridWorld("#####  #####  #####  #####", "S.#.G  ..#..  ..#..  .....", "..#..  ..#..  ..#..  ....."), PathOptions.WALK);
        assertTrue(p.stream().anyMatch(s -> s.pos().getZ() == 3 && s.pos().getX() == 2));
        assertTrue(p.stream().allMatch(s -> s.kind() == Kind.WALK));
    }

    @Test void goesOverALowWallButNotAHighOne() {
        assertTrue(uses(path(new GridWorld("#####", "S.#.G", ".....", "....."), PathOptions.WALK), Kind.JUMP));
        noPath(new GridWorld("#####", "S.#.G", "..#..", "....."), PathOptions.WALK);
    }

    @Test void reportsWhenThereIsNoWay() {
        PathSearch.Result r = find(new GridWorld("#####", "S.B.G", "..B..", "..B.."), PathOptions.WALK);
        assertFalse(r.complete());
        assertFalse(r.cutOff());
    }

    @Test void jumpsNeedRoomForTheHead() {
        noPath(new GridWorld("####", "S#.G", "....", "B..."), PathOptions.WALK);
        noPath(new GridWorld("####", "S#.G", "....", ".B..", "...."), PathOptions.WALK);
        path(new GridWorld("####", "S#.G", "....", "...."), PathOptions.WALK);
    }

    @Test void neverJumpsOverFences() {
        noPath(new GridWorld("#####", "S.F.G", ".....", "....."), PathOptions.WALK);
    }

    @Test void walksOverSlabsAndCarpets() {
        List<PathStep> p = path(new GridWorld("######", "S=#_.G", "......", "......"), PathOptions.WALK);
        assertFalse(uses(p, Kind.JUMP), "a slab makes the jump unnecessary");
        assertEquals(0.5f, p.getFirst().height());
    }

    @Test void needsTwoBlocksOfHeadroom() {
        noPath(new GridWorld("###", "S.G", ".-."), PathOptions.WALK);
        path(new GridWorld("###", "S.G", "...", "---"), PathOptions.WALK);
        noPath(new GridWorld("###", "S=G", "...", "BBB"), PathOptions.WALK);
    }

    @Test void fallsOnlyAsFarAsIsSafe() {
        assertTrue(uses(path(new GridWorld("####", "#..G", "#...", "#...", "S...", "...."), PathOptions.WALK), Kind.FALL));
        noPath(new GridWorld("####", "#..G", "#...", "#...", "#...", "S...", "...."), PathOptions.WALK);
        path(new GridWorld("####", "#..G", "#...", "#...", "#...", "S...", "...."), new PathOptions(false, 0, 4));
    }

    @Test void fallsFurtherIntoWater() {
        path(new GridWorld("####", "#~~G", "#...", "#...", "#...", "#...", "#...", "S...", "...."), PathOptions.WALK);
    }

    @Test void swimsAndClimbsOut() {
        List<PathStep> p = path(new GridWorld("#####", "#~~~#", "S...G", "....."), PathOptions.WALK);
        assertTrue(uses(p, Kind.SWIM));
        noPath(new GridWorld("#####", "#~~~#", "S...#", "....G", "....."), PathOptions.WALK);
    }

    @Test void avoidsLavaAndOtherDangers() {
        noPath(new GridWorld("#####", "##!##", "S...G", "....."), PathOptions.WALK);
        noPath(new GridWorld("##M##", "S...G", "....."), PathOptions.WALK);
        noPath(new GridWorld("#####", "S.^.G", "....."), PathOptions.WALK);
        List<PathStep> p = path(new GridWorld("#####  #####  #####  #####", "##!##  ##!##  #####  #####", "S...G  .....  .....  .....", ".....  .....  .....  ....."), PathOptions.WALK);
        assertTrue(p.stream().anyMatch(s -> s.pos().getZ() == 3), "keeps a distance to the lava when it is cheap");
    }

    @Test void neverCutsACornerOfSomethingHarmful() {
        List<PathStep> p = path(new GridWorld("###  ###", "S^.  ..G", "...  ..."), PathOptions.WALK);
        assertEquals(new BlockPos(0, 1, 1), p.getFirst().pos());
    }

    @Test void climbsLadders() {
        List<PathStep> p = path(new GridWorld("####", "S.L#", "..L#", "..L#", "...G", "...."), PathOptions.WALK);
        assertTrue(uses(p, Kind.CLIMB));
        GridWorld down = new GridWorld("####", "G.L#", "..L#", "..L#", "...S", "....");
        path(down, PathOptions.WALK);
    }

    @Test void opensDoorsButNotIronOnes() {
        path(new GridWorld("###", "SDG", ".D."), PathOptions.WALK);
        path(new GridWorld("###", "SdG", ".d."), PathOptions.WALK);
        noPath(new GridWorld("###", "SIG", ".I."), PathOptions.WALK);
        noPath(new GridWorld("#  #  #", "S  D  G", ".  D  ."), PathOptions.WALK);
    }

    @Test void digsOnlyWhenAllowed() {
        String[] map = {"#####", "S.#.G", "..#..", "..B.."};
        noPath(new GridWorld(map), PathOptions.WALK);
        List<PathStep> p = path(new GridWorld(map), DIG);
        assertEquals(List.of(new BlockPos(2, 2, 0), new BlockPos(2, 1, 0)), p.get(1).breaks());
        noPath(new GridWorld("#####", "S.B.G", "..B..", "..B.."), DIG);
    }

    @Test void prefersWalkingOverDigging() {
        List<PathStep> p = path(new GridWorld("#####  #####", "S.#.G  .....", "..#..  .....", "..#..  ....."), DIG);
        assertTrue(p.stream().allMatch(s -> s.breaks().isEmpty()));
    }

    @Test void neverDigsNextToFluids() {
        noPath(new GridWorld("BBBBB", "S.#.G", "..#..", "..!..", "..B.."), DIG);
        noPath(new GridWorld("BBBBB  BBBBB", "S.#.G  BB~BB", "..#..  BBBBB", "..B..  BBBBB"), DIG);
    }

    @Test void digsDownAndUp() {
        List<PathStep> down = path(new GridWorld("BBB", "BGB", "B#B", "B#B", ".S.", "..."), DIG);
        assertEquals(2, down.size(), "digs one block, then another and drops into the hole below");
        assertTrue(uses(path(new GridWorld("#####", "S####", ".####", "..##G", "...#.", "....."), DIG), Kind.JUMP));
    }

    @Test void pillarsWithTheBlocksItHas() {
        String[] map = {"####", "S.B#", "..B#", "..BG", "....", "...."};
        noPath(new GridWorld(map), PathOptions.WALK);
        noPath(new GridWorld(map), new PathOptions(false, 1, 3));
        List<PathStep> p = path(new GridWorld(map), new PathOptions(false, 2, 3));
        assertEquals(2, p.stream().filter(s -> s.kind() == Kind.PILLAR).count());
    }

    @Test void pillarsOnlyWhereItMay() {
        String[] map = {"####", "S.B#", "..B#", "..BG", "....", "...."};
        BlockPos first = path(new GridWorld(map), new PathOptions(false, 2, 3)).stream().filter(s -> s.kind() == Kind.PILLAR).findFirst().orElseThrow().pos().below();
        List<PathStep> other = path(new GridWorld(new String[]{"#### ####", "S.B# ..B#", "..B# ..B#", "..BG ..B#", ".... ....", ".... ...."}), new PathOptions(false, 3, 3).keeping(first));
        assertTrue(other.stream().noneMatch(s -> s.kind() == Kind.PILLAR && s.pos().below().equals(first)));
    }

    @Test void walksThroughTorchesButDoesNotPillarThere() {
        assertEquals(2, path(new GridWorld("###", "StG", "..."), PathOptions.WALK).size());
        // The only free spot for climbing is next to the torch.
        String[] map = {"#####", "StB##", "t.B##", "..BG#", ".....", "....."};
        noPath(new GridWorld(map), new PathOptions(false, 5, 3));
    }

    @Test void walksToTheEdgeOfWhatIsLoaded() {
        PathSearch.Result r = find(new GridWorld("########??", "S.......??", "........??"), PathOptions.WALK, Goal.near(new BlockPos(500, 1, 0), 1));
        assertFalse(r.complete());
        assertTrue(r.cutOff());
        assertEquals(new BlockPos(7, 1, 0), r.steps().getLast().pos());
    }

    @Test void stopsNearTheGoalIfThatIsEnough() {
        GridWorld w = new GridWorld("######", "S....G", "......");
        assertEquals(3, find(w, PathOptions.WALK, Goal.near(w.goal, 2)).steps().size());
        assertEquals(0, find(w, PathOptions.WALK, Goal.near(w.start, 2)).steps().size());
        assertTrue(find(w, PathOptions.WALK, Goal.near(w.start, 2)).complete());
    }

    @Test void picksTheCheapestOfSeveralGoals() {
        GridWorld w = new GridWorld("#######", "..S....", ".......");
        Goal goal = Goal.any(List.of(Goal.near(new BlockPos(6, 1, 0), 0), Goal.near(new BlockPos(0, 1, 0), 0)));
        assertEquals(new BlockPos(0, 1, 0), find(w, PathOptions.WALK, goal).steps().getLast().pos());
    }

    @Test void weighsABadSpotAgainstALongerWay() {
        assertEquals(new BlockPos(8, 1, 0), endWithBadSpotAt(0, "#########", "..S......", "........."));
        assertEquals(new BlockPos(0, 1, 0), endWithBadSpotAt(0, "#".repeat(30), "..S" + ".".repeat(27), ".".repeat(30)));
        // A bad spot is better than none.
        assertEquals(new BlockPos(0, 1, 0), endWithBadSpotAt(0, "#########", "..S.....#", "........#", "........#"));
    }

    /** Both ends of the world are goals, and the one at x costs 60 ticks extra. */
    private static BlockPos endWithBadSpotAt(int x, String... world) {
        GridWorld w = new GridWorld(world);
        Goal both = Goal.any(List.of(Goal.near(new BlockPos(0, 1, 0), 0), Goal.near(new BlockPos(w.width - 1, 1, 0), 0)));
        PathSearch.Result r = find(w, PathOptions.WALK, new Goal() {
            @Override public boolean isReached(int px, int py, int pz) { return both.isReached(px, py, pz); }
            @Override public double estimate(int px, int py, int pz) { return both.estimate(px, py, pz); }
            @Override public double handicap(int px, int py, int pz) { return px == x ? 60 : 0; }
        });
        assertTrue(r.complete());
        return r.steps().getLast().pos();
    }

    /** Compares with a plain flood fill in random worlds: the search finds a path exactly when there is one. */
    @Test void agreesWithAFloodFill() {
        Random random = new Random(7);
        String kinds = "......####=~!^LFDg";
        int found = 0;
        for (int round = 0; round < 400; round++) {
            StringBuilder[] layers = new StringBuilder[5];
            for (int y = 0; y < layers.length; y++) {
                layers[y] = new StringBuilder();
                for (int z = 0; z < 7; z++) {
                    for (int x = 0; x < 7; x++) layers[y].append(y == 0 ? '#' : kinds.charAt(random.nextInt(y == 1 ? kinds.length() : 9)));
                    layers[y].append(' ');
                }
            }
            GridWorld w = new GridWorld(java.util.Arrays.stream(layers).map(StringBuilder::toString).toArray(String[]::new));
            w.start = new BlockPos(0, 1, 0);
            w.goal = new BlockPos(6, 1, 6);
            for (int y = 1; y < 4; y++) for (BlockPos p : List.of(w.start, w.goal)) w.cells.put(BlockPos.asLong(p.getX(), y, p.getZ()), Cell.AIR);
            PathOptions options = round % 2 == 0 ? PathOptions.WALK : DIG;
            PathSearch.Result r = find(w, options);
            assertEquals(floods(w, options), r.complete(), "round " + round);
            if (r.complete()) found++;
            for (PathStep s : r.steps()) assertFalse(w.cell(s.pos().getX(), s.pos().getY(), s.pos().getZ()).any(Cell.LAVA | Cell.DANGER));
        }
        assertTrue(found > 60 && found < 390, "the worlds must be neither trivial nor impossible, found " + found);
    }

    private static boolean floods(GridWorld w, PathOptions options) {
        record State(BlockPos pos, float height) {}
        Moves moves = new Moves(w, options);
        Deque<State> queue = new ArrayDeque<>(List.of(new State(w.start, 0)));
        Set<BlockPos> seen = new HashSet<>(Set.of(w.start));
        while (!queue.isEmpty()) {
            State s = queue.poll();
            if (s.pos.equals(w.goal)) return true;
            moves.from(s.pos.getX(), s.pos.getY(), s.pos.getZ(), s.height, 0, false, (x, y, z, h, kind, cost, breaks) -> {
                assertTrue(cost > 0 && cost < Double.POSITIVE_INFINITY);
                BlockPos p = new BlockPos(x, y, z);
                if (seen.add(p)) queue.add(new State(p, h));
            });
        }
        return false;
    }
}
