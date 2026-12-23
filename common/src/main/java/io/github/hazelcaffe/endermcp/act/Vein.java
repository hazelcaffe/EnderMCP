package io.github.hazelcaffe.endermcp.act;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Notices blocks that go together with the one the player broke: whole veins and trees on servers with a mod or datapack
 * for that, and plants such as sugar cane whose lower part is gone.
 */
public final class Vein {
    /** Such mods stop at about 100 blocks. */
    private static final int MAX = 256;

    private final Predicate<BlockState> match;
    private Set<BlockPos> around = Set.of();
    private final Set<BlockPos> watched = new LinkedHashSet<>();
    /** Counted already, so that no block counts twice. */
    private final Set<BlockPos> gone = new HashSet<>();
    private int quiet;

    public Vein(Predicate<BlockState> match) { this.match = match; }

    /** Remembers what is connected to a block. Call this while the block is still there. */
    public void before(Level level, BlockPos pos) { around = connected(level, pos); }

    /** The player broke this block. Returns false if it was counted before, because it went together with another one. */
    public boolean broken(Level level, BlockPos pos) {
        // Blocks dug on the way come without a warning.
        watched.addAll(around.contains(pos) ? around : connected(level, pos));
        around = Set.of();
        watched.remove(pos);
        quiet = 0;
        return gone.add(pos);
    }

    /** Call this on every tick. Returns the blocks that have vanished since the last one. */
    public List<BlockPos> tick(Level level, int ticksToWait) {
        List<BlockPos> now = new ArrayList<>();
        for (Iterator<BlockPos> i = watched.iterator(); i.hasNext(); ) {
            BlockPos p = i.next();
            if (match.test(level.getBlockState(p))) continue;
            i.remove();
            if (gone.add(p)) now.add(p);
        }
        if (now.isEmpty()) quiet++;
        else quiet = 0;
        if (quiet > ticksToWait) {
            watched.clear();
            gone.clear();
        }
        return now;
    }

    /** Whether more blocks may be about to vanish: some are left, and the last one went less than so many ticks ago. */
    public boolean isGoing(int ticks) { return !watched.isEmpty() && quiet < ticks; }

    private Set<BlockPos> connected(Level level, BlockPos start) {
        Set<BlockPos> seen = new LinkedHashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        seen.add(start.immutable());
        next.add(start);
        while (!next.isEmpty() && seen.size() < MAX) {
            for (BlockPos p : BlockPos.betweenClosed(next.peek().offset(-1, -1, -1), next.remove().offset(1, 1, 1))) {
                BlockState state = level.getBlockState(p);
                // Sand that falls down isn't broken.
                if (seen.contains(p) || !match.test(state) || state.getBlock() instanceof Fallable) continue;
                BlockPos found = p.immutable();
                seen.add(found);
                next.add(found);
            }
        }
        return seen;
    }
}
