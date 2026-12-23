package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Breaker;
import io.github.hazelcaffe.endermcp.act.Collector;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.act.Vein;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Breaks the block at one position and picks up what it drops. */
public final class BreakTask extends Task {
    private static final int DROP_TICKS = 8;

    private final BlockPos pos;
    private final BlockState before;
    private final PathOptions options;
    private final boolean collect;
    private final Map<Item, Integer> carried;
    private Approach approach;
    private Breaker breaker;
    private Collector collector;
    private int gone;
    private Vein vein;
    private final Set<BlockPos> spots = new HashSet<>();

    public BreakTask(EnderMcp mod, Minecraft mc, BlockPos pos, PathOptions options) throws ToolException { this(mod, mc, pos, options, true); }

    /** @param collect whether to wait for the drops and pick them up */
    BreakTask(EnderMcp mod, Minecraft mc, BlockPos pos, PathOptions options, boolean collect) throws ToolException {
        super(mod);
        this.collect = collect;
        this.pos = pos;
        this.options = options;
        this.carried = Items.totals(mc.player.getInventory());
        this.before = mc.level.getBlockState(pos);
        if (before.isAir() || before.getShape(mc.level, pos).isEmpty()) throw new ToolException("There is nothing to break at " + pos.toShortString() + ", only " + Describe.id(before.getBlock()) + ".");
        if (!mc.player.isCreative() && before.getDestroySpeed(mc.level, pos) < 0) throw new ToolException(Describe.id(before.getBlock()) + " can't be broken.");
    }

    @Override public String label() { return "breaking " + Describe.id(before.getBlock()) + " at " + pos.toShortString(); }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (collector != null) {
            spots.addAll(vein.tick(mc.level, DROP_TICKS));
            // The drops appear a moment after the block is gone. Those out of reach stay: breaking was what mattered.
            return ++gone < DROP_TICKS || vein.isGoing(DROP_TICKS) || !collector.tick(mc) ? null : "broke " + Describe.id(before.getBlock()) + (spots.size() > 1 ? " and " + (spots.size() - 1) + " more that went with it" : "");
        }
        if (breaker == null) {
            if (approach == null) approach = Approach.block(mod, p, pos, null, Describe.id(before.getBlock()) + " at " + pos.toShortString(), options);
            if (approach.tick(mc) == null) return null;
            breaker = new Breaker(mod, mc, pos);
            vein = new Vein(s -> s.is(before.getBlock()));
            vein.before(mc.level, pos);
        }
        if (Aim.visiblePoint(p, pos, null) == null && mc.level.getBlockState(pos).is(breaker.block())) {
            breaker = null;
            return null;
        }
        if (!breaker.tick(mc)) return null;
        if (!collect) return "broke " + Describe.id(before.getBlock());
        vein.broken(mc.level, pos);
        spots.add(pos);
        collector = new Collector(mod, e -> spots.stream().anyMatch(s -> e.blockPosition().closerThan(s, 5)), options);
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("position", pos, "now", Describe.id(mc.level.getBlockState(pos).getBlock()));
        JsonObject gained = CollectTask.gained(carried, mc);
        if (gained.size() > 0) o.add("gained", gained);
        return o;
    }
}
