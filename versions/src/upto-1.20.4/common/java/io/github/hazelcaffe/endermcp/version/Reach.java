package io.github.hazelcaffe.endermcp.version;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/** How far the player reaches. An attribute since 1.20.5, before that fixed in the same places as Minecraft's own crosshair test. */
public final class Reach {
    private Reach() {}

    public static double blocks(Player p) { return Minecraft.getInstance().gameMode.getPickRange(); }
    public static double entities(Player p) { return Minecraft.getInstance().gameMode.hasFarPickRange() ? 6 : 3; }
    public static boolean canInteract(Player p, BlockPos pos, double extra) {
        double reach = blocks(p) + extra;
        return new AABB(pos).distanceToSqr(p.getEyePosition()) < reach * reach;
    }
}
