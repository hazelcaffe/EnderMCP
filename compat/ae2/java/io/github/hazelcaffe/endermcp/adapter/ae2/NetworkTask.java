package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.implementations.IPowerChannelState;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.orientation.BlockOrientation;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.storage.cells.CellState;
import appeng.block.networking.ControllerBlock;
import appeng.blockentity.AEBaseBlockEntity;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.client.gui.me.networktool.NetworkStatusScreen;
import appeng.core.definitions.AEItems;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.menu.me.networktool.MachineGroup;
import appeng.menu.me.networktool.NetworkStatus;
import appeng.menu.me.networktool.NetworkStatusMenu;
import appeng.parts.AEBasePart;
import appeng.parts.networking.CablePart;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.BlockScan;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.task.StationTask;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Looks at all AE2 devices nearby and lists what is wrong. With a network tool, also reads the network's own numbers. */
final class NetworkTask extends Task {
    private static final int MAX_DEVICES = 4000;
    private static final int MAX_LISTED = 40;

    private final BlockScan scan;
    private final JsonObject result = new JsonObject();
    private Tool tool;
    private boolean scanned;

    NetworkTask(EnderMcp mod, Minecraft mc, BlockPos center, int radius) {
        super(mod);
        this.scan = new BlockScan(mc.level, center, radius, MAX_DEVICES, BlockState::hasBlockEntity, p -> isDevice(mc.level.getBlockEntity(p)));
    }

    static boolean isDevice(BlockEntity e) { return e instanceof IInWorldGridNodeHost || e instanceof AEBaseBlockEntity; }

    @Override public String label() { return "checking the ME network"; }

    @Override public boolean usesScreen(Screen screen) { return tool != null && tool.usesScreen(screen); }

    @Override public JsonObject progress(Minecraft mc) { return result; }

    @Override public void end(Minecraft mc) { if (tool != null) tool.end(mc); }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (!scanned) {
            if (!scan.run(BlockScan.SLICE_NANOS)) return null;
            scanned = true;
            List<BlockPos> found = scan.results();
            if (found.isEmpty()) throw new ToolException("there are no AE2 devices in this area");
            summary(mc, found);
            Links.describe(mc.level, found, result);
            if (Items.count(mc.player.getInventory(), s -> AEItems.NETWORK_TOOL.is(s)) == 0) {
                Json.put(result, "note", "Carry an ae2:network_tool to also get power, channel and machine totals of the network.");
                return "checked " + found.size() + " blocks";
            }
            BlockPos at = found.stream().filter(p -> mc.level.getBlockState(p).getBlock() instanceof ControllerBlock).findFirst()
                    .orElse(found.stream().filter(p -> mc.level.getBlockEntity(p) instanceof IInWorldGridNodeHost).findFirst().orElse(null));
            if (at == null) return "checked " + found.size() + " blocks";
            tool = new Tool(mod, at, result);
        }
        return tool.tick(mc);
    }

    private void summary(Minecraft mc, List<BlockPos> found) {
        Map<String, Integer> counts = new TreeMap<>();
        JsonArray problems = new JsonArray(), full = new JsonArray();
        int[] problemCount = {0};
        for (BlockPos pos : found) {
            BlockEntity e = mc.level.getBlockEntity(pos);
            if (e instanceof IPartHost host) {
                for (Direction d : SIDES) {
                    IPart part = host.getPart(d);
                    if (part == null) continue;
                    String id = Describe.id(part.getPartItem().asItem());
                    counts.merge(id, 1, Integer::sum);
                    String wrong = problem(part);
                    if (wrong != null && problemCount[0]++ < MAX_LISTED) problems.add(Json.obj("id", id, "position", pos, "side", d == null ? null : d.getName(), "problem", wrong));
                    if (part instanceof CablePart cable) for (Direction s : Direction.values()) if (cable.getChannelsOnSide(s) >= (id.contains("dense") ? 32 : 8) && full.size() < MAX_LISTED) {
                        full.add(Json.obj("id", id, "position", pos, "side", s.getName()));
                        break;
                    }
                }
                continue;
            }
            String id = Describe.id(mc.level.getBlockState(pos).getBlock()), wrong = problem(mc, pos, e);
            counts.merge(id, 1, Integer::sum);
            if (wrong != null && problemCount[0]++ < MAX_LISTED) problems.add(Json.obj("id", id, "position", pos, "problem", wrong));
        }
        JsonObject devices = new JsonObject();
        counts.forEach(devices::addProperty);
        result.add("devices", devices);
        result.add("problems", problems);
        if (problemCount[0] > MAX_LISTED) Json.put(result, "problems_in_total", problemCount[0]);
        if (!full.isEmpty()) result.add("cables_with_all_channels_used", full);
    }

    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    static String problem(IPart part) {
        if (!(part instanceof AEBasePart p)) return null;
        if (p instanceof CablePart) return p.isPowered() ? null : "no power";
        if (p.isMissingChannel()) return "no channel";
        // Only parts that say so tell the client whether they have power.
        return part instanceof appeng.parts.reporting.AbstractReportingPart && !p.isPowered() ? "no power" : null;
    }

    static String problem(BlockState state, BlockEntity e) {
        if (state.getBlock() instanceof ControllerBlock) {
            String s = state.getValue(ControllerBlock.CONTROLLER_STATE).getSerializedName();
            return s.equals("online") ? null : s.equals("conflicted") ? "controller conflict: the controller blocks must form one shape without crossings, at most 7 long each way" : "no power";
        }
        if (e instanceof DriveBlockEntity drive) {
            for (int i = 0; i < drive.getCellCount(); i++) if (drive.getCellStatus(i) == CellState.FULL) return drive.isPowered() ? "a storage cell is full" : "no power";
            return drive.isPowered() ? null : "no power or channel";
        }
        if (e instanceof CraftingBlockEntity c && !c.isFormed()) return "not part of a crafting CPU. All its blocks together must form a full cuboid";
        if (e instanceof IPowerChannelState s && !s.isActive()) return s.isPowered() ? "no channel" : "no power or channel";
        return null;
    }

    private static String problem(Minecraft mc, BlockPos pos, BlockEntity e) {
        String own = problem(mc.level.getBlockState(pos), e);
        // Some blocks, such as pattern providers, don't show whether they have power. Their cables do.
        if (own != null || !(e instanceof IInWorldGridNodeHost) || e instanceof DriveBlockEntity || e instanceof IPowerChannelState) return own;
        return Boolean.FALSE.equals(Links.powered(mc.level, pos)) ? "no power: the cables that it is connected to have none" : null;
    }

    /** Everything the client knows about one block. */
    static JsonObject inspect(Minecraft mc, BlockPos pos) throws ToolException {
        BlockEntity e = mc.level.getBlockEntity(pos);
        BlockState state = mc.level.getBlockState(pos);
        if (!isDevice(e)) throw new ToolException("There is no AE2 device at " + pos.toShortString() + ", only " + Describe.id(state.getBlock()) + ".");
        JsonObject o = Json.obj("position", pos);
        if (e instanceof IPartHost host) {
            JsonArray parts = new JsonArray();
            for (Direction d : SIDES) {
                IPart part = host.getPart(d);
                if (part == null) continue;
                JsonObject p = Json.obj("id", Describe.id(part.getPartItem().asItem()), "place", d == null ? "center" : d.getName(), "problem", problem(part));
                if (part instanceof CablePart cable) {
                    JsonObject channels = new JsonObject();
                    for (Direction s : Direction.values()) if (cable.isConnected(s) || host.getPart(s) != null) channels.addProperty(s.getName(), cable.getChannelsOnSide(s));
                    p.add("channels_by_side", channels);
                }
                parts.add(p);
            }
            o.add("parts", parts);
            return o;
        }
        Json.put(o, "id", Describe.id(state.getBlock()));
        JsonObject properties = Describe.state(state);
        if (!properties.isEmpty()) o.add("properties", properties);
        Json.put(o, "problem", problem(mc, pos, e));
        if (e instanceof IInWorldGridNodeHost) {
            JsonObject neighbours = new JsonObject();
            for (Direction d : Direction.values()) {
                BlockPos next = pos.relative(d);
                if (mc.level.getBlockEntity(next) != null) neighbours.addProperty(d.getName(), Describe.id(mc.level.getBlockState(next).getBlock()) + (Links.connected(mc.level, pos, d) ? ", connected" : ""));
            }
            o.add("next_to", neighbours);
        }
        if (e instanceof PatternProviderLogicHost) Json.put(o, "note", "Which patterns are inside is only known while it is open: use interact_block, then read_screen.");
        if (e instanceof AEBaseBlockEntity a) {
            try {
                Json.put(o, "front", BlockOrientation.get(state).getSide(appeng.api.orientation.RelativeSide.FRONT).getName());
            } catch (RuntimeException x) {
                EnderMcp.LOG.debug("{} has no front", a.getClass());
            }
        }
        if (e instanceof DriveBlockEntity drive) {
            JsonArray cells = new JsonArray();
            for (int i = 0; i < drive.getCellCount(); i++) {
                if (drive.getCellItem(i) == null) continue;
                cells.add(Json.obj("bay", i, "cell", Describe.id(drive.getCellItem(i)), "state", switch (drive.getCellStatus(i)) {
                    case ABSENT -> "unknown";
                    case EMPTY -> "empty";
                    case NOT_EMPTY -> "has room";
                    case TYPES_FULL -> "takes no new kinds of items";
                    case FULL -> "full";
                }));
            }
            o.add("cells", cells);
            Json.put(o, "free_bays", drive.getCellCount() - cells.size());
        }
        return o;
    }

    /** Reads the screen of the network tool. */
    private static final class Tool extends StationTask {
        private final JsonObject result;
        private int ticks;

        Tool(EnderMcp mod, BlockPos at, JsonObject result) {
            super(mod, at, 0);
            this.result = result;
        }

        @Override public String label() { return "using the network tool"; }

        @Override protected String stationName() { return "network status"; }

        @Override protected boolean isStation(BlockState state) { return true; }

        @Override protected boolean accepts(AbstractContainerMenu menu) { return menu instanceof NetworkStatusMenu; }

        @Override
        protected boolean prepare(Minecraft mc) throws ToolException {
            if (AEItems.NETWORK_TOOL.is(mc.player.getMainHandItem())) return true;
            Items.hold(mc, Items.find(mc.player.getInventory(), s -> AEItems.NETWORK_TOOL.is(s)));
            return false;
        }

        @Override
        protected String work(Minecraft mc, AbstractContainerMenu menu) {
            NetworkStatus s = mc.screen instanceof NetworkStatusScreen screen ? Hidden.read(NetworkStatusScreen.class, "status", screen, NetworkStatus.class) : null;
            // The screen starts with zeros until the server has answered.
            if (++ticks < 40 && (s == null || s.getGroupedMachines().isEmpty())) return null;
            if (s == null) return "checked the devices, but could not read the network tool";
            JsonArray machines = new JsonArray();
            for (MachineGroup g : s.getGroupedMachines().stream().sorted(MachineGroup.COMPARATOR).toList())
                machines.add(Json.obj("id", g.getDisplay().getId(), "count", g.getCount(), "power_use", g.getIdlePowerUsage(), "missing_channel", g.isMissingChannel() ? true : null));
            result.add("network", Json.obj("channels_used", s.getChannelsUsed(), "power_stored_ae", s.getStoredPower(), "power_capacity_ae", s.getMaxStoredPower(),
                    "power_in_ae_per_tick", s.getAveragePowerInjection(), "power_use_ae_per_tick", s.getAveragePowerUsage(), "machines", machines));
            return "checked the network";
        }
    }
}
