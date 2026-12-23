package io.github.hazelcaffe.endermcp.adapter.create;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.SimpleKineticBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.encased.EncasedCogwheelBlock;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.BlockScan;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Sorts everything nearby that turns into its networks and says which of them don't work. */
final class KineticsTask extends Task {
    private static final int MAX_BLOCKS = 4000;
    private static final int MAX_LISTED = 30;

    private final BlockScan scan;
    private final JsonObject result = new JsonObject();

    KineticsTask(EnderMcp mod, Minecraft mc, int radius) {
        super(mod);
        this.scan = new BlockScan(mc.level, mc.player.blockPosition(), radius, MAX_BLOCKS, BlockState::hasBlockEntity, p -> mc.level.getBlockEntity(p) instanceof KineticBlockEntity);
    }

    @Override public String label() { return "checking Create machines"; }

    @Override public JsonObject progress(Minecraft mc) { return result; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (!scan.run(BlockScan.SLICE_NANOS)) return null;
        Map<Long, List<KineticBlockEntity>> networks = new LinkedHashMap<>();
        List<KineticBlockEntity> loose = new ArrayList<>();
        for (BlockPos p : scan.results()) {
            if (!(mc.level.getBlockEntity(p) instanceof KineticBlockEntity k)) continue;
            if (k.network == null) loose.add(k);
            else networks.computeIfAbsent(k.network, n -> new ArrayList<>()).add(k);
        }
        if (networks.isEmpty() && loose.isEmpty()) throw new ToolException("there are no Create machines or shafts in this area");
        JsonArray list = new JsonArray();
        for (List<KineticBlockEntity> n : networks.values()) {
            if (list.size() >= MAX_LISTED) break;
            float slow = Float.MAX_VALUE, fast = 0;
            boolean overstressed = false;
            JsonArray sources = new JsonArray();
            Map<String, Integer> counts = new TreeMap<>();
            for (KineticBlockEntity k : n) {
                float speed = Math.abs(k.getTheoreticalSpeed());
                slow = Math.min(slow, speed);
                fast = Math.max(fast, speed);
                overstressed |= k.isOverStressed();
                counts.merge(id(k), 1, Integer::sum);
                if (k.source == null && speed > 0 && sources.size() < 10) sources.add(Json.obj("id", id(k), "position", k.getBlockPos()));
            }
            JsonObject blocks = new JsonObject();
            counts.forEach(blocks::addProperty);
            JsonObject o = Json.obj("rpm", slow == fast ? fast : slow + " to " + fast, "blocks", blocks, "nearest", n.getFirst().getBlockPos(), "driven_by", sources);
            if (overstressed) Json.put(o, "problem", "overstressed: it stands still, because its machines need more stress units than its sources give. Add sources, remove machines or slow machines down");
            CreateAdapter.goggles(mc, n.getFirst(), o);
            list.add(o);
        }
        result.add("networks", list);
        JsonArray slow = new JsonArray();
        for (List<KineticBlockEntity> n : networks.values())
            for (KineticBlockEntity k : n)
                if (slow.size() < MAX_LISTED && k.getSpeed() != 0 && !k.isSpeedRequirementFulfilled())
                    slow.add(Json.obj("id", id(k), "position", k.getBlockPos(), "rpm", Math.abs(k.getSpeed()), "needs_rpm", CreateAdapter.neededRpm(k)));
        if (!slow.isEmpty()) result.add("too_slow_to_work", slow);
        JsonArray still = new JsonArray();
        for (KineticBlockEntity k : loose) if (still.size() < MAX_LISTED) still.add(Json.obj("id", id(k), "position", k.getBlockPos(), "relay", k instanceof SimpleKineticBlockEntity || k.getBlockState().getBlock() instanceof EncasedCogwheelBlock ? true : null));
        if (!still.isEmpty()) {
            result.add("not_turning", still);
            Json.put(result, "not_turning_total", loose.size());
            Json.put(result, "note", "What is not turning has no connection to a turning source, or its source is off.");
        }
        return "checked " + scan.results().size() + " blocks";
    }

    private static String id(KineticBlockEntity k) { return Describe.id(k.getBlockState().getBlock()); }
}
