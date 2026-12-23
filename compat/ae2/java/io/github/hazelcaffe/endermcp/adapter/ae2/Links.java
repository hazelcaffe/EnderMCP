package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.parts.IPartHost;
import appeng.parts.networking.CablePart;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Which devices are connected to each other, as far as one can see it from outside: by cables, or by touching. */
final class Links {
    private static final int MAX_NETWORKS = 12;
    private static final int MAX_GAPS = 12;

    private Links() {}

    private static boolean isBlock(BlockEntity e) { return e instanceof IInWorldGridNodeHost && !(e instanceof IPartHost); }

    private static CablePart cable(BlockEntity e) { return e instanceof IPartHost h && h.getPart(null) instanceof CablePart c ? c : null; }

    static boolean connected(Level level, BlockPos pos, Direction side) {
        BlockEntity a = level.getBlockEntity(pos), b = level.getBlockEntity(pos.relative(side));
        CablePart from = cable(a), to = cable(b);
        if (from != null) return from.isConnected(side);
        if (to != null) return to.isConnected(side.getOpposite());
        return isBlock(a) && isBlock(b);
    }

    /** Whether the network around a block has power, going by its cables. Null if there is no cable to tell. */
    static Boolean powered(Level level, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>(Set.of(start));
        Deque<BlockPos> next = new ArrayDeque<>(seen);
        while (!next.isEmpty() && seen.size() < 200) {
            BlockPos pos = next.remove();
            CablePart cable = cable(level.getBlockEntity(pos));
            if (cable != null) return cable.isPowered();
            for (Direction d : Direction.values()) if (connected(level, pos, d) && seen.add(pos.relative(d))) next.add(pos.relative(d));
        }
        return null;
    }

    /** Lists the networks if there are several, and where only one block is missing between two of them. */
    static void describe(Level level, List<BlockPos> devices, JsonObject into) {
        Set<BlockPos> all = new HashSet<>(devices);
        Map<BlockPos, Integer> network = new HashMap<>();
        List<List<BlockPos>> networks = new ArrayList<>();
        for (BlockPos start : devices) {
            BlockEntity e = level.getBlockEntity(start);
            if (network.containsKey(start) || !(e instanceof IInWorldGridNodeHost)) continue;
            List<BlockPos> members = new ArrayList<>();
            Deque<BlockPos> next = new ArrayDeque<>(List.of(start));
            network.put(start, networks.size());
            while (!next.isEmpty()) {
                BlockPos pos = next.remove();
                members.add(pos);
                for (Direction d : Direction.values()) {
                    BlockPos other = pos.relative(d);
                    if (all.contains(other) && connected(level, pos, d) && network.putIfAbsent(other, networks.size()) == null) next.add(other);
                }
            }
            networks.add(members);
        }
        if (networks.size() < 2) return;
        JsonArray list = new JsonArray(), gaps = new JsonArray();
        for (int i = 0; i < Math.min(MAX_NETWORKS, networks.size()); i++) list.add(network(level, i + 1, networks.get(i)));
        Set<BlockPos> told = new HashSet<>();
        for (BlockPos pos : devices) for (Direction d : Direction.values()) {
            BlockPos between = pos.relative(d), other = pos.relative(d, 2);
            Integer a = network.get(pos), b = network.get(other);
            if (a == null || b == null || a.equals(b) || all.contains(between) || gaps.size() >= MAX_GAPS || !told.add(between)) continue;
            gaps.add(Json.obj("position", between, "block_there", Describe.id(level.getBlockState(between).getBlock()), "between_networks", (Math.min(a, b) + 1) + " and " + (Math.max(a, b) + 1)));
        }
        into.add("separate_networks", list);
        if (!gaps.isEmpty()) into.add("gaps_of_one_block", gaps);
        Json.put(into, "networks_note", "These parts are not connected to each other. Sometimes that is on purpose, such as a subnetwork, or a link through quantum rings or P2P tunnels. A part without power or a gap where a cable is missing often is the fault.");
    }

    private static JsonObject network(Level level, int number, List<BlockPos> members) {
        Map<String, Integer> counts = new TreeMap<>();
        JsonArray energy = new JsonArray();
        for (BlockPos pos : members) {
            BlockEntity e = level.getBlockEntity(pos);
            String id = Describe.id(cable(e) != null ? cable(e).getPartItem().asItem() : level.getBlockState(pos).getBlock().asItem());
            counts.merge(id, 1, Integer::sum);
            if (id.matches(".*(energy_cell|energy_acceptor|vibration_chamber|ae2:controller)$") && energy.size() < 5) energy.add(Json.obj("id", id, "position", pos));
        }
        JsonObject blocks = new JsonObject();
        counts.forEach(blocks::addProperty);
        return Json.obj("network", number, "example_position", members.getFirst(), "has_power", powered(level, members.getFirst()), "blocks", blocks, "energy_from", energy.isEmpty() ? "nothing" : energy);
    }
}
