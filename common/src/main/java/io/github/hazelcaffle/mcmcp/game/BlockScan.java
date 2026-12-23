package io.github.hazelcaffle.mcmcp.game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Predicate;

/**
 * Finds the nearest matching blocks in loaded chunks. It goes through 16-block sections from near to far and stops as
 * soon as nothing closer can turn up. Call {@link #run} on several ticks, so a large search doesn't cause a stutter.
 */
public final class BlockScan {
    /** How long one tick's share of a search may take. */
    public static final long SLICE_NANOS = 4_000_000;

    private record Section(int x, int y, int z, double minDistance) {}

    private record Hit(BlockPos pos, double distance) {}

    private final Level level;
    private final BlockPos center;
    private final double maxDistance;
    private final Predicate<BlockState> match;
    private final Predicate<BlockPos> accept;
    private final int limit;
    private final List<Section> sections = new ArrayList<>();
    private final PriorityQueue<Hit> best = new PriorityQueue<>(Comparator.comparingDouble(Hit::distance).reversed());
    private int next;
    private boolean more;

    public BlockScan(Level level, BlockPos center, int radius, int limit, Predicate<BlockState> match, Predicate<BlockPos> accept) {
        this.level = level;
        this.center = center;
        this.maxDistance = (double) radius * radius;
        this.limit = limit;
        this.match = match;
        this.accept = accept;
        int r = radius;
        for (int x = SectionPos.blockToSectionCoord(center.getX() - r); x <= SectionPos.blockToSectionCoord(center.getX() + r); x++)
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - r); z <= SectionPos.blockToSectionCoord(center.getZ() + r); z++)
                for (int y = Math.max(level.getMinSection(), SectionPos.blockToSectionCoord(center.getY() - r));
                     y <= Math.min(level.getMaxSection() - 1, SectionPos.blockToSectionCoord(center.getY() + r)); y++) {
                    double d = distance(x, center.getX()) + distance(y, center.getY()) + distance(z, center.getZ());
                    if (d <= maxDistance) sections.add(new Section(x, y, z, d));
                }
        sections.sort(Comparator.comparingDouble(Section::minDistance));
    }

    private static double distance(int section, int coordinate) {
        int low = section << 4;
        int d = coordinate < low ? low - coordinate : Math.max(0, coordinate - (low + 15));
        return (double) d * d;
    }

    /** Searches until the time is up. Returns true when finished. */
    public boolean run(long nanos) {
        long end = System.nanoTime() + nanos;
        while (next < sections.size()) {
            Section s = sections.get(next);
            if (best.size() >= limit && s.minDistance > best.peek().distance) {
                more = true;
                next = sections.size();
                break;
            }
            next++;
            scan(s);
            if (System.nanoTime() > end) break;
        }
        return next >= sections.size();
    }

    private void scan(Section s) {
        LevelChunk chunk = level.getChunkSource().getChunk(s.x, s.z, ChunkStatus.FULL, false) instanceof LevelChunk c ? c : null;
        if (chunk == null) return;
        LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(s.y));
        if (!section.maybeHas(match)) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++)
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++) {
                    if (!match.test(section.getBlockState(x, y, z))) continue;
                    pos.set((s.x << 4) + x, (s.y << 4) + y, (s.z << 4) + z);
                    double d = pos.distSqr(center);
                    if (d > maxDistance) continue;
                    if (best.size() >= limit && d >= best.peek().distance) {
                        more = true;
                        continue;
                    }
                    if (!accept.test(pos)) continue;
                    best.add(new Hit(pos.immutable(), d));
                    if (best.size() > limit) {
                        best.poll();
                        more = true;
                    }
                }
    }

    /** Nearest first. */
    public List<BlockPos> results() {
        return best.stream().sorted(Comparator.comparingDouble(Hit::distance)).map(Hit::pos).toList();
    }

    /** Whether there are, or may be, more matches than were asked for. */
    public boolean hasMore() { return more; }
}
