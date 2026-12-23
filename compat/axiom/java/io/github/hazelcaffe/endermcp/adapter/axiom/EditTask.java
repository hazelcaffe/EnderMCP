package io.github.hazelcaffe.endermcp.adapter.axiom;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.axiom.AxiomAdapter.Change;
import io.github.hazelcaffe.endermcp.adapter.axiom.AxiomAdapter.Edit;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Hands an edit to Axiom, and then looks whether the world has really changed. */
final class EditTask extends Task {
    private static final int PER_TICK = 5000;
    /** Axiom shows an edit at once, and a server that refuses it takes it back a moment later. */
    private static final int SETTLE_TICKS = 15;
    private static final int WAIT_TICKS = 100;

    private final AxiomAdapter adapter;
    private final Level level;
    private final String label;
    private final Predicate<BlockState> match;
    /** The edit that is taken back, or null. */
    private final Edit undone;
    private final Iterator<Map.Entry<BlockPos, BlockState>> todo;
    private final Map<BlockPos, Change> changes = new LinkedHashMap<>();
    private Iterator<Map.Entry<BlockPos, Change>> check;
    private int right;
    private int waited;
    private int same;
    private int other;
    private int contents;
    private int changedSince;
    private boolean pushed;

    EditTask(EnderMcp mod, Minecraft mc, AxiomAdapter adapter, Map<BlockPos, BlockState> plan, Predicate<BlockState> match) {
        super(mod);
        this.adapter = adapter;
        this.level = mc.level;
        this.label = "changing " + plan.size() + " blocks with Axiom";
        this.match = match;
        this.undone = null;
        this.todo = plan.entrySet().iterator();
    }

    EditTask(EnderMcp mod, Minecraft mc, AxiomAdapter adapter, Edit undone) {
        super(mod);
        this.adapter = adapter;
        this.level = mc.level;
        this.label = "undoing: " + undone.label();
        this.match = s -> true;
        this.undone = undone;
        Map<BlockPos, BlockState> back = new LinkedHashMap<>();
        undone.changes().forEach((p, c) -> back.put(p, c.before()));
        this.todo = back.entrySet().iterator();
    }

    @Override public String label() { return label; }

    @Override
    public JsonObject progress(Minecraft mc) {
        return Json.obj("changed", pushed ? right : 0, "already_right", same > 0 ? same : null, "left_other_kinds", other > 0 ? other : null, "left_with_contents", contents > 0 ? contents : null,
                "left_changed_since", changedSince > 0 ? changedSince : null);
    }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (mc.level != level) throw new ToolException("the player has left this world");
        if (!pushed) {
            for (int i = 0; todo.hasNext() && i < PER_TICK; i++) collect(todo.next());
            if (todo.hasNext()) return null;
            if (changes.isEmpty()) {
                if (undone != null) adapter.done.remove(undone);
                return "nothing to change";
            }
            if (!mc.player.isCreative()) throw new ToolException("the player is not in creative mode any more");
            Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
            changes.forEach((p, c) -> blocks.put(p, c.after()));
            AxiomAdapter.push(blocks);
            pushed = true;
            // From here on the edit may take effect, whatever happens to this task.
            if (undone == null) adapter.remember(new Edit(level, label, changes));
            else adapter.done.remove(undone);
            return null;
        }
        if (check == null) {
            check = changes.entrySet().iterator();
            right = 0;
        }
        for (int i = 0; check.hasNext() && i < PER_TICK; i++) {
            var e = check.next();
            // Fences and the like connect to their neighbours, so only the kind of block has to fit.
            if (level.getBlockState(e.getKey()).is(e.getValue().after().getBlock())) right++;
        }
        waited++;
        if (check.hasNext() || waited < SETTLE_TICKS) return null;
        check = null;
        if (right == changes.size()) return (undone == null ? "changed " : "undone, changed back ") + right + " blocks";
        if (waited < WAIT_TICKS) return null;
        throw new ToolException(right == 0 ? "Axiom did not change anything. The server may not have Axiom, or may not allow it here" : "only " + right + " of " + changes.size() + " blocks are as they should be. Something else may have changed them, or the server limits edits");
    }

    private void collect(Map.Entry<BlockPos, BlockState> e) throws ToolException {
        BlockPos pos = e.getKey();
        if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) throw new ToolException(pos.toShortString() + " is not loaded or outside of the world. Nothing was changed. Go closer first");
        BlockState now = level.getBlockState(pos);
        Change earlier = undone == null ? null : undone.changes().get(pos);
        if (now == e.getValue()) same++;
        else if (earlier != null && !now.is(earlier.after().getBlock())) changedSince++;
        // Axiom would bring back the block, but nobody could bring back what was in it.
        else if (now.hasBlockEntity() && earlier == null) contents++;
        else if (!match.test(now)) other++;
        else changes.put(pos, new Change(now, e.getValue()));
    }
}
