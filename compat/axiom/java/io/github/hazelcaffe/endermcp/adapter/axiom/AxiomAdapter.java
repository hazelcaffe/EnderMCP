package io.github.hazelcaffe.endermcp.adapter.axiom;

import com.moulberry.axiomclientapi.service.RegionProvider;
import com.moulberry.axiomclientapi.service.ToolService;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters.BuiltInTask;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.game.Wanted;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lets the AI change many blocks at once in creative mode, through the interface that Axiom offers to other mods. */
public final class AxiomAdapter implements EnderMcpAdapter {
    static final int MAX_BLOCKS = 50_000;
    private static final int MAX_EDITS = 20;
    private static final Pattern BOX = Pattern.compile("\\s*(\\S+?(?:\\[[^\\]]*])?)\\s+(-?\\d{1,8})[ ,]+(-?\\d{1,5})[ ,]+(-?\\d{1,8})(?:\\s+(-?\\d{1,8})[ ,]+(-?\\d{1,5})[ ,]+(-?\\d{1,8}))?(?:\\s+(full|walls|shell))?\\s*");

    /** What one edit has changed: the block that was there before, and the one there is now. */
    record Change(BlockState before, BlockState after) {}

    record Edit(Level level, String label, Map<BlockPos, Change> changes) {}

    /** The newest one is first. */
    final Deque<Edit> done = new ArrayDeque<>();

    @Override public String modId() { return "axiom"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("In creative mode, axiom_edit fills or replaces up to 50000 blocks at once, and axiom_undo takes it back. Only the player can open and close Axiom's editor (right shift).");
        // Also if the player has given it another key.
        for (String key : new String[]{"right.shift", "axiom.keybind.toggle_editor_ui"}) registrar.reserveKey(key, "This key opens and closes Axiom's editor, which changes the game mode.");

        registrar.tool("edit")
                .description("Change many blocks at once with the world editor Axiom: fill, clear, replace, or place a whole plan. Needs creative mode, but no items, and works from a distance in loaded chunks. "
                        + "Use it for big jobs when the player is in creative mode; build is for survival. Later boxes replace earlier ones where they overlap. Blocks with contents, such as chests, are never replaced. axiom_undo takes it back.")
                .param(Param.strings("boxes", "Each one: block x y z, or block x1 y1 z1 x2 y2 z2 with both corners included, and walls or shell at the end for a hollow box. Such as \"oak_planks 10 64 10 20 68 20 walls\", \"air 15 64 10\" or \"oak_stairs[facing=north] 5 70 5\".", 500).required())
                .param(Param.strings("replace", "Only change blocks of these kinds: IDs or #tags. Use air to keep everything that is there.", 20))
                .task(call -> {
                    requireCreative(call);
                    Map<BlockPos, BlockState> plan = plan(call.strings("boxes"));
                    Predicate<BlockState> match = call.has("replace") && !call.strings("replace").isEmpty() ? Ids.blocks(call.strings("replace")) : s -> true;
                    return new BuiltInTask(new EditTask(EnderMcp.get(), call.minecraft(), this, plan, match));
                });

        registrar.tool("undo")
                .description("Take back the last axiom_edit of this session that is not undone yet. Blocks that somebody has changed since then stay as they are.")
                .task(call -> {
                    requireCreative(call);
                    done.removeIf(e -> e.level != call.minecraft().level);
                    if (done.isEmpty()) throw new AdapterException("There is no axiom_edit in this world to undo. The player can undo their own edits in Axiom.");
                    return new BuiltInTask(new EditTask(EnderMcp.get(), call.minecraft(), this, done.peek()));
                });
    }

    void remember(Edit edit) {
        done.push(edit);
        while (done.size() > MAX_EDITS) done.removeLast();
    }

    private static void requireCreative(ToolCall call) throws AdapterException {
        if (!call.minecraft().player.isCreative())
            throw new AdapterException("This only works in creative mode. In survival, use build. If the player is in Axiom's editor, ask them to close it first (right shift).");
    }

    // ---- Axiom ----

    static <T> T service(Class<T> type) throws ToolException {
        return ServiceLoader.load(type, type.getClassLoader()).findFirst().orElseThrow(() -> new ToolException("this version of Axiom doesn't offer its tools to other mods"));
    }

    static void push(Map<BlockPos, BlockState> blocks) throws ToolException {
        var region = service(RegionProvider.class).createBlock();
        blocks.forEach((p, s) -> region.addBlock(p.getX(), p.getY(), p.getZ(), s));
        service(ToolService.class).pushBlockRegionChange(region);
    }

    // ---- plan ----

    private static Map<BlockPos, BlockState> plan(List<String> boxes) throws Exception {
        if (boxes.isEmpty()) throw new AdapterException("Give at least one box, such as \"stone 0 64 0 5 64 5\".");
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        for (String text : boxes) {
            Matcher m = BOX.matcher(text);
            if (!m.matches()) throw new AdapterException("Can't read the box '" + text + "'. Write block x y z, or block x1 y1 z1 x2 y2 z2, and walls or shell at the end if it is hollow.");
            BlockState state = Wanted.parse(m.group(1)).state();
            BlockPos a = corner(m, 2), b = m.group(5) == null ? a : corner(m, 5);
            BoundingBox box = BoundingBox.fromCorners(a, b);
            if ((long) box.getXSpan() * box.getYSpan() * box.getZSpan() > 4L * MAX_BLOCKS) throw tooBig();
            String shape = m.group(8) == null ? "full" : m.group(8);
            for (BlockPos p : BlockPos.betweenClosed(a, b)) {
                boolean wall = p.getX() == box.minX() || p.getX() == box.maxX() || p.getZ() == box.minZ() || p.getZ() == box.maxZ();
                if (shape.equals("full") || wall || shape.equals("shell") && (p.getY() == box.minY() || p.getY() == box.maxY())) plan.put(p.immutable(), state);
            }
            if (plan.size() > MAX_BLOCKS) throw tooBig();
        }
        return plan;
    }

    private static BlockPos corner(Matcher m, int group) { return new BlockPos(Integer.parseInt(m.group(group)), Integer.parseInt(m.group(group + 1)), Integer.parseInt(m.group(group + 2))); }

    private static AdapterException tooBig() { return new AdapterException("This is too big. Change at most " + MAX_BLOCKS + " blocks at a time, in several edits."); }
}
