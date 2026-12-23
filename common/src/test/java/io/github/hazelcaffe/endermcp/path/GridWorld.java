package io.github.hazelcaffe.endermcp.path;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * A small world drawn with characters. Each layer is a drawing seen from above, from the bottom up. Columns are x and
 * rows are z. {@code S} and {@code G} are air, and mark the start and the goal.
 */
final class GridWorld implements PathWorld {
    static final Map<Character, Cell> KEY = Map.ofEntries(
            Map.entry('.', Cell.AIR), Map.entry('S', Cell.AIR), Map.entry('G', Cell.AIR),
            Map.entry('#', new Cell(Cell.SOLID, 0, 1, 20)),
            Map.entry('B', new Cell(Cell.SOLID, 0, 1, Cell.NEVER)),
            Map.entry('g', new Cell(Cell.SOLID | Cell.FALLS, 0, 1, 10)),
            Map.entry('=', new Cell(Cell.SOLID, 0, 0.5f, 20)),
            Map.entry('-', new Cell(Cell.SOLID, 0.5f, 1, 20)),
            Map.entry('_', new Cell(Cell.SOLID, 0, 0.0625f, 1)),
            Map.entry('F', new Cell(Cell.SOLID, 0, 1.5f, Cell.NEVER)),
            Map.entry('L', new Cell(Cell.SOLID | Cell.CLIMB, 0, 1, Cell.NEVER)),
            Map.entry('~', new Cell(Cell.WATER, 0, 0, Cell.NEVER)),
            Map.entry('!', new Cell(Cell.LAVA, 0, 0, Cell.NEVER)),
            Map.entry('^', new Cell(Cell.SOLID | Cell.DANGER, 0, 0.9f, Cell.NEVER)),
            Map.entry('M', new Cell(Cell.SOLID | Cell.HOT_FLOOR, 0, 1, Cell.NEVER)),
            Map.entry('D', new Cell(Cell.SOLID | Cell.DOOR | Cell.DOOR_BY_HAND | Cell.DOOR_ALONG_X, 0, 1, Cell.NEVER)),
            Map.entry('d', new Cell(Cell.SOLID | Cell.DOOR | Cell.DOOR_BY_HAND | Cell.DOOR_ALONG_X | Cell.DOOR_OPEN, 0, 1, Cell.NEVER)),
            Map.entry('I', new Cell(Cell.SOLID | Cell.DOOR | Cell.DOOR_ALONG_X, 0, 1, Cell.NEVER)),
            Map.entry('t', new Cell(Cell.FILLED, 0, 0, Cell.NEVER)),
            Map.entry('?', Cell.OUTSIDE));

    private static final Cell WALL = KEY.get('B');
    final Map<Long, Cell> cells = new HashMap<>();
    final int width, depth, layers;
    BlockPos start, goal;
    Cell outside = WALL;

    GridWorld(String... drawings) {
        layers = drawings.length;
        String[] first = drawings[0].strip().split("\\s+");
        depth = first.length;
        width = first[0].length();
        for (int y = 0; y < layers; y++) {
            String[] rows = drawings[y].strip().split("\\s+");
            if (rows.length != depth) throw new IllegalArgumentException("layer " + y + " has " + rows.length + " rows");
            for (int z = 0; z < depth; z++) {
                if (rows[z].length() != width) throw new IllegalArgumentException("layer " + y + " row " + z);
                for (int x = 0; x < width; x++) {
                    char c = rows[z].charAt(x);
                    cells.put(BlockPos.asLong(x, y, z), KEY.get(c));
                    if (c == 'S') start = new BlockPos(x, y, z);
                    if (c == 'G') goal = new BlockPos(x, y, z);
                }
            }
        }
    }

    @Override
    public Cell cell(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= width || z >= depth) return outside;
        if (y < 0) return WALL;
        return cells.getOrDefault(BlockPos.asLong(x, y, z), Cell.AIR);
    }
}
