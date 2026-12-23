package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;

/** Takes the player up for air in time, and stays there until the lungs are full. */
public final class Breath {
    private static final int RESERVE = 40;
    private static final int TICKS_PER_BLOCK = 8;
    private static final int MAX_DEPTH = 24;
    private static final int MAX_TICKS = 400;

    private boolean surfacing;
    private int ticks;

    /** Returns true while busy with it. Whatever the player was doing has to start over then. */
    public boolean tick(EnderMcp mod, LocalPlayer p) throws ToolException {
        if (!surfacing) {
            if (!p.isUnderWater() || p.getAirSupply() >= RESERVE + TICKS_PER_BLOCK * depth(p)) return false;
            surfacing = true;
            ticks = 0;
        }
        if (p.getAirSupply() >= p.getMaxAirSupply() - 10 || p.onGround() && !p.isInWater()) {
            surfacing = false;
            return false;
        }
        if (++ticks > MAX_TICKS || p.getAirSupply() <= 0 && ticks > 100) throw new ToolException("the player is running out of air");
        mod.controls().take();
        if (p.isInWater()) mod.controls().jump();
        return true;
    }

    private static int depth(LocalPlayer p) {
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        int depth = 1;
        while (depth < MAX_DEPTH && p.level().getFluidState(eye.above(depth)).is(FluidTags.WATER)) depth++;
        return depth;
    }
}
