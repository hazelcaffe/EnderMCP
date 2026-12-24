package io.github.hazelcaffe.endermcp.adapter.litematica;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement.RequiredEnabled;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.interfaces.IMessageConsumer;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters.BuiltInTask;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Wanted;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.task.BuildTask;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Lets the AI load, place, check and build Litematica schematics, and save new ones. */
public final class LitematicaAdapter implements EnderMcpAdapter {
    private static final int MAX_LISTED = 200;

    @Override public String modId() { return "litematica"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("Schematics: litematica_place loads one into the world as a hologram, litematica_check compares, litematica_build builds it, litematica_save makes one from blocks in the world.");

        registrar.tool("list")
                .description("List the schematic files in the schematics folder, and the schematics that are placed in the world, with position, size and state.")
                .readOnly()
                .handler(LitematicaAdapter::list);

        registrar.tool("place")
                .description("Place a schematic file in the world as a hologram, or move and turn one that is placed already. Changes no blocks.")
                .param(Param.string("file", "File from litematica_list, to place a new one."))
                .param(Param.string("placement", "Name of a placement, to change that one."))
                .param(Param.integer("x", "Block X of the origin. Default: where the player stands.", -30_000_000, 30_000_000))
                .param(Param.integer("y", "Block Y.", -2048, 2048))
                .param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000))
                .param(Param.choice("rotation", "Clockwise.", "0", "90", "180", "270"))
                .param(Param.choice("mirror", "How to mirror it.", "none", "left_right", "front_back"))
                .handler(LitematicaAdapter::place);

        registrar.tool("remove")
                .description("Take a placed schematic out of the world. The file and all real blocks stay.")
                .param(Param.string("placement", "Name of the placement.").required())
                .handler(call -> {
                    SchematicPlacement p = placement(call);
                    manager().removeSchematicPlacement(p);
                    return Json.obj("removed", p.getName());
                });

        registrar.tool("check")
                .description("Compare a placed schematic with the world: which blocks are missing or wrong, and which materials are needed beyond what the player carries. The player must be near it.")
                .param(Param.string("placement", "Name of the placement. Default: the selected or only one."))
                .readOnly()
                .handler(LitematicaAdapter::check);

        registrar.tool("build")
                .description("Build a placed schematic by hand, block by block, with the items in the inventory. Places every block the right way round. Can go on later where it stopped.")
                .param(Param.string("placement", "Name of the placement. Default: the selected or only one."))
                .param(Param.bool("replace", "Also break wrong blocks that are in the way. Default false."))
                .param(Param.bool("clear", "Also break blocks where the schematic has air. Default false."))
                .param(Param.bool("partial", "Start even if material is missing. Default false."))
                .param(Param.bool("allow_pillar", "May climb by placing dirt or cobblestone below the feet, and take it away again at the end. Needed for anything high. Default false."))
                .param(Param.integer("up_to_y", "Only build up to this height.", -2048, 2048))
                .task(call -> {
                    SchematicPlacement p = placement(call);
                    boolean clear = call.bool("clear", false);
                    Map<BlockPos, Wanted> plan = plan(call.minecraft(), p, clear, call.integer("up_to_y", Integer.MAX_VALUE));
                    return new BuiltInTask(new BuildTask(EnderMcp.get(), call.minecraft(), "the schematic " + p.getName(), plan, clear || call.bool("replace", false), call.bool("partial", false),
                            new PathOptions(false, call.bool("allow_pillar", false) ? Integer.MAX_VALUE : 0, 3)));
                });

        registrar.tool("save")
                .description("Save the blocks between two corners as a new schematic file. Never overwrites one.")
                .param(Param.string("name", "Name of the file, without folder.").required())
                .param(Param.integer("x1", "First corner.", -30_000_000, 30_000_000).required()).param(Param.integer("y1", "", -2048, 2048).required()).param(Param.integer("z1", "", -30_000_000, 30_000_000).required())
                .param(Param.integer("x2", "Opposite corner, included.", -30_000_000, 30_000_000).required()).param(Param.integer("y2", "", -2048, 2048).required()).param(Param.integer("z2", "", -30_000_000, 30_000_000).required())
                .handler(LitematicaAdapter::save);
    }

    private static SchematicPlacementManager manager() { return DataManager.getSchematicPlacementManager(); }

    //#if MC >= 1.21.5
    //$$ private static Path folder() { return DataManager.getSchematicsBaseDirectory(); }
    //$$ private static Path file(Path path) { return path; }
    //#else
    private static Path folder() { return DataManager.getSchematicsBaseDirectory().toPath(); }
    /** What Litematica wants a file as: its older versions take a File, newer ones a Path. */
    private static java.io.File file(Path path) { return path.toFile(); }
    //#endif

    private static List<String> files() throws IOException {
        Path folder = folder();
        try (Stream<Path> all = Files.walk(folder, 6)) {
            return all.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(litematic|schem|schematic|nbt)") && Files.isRegularFile(p))
                    .map(p -> folder.relativize(p).toString().replace('\\', '/')).sorted().limit(MAX_LISTED).toList();
        }
    }

    private static JsonElement list(ToolCall call) throws Exception {
        JsonArray placed = new JsonArray();
        for (SchematicPlacement p : manager().getAllSchematicsPlacements()) placed.add(describe(p));
        return Json.obj("files", files(), "placements", placed);
    }

    private static JsonObject describe(SchematicPlacement p) {
        Box box = p.getEclosingBox();
        return Json.obj("placement", p.getName(), "origin", p.getOrigin(), "rotation", degrees(p.getRotation()), "mirror", p.getMirror().name().toLowerCase(Locale.ROOT),
                "from", box == null ? null : box.getPos1(), "to", box == null ? null : box.getPos2(), "blocks", p.getSchematic().getMetadata().getTotalBlocks(),
                "enabled", p.isEnabled() ? null : false, "locked", p.isLocked() ? true : null, "selected", manager().getSelectedSchematicPlacement() == p ? true : null);
    }

    private static int degrees(Rotation r) { return r.ordinal() * 90; }

    private static SchematicPlacement placement(ToolCall call) throws AdapterException {
        List<SchematicPlacement> all = manager().getAllSchematicsPlacements();
        if (all.isEmpty()) throw new AdapterException("No schematic is placed. Use litematica_place with a file first.");
        if (call.has("placement")) {
            for (SchematicPlacement p : all) if (p.getName().equalsIgnoreCase(call.string("placement", ""))) return p;
            throw new AdapterException("There is no such placement. There are: " + String.join(", ", all.stream().map(SchematicPlacement::getName).toList()));
        }
        SchematicPlacement selected = manager().getSelectedSchematicPlacement();
        if (selected != null) return selected;
        if (all.size() == 1) return all.getFirst();
        throw new AdapterException("Say which placement: " + String.join(", ", all.stream().map(SchematicPlacement::getName).toList()));
    }

    private static JsonElement place(ToolCall call) throws Exception {
        SchematicPlacement p;
        BlockPos stand = call.minecraft().player.blockPosition();
        if (call.has("file")) {
            // Only names from the list, so nothing outside the folder can be read.
            String file = call.string("file", "").replace('\\', '/');
            List<String> files = files();
            String found = files.stream().filter(f -> f.equalsIgnoreCase(file) || f.replaceAll("\\.[a-z]+$", "").equalsIgnoreCase(file)).findFirst().orElse(null);
            if (found == null) throw new AdapterException("There is no such schematic. " + (files.isEmpty() ? "The schematics folder is empty." : "There are: " + String.join(", ", files)));
            Path path = folder().resolve(found);
            LitematicaSchematic schematic = SchematicHolder.getInstance().getOrLoad(file(path));
            if (schematic == null) throw new AdapterException("Litematica can't read " + found + ".");
            String base = path.getFileName().toString().replaceAll("\\.[a-zA-Z]+$", ""), name = base;
            for (int i = 2; exists(name); i++) name = base + " " + i;
            p = SchematicPlacement.createFor(schematic, new BlockPos(call.integer("x", stand.getX()), call.integer("y", stand.getY()), call.integer("z", stand.getZ())), name, true, true);
            turn(p, call);
            manager().addSchematicPlacement(p, false);
        } else {
            if (!call.has("placement")) throw new AdapterException("Give a file to place, or a placement to change.");
            p = placement(call);
            if (p.isLocked()) throw new AdapterException("The player has locked this placement.");
            BlockPos o = p.getOrigin();
            turn(p, call);
            p.setOrigin(new BlockPos(call.integer("x", o.getX()), call.integer("y", o.getY()), call.integer("z", o.getZ())), s -> {});
        }
        manager().setSelectedSchematicPlacement(p);
        return describe(p);
    }

    private static boolean exists(String name) { return manager().getAllSchematicsPlacements().stream().anyMatch(p -> p.getName().equalsIgnoreCase(name)); }

    /** Problems are checked before, and the result is reported. */
    private static final IMessageConsumer QUIET = new IMessageConsumer() {
        @Override public void addMessage(MessageType type, String key, Object... args) {}

        @Override public void addMessage(MessageType type, int millis, String key, Object... args) {}
    };

    private static void turn(SchematicPlacement p, ToolCall call) {
        if (call.has("rotation")) p.setRotation(Rotation.values()[Integer.parseInt(call.string("rotation", "0")) / 90], QUIET);
        if (call.has("mirror")) p.setMirror(Mirror.valueOf(call.string("mirror", "none").toUpperCase(Locale.ROOT)), QUIET);
    }

    /** What the hologram shows. It exists only where chunks are loaded, so the player must be near. */
    private static Map<BlockPos, Wanted> plan(Minecraft mc, SchematicPlacement p, boolean air, int maxY) throws AdapterException {
        if (!p.isEnabled()) throw new AdapterException("This placement is switched off in Litematica.");
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();
        if (world == null) throw new AdapterException("Litematica has no schematic world yet. Try again in a moment.");
        Map<BlockPos, Wanted> plan = new LinkedHashMap<>();
        for (Box box : p.getSubRegionBoxes(RequiredEnabled.PLACEMENT_ENABLED).values()) {
            for (BlockPos pos : BlockPos.betweenClosed(box.getPos1(), box.getPos2())) {
                if (pos.getY() > maxY) continue;
                if (!mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4) || !world.getChunkProvider().hasChunk(pos.getX() >> 4, pos.getZ() >> 4))
                    throw new AdapterException("Part of the schematic is not loaded. Go closer to " + p.getOrigin().toShortString() + ", wait a moment and try again.");
                BlockState state = world.getBlockState(pos);
                if (air || !state.isAir()) plan.put(pos.immutable(), Wanted.of(state));
            }
        }
        if (plan.isEmpty()) throw new AdapterException("The schematic has no blocks here. If it was just placed, wait a moment and try again.");
        return plan;
    }

    private static JsonElement check(ToolCall call) throws AdapterException {
        Minecraft mc = call.minecraft();
        SchematicPlacement p = placement(call);
        Map<BlockPos, Wanted> plan = plan(mc, p, false, Integer.MAX_VALUE);
        int right = 0, missing = 0, wrong = 0;
        JsonArray examples = new JsonArray();
        Map<String, Integer> total = new TreeMap<>();
        for (Map.Entry<BlockPos, Wanted> e : plan.entrySet()) {
            Wanted w = e.getValue();
            BlockState now = mc.level.getBlockState(e.getKey());
            total.merge(Describe.id(w.state().getBlock()), 1, Integer::sum);
            if (w.test(now) && !w.needsMore(now)) right++;
            else if (now.canBeReplaced()) missing++;
            else {
                wrong++;
                if (examples.size() < 10) examples.add(Json.obj("position", e.getKey(), "now", Describe.id(now.getBlock()), "wanted", Describe.id(w.state().getBlock()), "properties", w.properties().isEmpty() ? null : w.properties()));
            }
        }
        JsonObject need = new JsonObject(), blocks = new JsonObject();
        BuildTask.missing(mc, plan, true).forEach(need::addProperty);
        total.forEach(blocks::addProperty);
        JsonObject o = describe(p);
        Json.put(o, "right", right);
        Json.put(o, "missing", missing);
        Json.put(o, "wrong", wrong);
        if (!examples.isEmpty()) o.add("wrong_blocks", examples);
        o.add("all_blocks", blocks);
        o.add("materials_to_get", need);
        return o;
    }

    private static JsonElement save(ToolCall call) throws Exception {
        Minecraft mc = call.minecraft();
        String name = call.string("name", "").strip();
        if (!name.matches("[\\p{L}\\p{N}_ .-]{1,60}") || name.startsWith(".")) throw new AdapterException("The name may only have letters, digits, spaces, dots, - and _.");
        String file = name.replaceAll("\\.litematic$", "") + ".litematic";
        Path folder = folder();
        if (Files.exists(folder.resolve(file))) throw new AdapterException(file + " exists already. Choose another name.");
        BlockPos a = new BlockPos(call.integer("x1", 0), call.integer("y1", 0), call.integer("z1", 0)), b = new BlockPos(call.integer("x2", 0), call.integer("y2", 0), call.integer("z2", 0));
        long volume = (long) (Math.abs(a.getX() - b.getX()) + 1) * (Math.abs(a.getY() - b.getY()) + 1) * (Math.abs(a.getZ() - b.getZ()) + 1);
        if (volume > 2_000_000) throw new AdapterException("That is " + volume + " blocks. Save at most 2000000.");
        for (int x = Math.min(a.getX(), b.getX()) >> 4; x <= Math.max(a.getX(), b.getX()) >> 4; x++)
            for (int z = Math.min(a.getZ(), b.getZ()) >> 4; z <= Math.max(a.getZ(), b.getZ()) >> 4; z++)
                if (!mc.level.hasChunk(x, z)) throw new AdapterException("Part of this area is not loaded. Go closer.");
        AreaSelection area = new AreaSelection();
        area.setName(name);
        area.addSubRegionBox(new Box(a, b, name), true);
        LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area, new LitematicaSchematic.SchematicSaveInfo(false, true), mc.player.getGameProfile().getName(), s -> {});
        if (schematic == null || !schematic.writeToFile(file(folder), file, false)) throw new AdapterException("Litematica could not save the schematic.");
        return Json.obj("file", file, "blocks", schematic.getMetadata().getTotalBlocks());
    }
}
