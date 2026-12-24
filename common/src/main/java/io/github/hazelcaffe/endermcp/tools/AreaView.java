package io.github.hazelcaffe.endermcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Sighting;
import io.github.hazelcaffe.endermcp.game.Worlds;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** All blocks of a box in one answer, drawn as text: to check a building or a hole, or to find a flat place. */
final class AreaView {
    static final int MAX_BLOCKS = 4096, MAX_COLUMNS = 1024;
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final char AIR = '.', UNKNOWN = '?', REST = '*';

    private final ClientLevel level;
    private final boolean fair;
    private final BlockPos min, max;
    private final Map<String, Character> letters = new LinkedHashMap<>();
    private final Map<String, Integer> counts = new TreeMap<>();
    private boolean unknown, rest;

    AreaView(ClientLevel level, boolean fair, BlockPos a, BlockPos b) {
        this.level = level;
        this.fair = fair;
        min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }

    JsonObject layers() throws ToolException {
        long blocks = columns() * (max.getY() - min.getY() + 1L);
        if (blocks > MAX_BLOCKS) throw new ToolException("That box has " + blocks + " blocks. Ask for at most " + MAX_BLOCKS + " at a time, such as 32 x 4 x 32.");
        JsonArray layers = new JsonArray();
        for (int y = max.getY(); y >= min.getY(); y--) {
            JsonArray rows = new JsonArray();
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                StringBuilder row = new StringBuilder();
                for (int x = min.getX(); x <= max.getX(); x++) row.append(letter(new BlockPos(x, y, z)));
                rows.add(row.toString());
            }
            layers.add(Json.obj("y", y, "rows", rows));
        }
        return answer("layers", layers, "Each row is one z, starting at " + min.getZ() + ". Each letter in it is one x, starting at " + min.getX() + ".");
    }

    /** The highest block in the box of every column, plants and other things that are simply replaced aside. */
    JsonObject surface() throws ToolException {
        if (columns() > MAX_COLUMNS) throw new ToolException("That area has " + columns() + " columns. Ask for at most " + MAX_COLUMNS + " at a time, such as 32 x 32.");
        JsonArray heights = new JsonArray(), rows = new JsonArray();
        for (int z = min.getZ(); z <= max.getZ(); z++) {
            JsonArray line = new JsonArray();
            StringBuilder row = new StringBuilder();
            for (int x = min.getX(); x <= max.getX(); x++) {
                BlockPos top = new BlockPos(x, max.getY(), z);
                boolean loaded = Worlds.isLoaded(level, top);
                while (loaded && top.getY() >= min.getY() && isNothing(level.getBlockState(top))) top = top.below();
                boolean found = loaded && top.getY() >= min.getY();
                if (found) line.add(top.getY());
                else line.add((Number) null);
                row.append(found || !loaded ? letter(top) : AIR);
            }
            heights.add(line);
            rows.add(row.toString());
        }
        JsonObject o = answer("heights", heights, "One row per z, starting at " + min.getZ() + ", one entry per x, starting at " + min.getX() + ". heights has the y of the highest block, null if there is none between the two y.");
        o.add("top_blocks", rows);
        return o;
    }

    private static boolean isNothing(BlockState s) { return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty(); }

    private long columns() { return (max.getX() - min.getX() + 1L) * (max.getZ() - min.getZ() + 1L); }

    private char letter(BlockPos pos) {
        // An ore that is buried stays a secret when the user wants fair play.
        if (!Worlds.isLoaded(level, pos) || fair && !Sighting.isOpen(level, pos)) {
            unknown = true;
            return UNKNOWN;
        }
        BlockState state = level.getBlockState(pos);
        String id = Describe.id(state.getBlock());
        counts.merge(id, 1, Integer::sum);
        if (state.isAir()) return AIR;
        Character c = letters.get(id);
        if (c != null) return c;
        if (letters.size() == LETTERS.length()) {
            rest = true;
            return REST;
        }
        c = LETTERS.charAt(letters.size());
        letters.put(id, c);
        return c;
    }

    private JsonObject answer(String name, JsonArray drawing, String how) {
        JsonObject key = new JsonObject();
        key.addProperty(String.valueOf(AIR), "air");
        letters.forEach((id, c) -> key.addProperty(String.valueOf(c), id));
        if (unknown) key.addProperty(String.valueOf(UNKNOWN), fair ? "hidden behind other blocks, or too far away to see" : "too far away to see");
        if (rest) key.addProperty(String.valueOf(REST), "another block, see counts");
        JsonObject o = Json.obj("from", min, "to", max, "how_to_read", how, "key", key), found = new JsonObject();
        counts.forEach(found::addProperty);
        o.add("counts", found);
        o.add(name, drawing);
        return o;
    }
}
