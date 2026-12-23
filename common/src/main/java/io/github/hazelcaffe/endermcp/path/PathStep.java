package io.github.hazelcaffe.endermcp.path;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * One move of a path: get to this position.
 *
 * @param height feet height above y once there, between 0 and 1. Slabs, carpets and farmland aren't full blocks
 * @param breaks blocks to break before moving, in this order
 */
public record PathStep(BlockPos pos, float height, Kind kind, List<BlockPos> breaks) {
    public enum Kind {
        WALK, JUMP, FALL, SWIM,
        /** Up or down a ladder, in place. */
        CLIMB,
        /** Jump and place a block below. */
        PILLAR
    }

    public double feetY() { return pos.getY() + height; }
}
