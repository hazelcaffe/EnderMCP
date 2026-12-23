package io.github.hazelcaffe.endermcp.game;

import io.github.hazelcaffe.endermcp.act.Aim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Remembers which blocks of some kinds the player has had in view, for playing without knowing what is hidden in the
 * ground. A block counts once there is a free line from the eyes to one of its sides. The player can turn around at any
 * time, so all directions count, and so does the dark.
 */
public final class Sighting {
    /** Far enough for a cave, and a player hardly recognises ore from further away. */
    public static final int RANGE = 24;
    private static final int LIMIT = 200;
    private static final int PAUSE_TICKS = 4;

    private final Predicate<BlockState> match;
    private final Set<BlockPos> seen = new LinkedHashSet<>();
    private BlockScan scan;
    private int pause;

    public Sighting(Predicate<BlockState> match) { this.match = match; }

    /** Looks around every few ticks. Returns true when something new has come into view. */
    public boolean glance(Minecraft mc) {
        if (scan == null && ++pause < PAUSE_TICKS) return false;
        int before = seen.size();
        return look(mc) && seen.size() > before;
    }

    /** Looks around now, which can take several calls. Returns true when done. */
    public boolean look(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (scan == null) scan = new BlockScan(mc.level, p.blockPosition(), RANGE, LIMIT, match, pos -> !seen.contains(pos) && canSee(p, pos, RANGE));
        if (!scan.run(BlockScan.SLICE_NANOS)) return false;
        seen.addAll(scan.results());
        scan = null;
        pause = 0;
        return true;
    }

    /** What has been seen and is still there, as far as the player can know. */
    public List<BlockPos> remembered(Level level) {
        seen.removeIf(pos -> !match.test(level.getBlockState(pos)));
        return List.copyOf(seen);
    }

    /** Whether there is a free line from the player's eyes to this block. */
    public static boolean canSee(LocalPlayer p, BlockPos pos, double range) {
        // Most blocks are buried. Finding that out is much cheaper than looking for a line of sight.
        return isOpen(p.level(), pos) && Aim.visiblePoint(p, p.getEyePosition(), pos, null, range) != null;
    }

    /** Whether at least one side isn't covered by a full block, so that it could be seen from somewhere. */
    public static boolean isOpen(Level level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos side = pos.relative(d);
            if (!level.getBlockState(side).isCollisionShapeFullBlock(level, side)) return true;
        }
        return false;
    }
}
