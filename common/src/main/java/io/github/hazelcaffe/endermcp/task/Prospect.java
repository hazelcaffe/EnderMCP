package io.github.hazelcaffe.endermcp.task;

import io.github.hazelcaffe.endermcp.path.Goal;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;

/**
 * Where to dig for someone who doesn't know where the ore is: a staircase to the height where it is common, then a tunnel
 * that goes back and forth, with a few blocks between the lanes.
 */
final class Prospect {
    private static final int STAIRS = 6;
    private static final int STRIDE = 5;
    private static final int LANE = 40;
    /** From one lane to the next. One column in the middle stays unseen, but veins are mostly wider than that, so this finds more per dug block. */
    private static final int APART = 4;
    private static final int MAX_BLOCKED = 8;
    private static final int MAX_LENGTH = 1500;
    /** Keep below the grass, where a tunnel is one. */
    private static final int COVER = 8;

    /** Good heights since Minecraft 1.18. Diamonds are a little more common further down, but there the caves are full of lava. */
    private static final Map<String, Integer> DEEP_WORLD = Map.of("diamond", -53, "redstone", -53, "lapis", -1, "gold", -17, "iron", 15, "copper", 47, "coal", 95, "emerald", 100, "ancient_debris", 15, "quartz", 15);
    /** For worlds that end at 0. */
    private static final Map<String, Integer> OLD_WORLD = Map.of("diamond", 12, "redstone", 12, "lapis", 15, "gold", 16, "iron", 40, "copper", 48, "coal", 50, "emerald", 20, "ancient_debris", 15, "quartz", 15);

    /** The height of the feet in the tunnel. */
    final int level;
    private BlockPos at;
    private BlockPos next;
    private Direction ahead;
    private final Direction aside;
    private boolean changingLane;
    private int left = LANE;
    private int blocked;
    private int length;

    Prospect(LocalPlayer p, int level) {
        this.level = level;
        this.at = p.blockPosition();
        this.ahead = p.getDirection();
        this.aside = ahead.getClockWise();
    }

    /**
     * Where to look for these blocks.
     *
     * @param names IDs of the wanted blocks, without the part before the colon
     */
    static int height(LocalPlayer p, List<String> names) {
        Level level = p.level();
        int here = p.blockPosition().getY();
        int highest = level.dimensionType().hasCeiling() ? 110 : ground(level, p.getBlockX(), p.getBlockZ()) - COVER;
        Map<String, Integer> table = level.getMinBuildHeight() < 0 ? DEEP_WORLD : OLD_WORLD;
        for (String name : names)
            for (Map.Entry<String, Integer> e : table.entrySet()) if (name.contains(e.getKey())) return Math.min(e.getValue(), highest);
        // An ore of another mod. Many are around the height of iron.
        return here < highest ? here : Math.min(table.get("iron"), highest);
    }

    /** The ground below any trees. The client isn't told about the height map that leaves them out. */
    private static int ground(Level level, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
        while (pos.getY() > level.getMinBuildHeight() && !level.getBlockState(pos).isCollisionShapeFullBlock(level, pos) || level.getBlockState(pos).is(BlockTags.LOGS) || level.getBlockState(pos).is(BlockTags.LEAVES)) pos.move(Direction.DOWN);
        return pos.getY();
    }

    /** Whether this block is something that one digs for. */
    static boolean isBuried(String name) { return name.matches("(.*_)?ores?(_.*)?") || name.equals("ancient_debris"); }

    private boolean onLevel() { return Math.abs(at.getY() - level) <= 1; }

    /** The next piece of the way. */
    Goal next() throws ToolException {
        if (length >= MAX_LENGTH) throw new ToolException("dug " + length + " blocks of tunnel at height " + level + " so far. Call mine again to go on");
        if (!onLevel()) {
            int steps = Math.min(STAIRS, Math.abs(level - at.getY()));
            next = at.relative(ahead, steps).above(level > at.getY() ? steps : -steps);
            return Goal.near(next, 1);
        }
        Direction to = changingLane ? aside : ahead;
        next = at.relative(to, Math.min(STRIDE, left)).atY(level);
        return Goal.near(next, 2);
    }

    void reached() {
        blocked = 0;
        int done = Math.max(Math.abs(next.getX() - at.getX()), Math.abs(next.getZ() - at.getZ()));
        length += done;
        boolean stairs = !onLevel();
        at = next;
        // Round and round, so the stairs stay in one place.
        if (stairs) ahead = ahead.getClockWise();
        else if ((left -= done) <= 0) turn();
    }

    private void turn() {
        if (!changingLane) ahead = ahead.getOpposite();
        changingLane = !changingLane;
        left = changingLane ? APART : LANE;
    }

    /** There is water, lava or the like in the way. */
    void blocked(LocalPlayer p, String why) throws ToolException {
        if (++blocked >= MAX_BLOCKED) throw new ToolException("can't dig on from here: " + why + ". Goto somewhere else and call mine again");
        at = p.blockPosition();
        if (!onLevel()) ahead = ahead.getClockWise();
        else turn();
    }

    int length() { return length; }
}
