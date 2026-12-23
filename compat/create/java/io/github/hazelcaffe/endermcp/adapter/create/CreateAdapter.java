package io.github.hazelcaffe.endermcp.adapter.create;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation;
import com.simibubi.create.content.contraptions.IDisplayAssemblyExceptions;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters.BuiltInTask;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ToolBuilder;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Lets the AI work with Create and its add-ons: read machines, set their dials and filters, find out why they stand still. */
public final class CreateAdapter implements EnderMcpAdapter {
    /** Dials with few positions are listed in full. */
    private static final int MAX_OPTIONS = 40;

    @Override public String modId() { return "create"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("Create and its add-ons: create_guide explains machines, create_inspect and create_kinetics show state and faults, create_set_value and create_set_filter set them.");

        registrar.tool("guide")
                .description("Search what Create and its add-ons explain about their machines, in tooltips and ponder scenes: how each one works, what goes where, what it needs. Read this before building.")
                .param(Param.string("search", "The machine or topic, such as mechanical press or belt.").required())
                .param(Param.integer("limit", "Most pages to return. Default 6.", 1, 30))
                .readOnly()
                .handler(Manual::search);

        at(registrar.tool("inspect")
                .description("Look closely at one Create machine: speed and the speed it needs, whether it is overstressed, from where it can be driven, contents, and its value boxes and filters. With engineer's goggles on also stress and everything else that goggles show."))
                .readOnly()
                .handler(CreateAdapter::inspect);

        registrar.tool("kinetics")
                .description("Check everything nearby that turns: which networks there are, how fast, driven by what, which are overstressed and which parts don't turn at all. Use this first when a machine doesn't work.")
                .param(Param.integer("radius", "How far to look, in blocks. Default 24.", 1, 64))
                .task(call -> new BuiltInTask(new KineticsTask(EnderMcp.get(), call.minecraft(), call.integer("radius", 24))));

        at(registrar.tool("set_value")
                .description("Set the dial of a machine, such as the speed of a creative motor or rotation speed controller, the mode of a mechanical arm, the amount of a filter or the delay of a pulse repeater. create_inspect lists the dials with their options."))
                .param(Param.string("value", "A number, or one of the options that create_inspect lists.").required())
                .param(Param.string("row", "For dials with several rows, such as directions of rotation: which one. Default: the current one."))
                .param(Param.integer("box", "Which box, as numbered by create_inspect. Default: the first that is a dial.", 0, 50))
                .task(CreateAdapter::setValue);

        at(registrar.tool("set_filter")
                .description("Set or clear the filter of a machine, such as a funnel, deployer, saw or basin, by clicking it with an item. The item isn't used up, unless it is one of Create's own filters."))
                .param(Param.string("item", "Item ID. You need one in the inventory. Leave out to clear the filter."))
                .param(Param.choice("side", "For machines with a filter on several sides.", "down", "up", "north", "south", "west", "east"))
                .param(Param.integer("box", "Which box, as numbered by create_inspect. Default: the first filter.", 0, 50))
                .task(CreateAdapter::setFilter);
    }

    private static ToolBuilder at(ToolBuilder tool) {
        return tool.param(Param.integer("x", "Block X.", -30_000_000, 30_000_000).required()).param(Param.integer("y", "Block Y.", -2048, 2048).required())
                .param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000).required());
    }

    private static BlockPos pos(ToolCall call) { return new BlockPos(call.integer("x", 0), call.integer("y", 0), call.integer("z", 0)); }

    // ---- looking ----

    private static JsonElement inspect(ToolCall call) throws AdapterException {
        Minecraft mc = call.minecraft();
        BlockPos pos = pos(call);
        BlockEntity e = mc.level.getBlockEntity(pos);
        String id = Describe.id(mc.level.getBlockState(pos).getBlock());
        if (!(e instanceof SmartBlockEntity) && !(e instanceof IHaveGoggleInformation)) throw new AdapterException("There is no Create machine at " + pos.toShortString() + ", only " + id + ". get_block shows what other blocks tell.");
        JsonObject o = Json.obj("id", id, "position", pos);
        JsonObject properties = Describe.state(mc.level.getBlockState(pos));
        if (!properties.isEmpty()) o.add("properties", properties);
        if (e instanceof KineticBlockEntity k) {
            Json.put(o, "rpm", k.getSpeed());
            if (k.isOverStressed()) Json.put(o, "problem", "overstressed, so it stands still. create_kinetics shows its network");
            else if (k.getSpeed() == 0) Json.put(o, "problem", "not turning");
            else if (!k.isSpeedRequirementFulfilled()) Json.put(o, "problem", "turns too slowly to work");
            if (k.getBlockState().getBlock() instanceof IRotate r) {
                if (neededRpm(k) > 0) Json.put(o, "needs_rpm", neededRpm(k));
                o.add("takes_rotation", rotation(mc, pos, k.getBlockState(), r));
            }
        }
        if (e instanceof FluidTankBlockEntity && !mc.player.isCreative())
            Json.put(o, "by_hand", "Clicking a tank with a bucket does nothing to it in survival, and spills the bucket. An item drain with a mechanical pump and pipes fills it, a spout or a pump empties it.");
        if (e instanceof DepotBlockEntity depot) {
            Json.put(o, "holds", depot.getHeldItem().isEmpty() ? "nothing" : Describe.stack(depot.getHeldItem()));
            Json.put(o, "how", "Put an item on it with interact_block and face up, and take it again the same way without an item.");
        }
        if (e instanceof BeltBlockEntity belt) {
            BeltBlockEntity all = belt.getControllerBE();
            JsonArray items = new JsonArray();
            if (all != null && all.getInventory() != null) for (TransportedItemStack t : all.getInventory().getTransportedItems()) items.add(Describe.stack(t.stack));
            o.add("carries", items);
            Json.put(o, "how", "Throw items onto it: look_at its middle, then drop_item. Funnels, chutes and arms load it too.");
        }
        goggles(mc, e, o);
        if (e instanceof SmartBlockEntity smart) {
            JsonArray boxes = new JsonArray();
            List<Boxes.Box> all = Boxes.of(smart);
            for (int i = 0; i < all.size(); i++) boxes.add(settings(mc, all.get(i), i));
            if (!boxes.isEmpty()) o.add("boxes", boxes);
        }
        return o;
    }

    /** The least speed that a machine works at, or 0. */
    static float neededRpm(KineticBlockEntity k) { return k.getBlockState().getBlock() instanceof IRotate r ? r.getMinimumRequiredSpeedLevel().getSpeedValue() : 0; }

    /** Where a machine can be driven from, also for machines of add-ons that no guide text covers. */
    private static JsonObject rotation(Minecraft mc, BlockPos pos, BlockState state, IRotate r) {
        List<String> shafts = new ArrayList<>();
        for (Direction d : Direction.values()) if (r.hasShaftTowards(mc.level, pos, state, d)) shafts.add(d.getName());
        JsonObject o = new JsonObject();
        if (!shafts.isEmpty()) Json.put(o, "shaft_at", shafts);
        String cog = ICogWheel.isLargeCog(state) ? "large" : ICogWheel.isSmallCog(state) ? "small" : null;
        if (cog != null) Json.put(o, "cogwheel", cog + ", around the " + r.getRotationAxis(state).getName() + " axis. A cogwheel with the same axis next to it drives it");
        return o;
    }

    /** What the player would read when looking at the block, which is more with goggles on. */
    static void goggles(Minecraft mc, BlockEntity e, JsonObject o) {
        List<Component> lines = new ArrayList<>();
        boolean on = GogglesItem.isWearingGoggles(mc.player);
        if (on && e instanceof IHaveGoggleInformation g) g.addToGoggleTooltip(lines, false);
        if (e instanceof IHaveHoveringInformation h) h.addToTooltip(lines, false);
        if (e instanceof IDisplayAssemblyExceptions x) x.addExceptionToTooltip(lines);
        List<String> text = lines.stream().map(l -> Json.untrusted(l.getString()).strip()).filter(l -> !l.isEmpty()).toList();
        if (!text.isEmpty()) Json.put(o, on ? "goggles_show" : "shows", text);
        if (!on && e instanceof IHaveGoggleInformation) Json.put(o, "note", "Put on create:goggles with the equip tool to see stress and contents.");
    }

    // ---- boxes ----

    private static ValueSettingsBoard board(Minecraft mc, Boxes.Box box) {
        if (!box.behaviour().acceptsValueSettings()) return null;
        return box.behaviour().createBoard(mc.player, new BlockHitResult(Vec3.ZERO, box.side() == null ? Direction.UP : box.side(), BlockPos.ZERO, false));
    }

    static String format(Boxes.Box box, ValueSettings value) {
        ValueSettingsBoard board = board(Minecraft.getInstance(), box);
        return board == null ? "" : board.formatter().format(value).getString().strip();
    }

    static JsonObject settings(Minecraft mc, Boxes.Box box, int index) {
        JsonObject o = Json.obj("box", index, "side", box.side() == null ? null : box.side().getName());
        if (box.isFilter()) {
            var stack = box.filter().getFilter(box.side() == null ? Direction.UP : box.side());
            Json.put(o, "filter", stack.isEmpty() ? "none" : Describe.id(stack.getItem()));
        }
        ValueSettingsBoard board = board(mc, box);
        if (board == null) return o;
        ValueSettings now = box.behaviour().getValueSettings();
        Json.put(o, "dial", board.title().getString());
        Json.put(o, "value", now.value());
        String text = format(box, now);
        if (!text.equals(String.valueOf(now.value()))) Json.put(o, "value_shown", text);
        if (board.rows().size() > 1) {
            Json.put(o, "row", board.rows().get(Math.min(now.row(), board.rows().size() - 1)).getString());
            Json.put(o, "rows", board.rows().stream().map(Component::getString).toList());
        }
        Json.put(o, "max", board.maxValue());
        List<String> options = options(box, board, now.row());
        if (options != null) Json.put(o, "options", options);
        return o;
    }

    /** The names of a dial's positions, or null if they are only numbers. */
    private static List<String> options(Boxes.Box box, ValueSettingsBoard board, int row) {
        if (board.maxValue() >= MAX_OPTIONS || box.isFilter()) return null;
        List<String> out = new ArrayList<>();
        boolean names = false;
        for (int i = 0; i <= board.maxValue(); i++) {
            String s = board.formatter().format(new ValueSettings(row, i)).getString().strip();
            names |= !s.equals(String.valueOf(i));
            out.add(s);
        }
        return names ? out : null;
    }

    private static List<Boxes.Box> boxes(Minecraft mc, BlockPos pos) throws AdapterException {
        if (!(mc.level.getBlockEntity(pos) instanceof SmartBlockEntity be)) throw new AdapterException("There is no Create machine at " + pos.toShortString() + ", only " + Describe.id(mc.level.getBlockState(pos).getBlock()) + ".");
        return Boxes.of(be);
    }

    private static BuiltInTask setValue(ToolCall call) throws Exception {
        Minecraft mc = call.minecraft();
        BlockPos pos = pos(call);
        List<Boxes.Box> all = boxes(mc, pos);
        int index = call.integer("box", -1);
        for (int i = 0; index < 0 && i < all.size(); i++) if (board(mc, all.get(i)) != null) index = i;
        ValueSettingsBoard board = index >= 0 && index < all.size() ? board(mc, all.get(index)) : null;
        if (board == null) throw new AdapterException(call.has("box") ? "Box " + index + " is not a dial. create_inspect lists the boxes." : "This block has no dial.");
        Boxes.Box box = all.get(index);
        int row = box.behaviour().getValueSettings().row();
        if (call.has("row")) {
            row = -1;
            for (int i = 0; i < board.rows().size(); i++) if (board.rows().get(i).getString().equalsIgnoreCase(call.string("row", "").strip())) row = i;
            if (row < 0) throw new AdapterException("There is no such row. The rows are: " + String.join(", ", board.rows().stream().map(Component::getString).toList()));
        }
        String wanted = call.string("value", "").strip();
        List<String> options = options(box, board, row);
        int value = -1;
        if (options != null) for (int i = 0; i < options.size(); i++) if (options.get(i).equalsIgnoreCase(wanted)) value = i;
        if (value < 0 && wanted.matches("\\d{1,6}")) value = Integer.parseInt(wanted);
        if (value < 0 || value > board.maxValue()) throw new AdapterException("'" + wanted + "' doesn't fit. Give " + (options != null ? "one of: " + String.join(", ", options) : "a number from 0 to " + board.maxValue()) + ".");
        return new BuiltInTask(new BoxTask(EnderMcp.get(), mc, pos, index, null, new ValueSettings(row, value)));
    }

    private static BuiltInTask setFilter(ToolCall call) throws Exception {
        Minecraft mc = call.minecraft();
        BlockPos pos = pos(call);
        List<Boxes.Box> all = boxes(mc, pos);
        Direction side = call.has("side") ? Direction.byName(call.string("side", "")) : null;
        int index = call.integer("box", -1);
        for (int i = 0; index < 0 && i < all.size(); i++) if (all.get(i).isFilter() && (side == null || all.get(i).side() == null || all.get(i).side() == side)) index = i;
        if (index < 0 || index >= all.size() || !all.get(index).isFilter()) throw new AdapterException(all.stream().anyMatch(Boxes.Box::isFilter) ? "There is no such filter. create_inspect lists the boxes." : "This block has no filter.");
        return new BuiltInTask(new BoxTask(EnderMcp.get(), mc, pos, index, call.has("item") ? Ids.item(call.string("item", "")) : null, null));
    }
}
