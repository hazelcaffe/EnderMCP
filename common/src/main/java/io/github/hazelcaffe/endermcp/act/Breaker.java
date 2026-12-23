package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Breaks one block in reach: takes the best tool, aims, and holds the attack button until the block is gone. */
public final class Breaker {
    private final EnderMcp mod;
    private final BlockPos pos;
    private final Block block;
    private Vec3 point;
    private boolean equipped;
    private int ticks;
    private int off;
    private int limit;

    public Breaker(EnderMcp mod, Minecraft mc, BlockPos pos) {
        this.mod = mod;
        this.pos = pos;
        this.block = mc.level.getBlockState(pos).getBlock();
    }

    public BlockPos pos() { return pos; }

    /** What the block was. */
    public Block block() { return block; }

    /** Returns true once the block is gone. */
    public boolean tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        BlockState state = mc.level.getBlockState(pos);
        if (state.getBlock() != block) return true;
        mod.controls().take();
        if (!equipped) {
            equipped = true;
            int tool = Items.bestTool(p, state);
            if (tool >= 0) Items.hold(mc, tool);
            limit = 100 + (int) Math.min(12_000, Items.digTicks(p, state) * 8);
        }
        if (++ticks > limit)
            throw new ToolException("breaking " + Describe.id(block) + " at " + pos.toShortString() + " takes too long. The server may protect this area, or a better tool is needed");
        if (point == null || off > 5) {
            point = Aim.visiblePoint(p, pos, null);
            off = 0;
            if (point == null) throw new ToolException("can't reach " + Describe.id(block) + " at " + pos.toShortString() + " from here");
        }
        boolean aimed = Aim.at(p, point);
        if (Aim.isOn(mc, pos, null)) {
            off = 0;
            mod.controls().attack();
        } else if (aimed) off++;
        return false;
    }
}
