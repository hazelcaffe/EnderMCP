package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.mixin.BlockItemAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/**
 * Finds where to click so that a block comes out as wanted. Which way a block faces depends on the clicked side, the
 * point on it and where the player looks, so this asks the block itself what each possible click would give.
 */
public record Placement(BlockPos neighbour, Direction face, Vec3 point, boolean sneak) {
    /**
     * @param against only this neighbour, seen from the new block, or null for any
     * @param sneak   whether to sneak, or null to do it where the neighbour could be used instead
     * @param wanted  what the new block must be like, or null for anything
     */
    public record Wish(BlockItem item, BlockPos pos, Direction against, Boolean sneak, Predicate<BlockState> wanted) {}

    public static boolean canClick(Minecraft mc, BlockPos neighbour) {
        BlockState s = mc.level.getBlockState(neighbour);
        return !s.canBeReplaced() && !s.getShape(mc.level, neighbour).isEmpty();
    }

    /** The first good click for someone with their feet here, or null. */
    public static Placement find(LocalPlayer p, Vec3 feet, Wish wish, double reach) {
        Minecraft mc = Minecraft.getInstance();
        // The floor first: that is what a player would do, and it gives the usual orientation.
        for (Direction d : Direction.values()) {
            BlockPos neighbour = wish.pos.relative(d);
            if (wish.against != null && d != wish.against || !canClick(mc, neighbour)) continue;
            Direction face = d.getOpposite();
            boolean usable = hasFunction(mc, neighbour);
            boolean first = wish.sneak != null ? wish.sneak : usable;
            for (boolean sneak : new boolean[]{first, !first}) {
                // Without sneaking, a click on a machine would use it. Without a wish there is no reason to try.
                if (sneak != first && (wish.sneak != null || usable || wish.wanted == null)) break;
                Vec3 eye = feet.add(0, Aim.eyeHeight(p, sneak), 0);
                Vec3 point = Aim.visiblePoint(p, eye, neighbour, face, reach, wish.wanted == null ? null : at -> {
                    BlockState result = predict(p, feet, eye, wish.item, new BlockHitResult(at, face, neighbour, false), sneak);
                    return result != null && wish.wanted.test(result);
                });
                if (point != null) return new Placement(neighbour, face, point, sneak);
            }
        }
        return null;
    }

    /** What this click would place, or null if nothing. */
    private static BlockState predict(LocalPlayer p, Vec3 feet, Vec3 eye, BlockItem item, BlockHitResult hit, boolean sneak) {
        float yaw = p.getYRot(), pitch = p.getXRot();
        boolean sneaking = p.input.shiftKeyDown;
        AABB box = p.getBoundingBox();
        try {
            // Minecraft refuses a block that would be inside a player, wherever that player is going to stand for the click.
            p.setBoundingBox(box.move(feet.subtract(p.position())));
            p.setYRot(Aim.yaw(eye, hit.getLocation()));
            p.setXRot(Aim.pitch(eye, hit.getLocation()));
            p.input.shiftKeyDown = sneak;
            BlockPlaceContext context = item.updatePlacementContext(new BlockPlaceContext(p, InteractionHand.MAIN_HAND, new ItemStack(item), hit));
            return context == null || !context.canPlace() ? null : ((BlockItemAccessor) item).endermcp$getPlacementState(context);
        } finally {
            p.setBoundingBox(box);
            p.setYRot(yaw);
            p.setXRot(pitch);
            p.input.shiftKeyDown = sneaking;
        }
    }

    /** Whether a block on this side of the new one would help: whether a click on it could give what is wanted, for someone in the right spot. */
    public static boolean wouldHelp(LocalPlayer p, Wish wish, Direction side) {
        float yaw = p.getYRot(), pitch = p.getXRot();
        AABB box = p.getBoundingBox();
        boolean sneaking = p.input.shiftKeyDown;
        try {
            p.setBoundingBox(box.move(0, 1000, 0));
            for (int sneak = 0; sneak < 2; sneak++) for (int y = 0; y < 360; y += 30) for (int x = -60; x <= 60; x += 30) for (double up = 0.25; up < 1; up += 0.5) {
                // Nobody can look away from the side they click.
                if (Vec3.directionFromRotation(x, y).dot(Vec3.atLowerCornerOf(side.getNormal())) < 0.05) continue;
                p.input.shiftKeyDown = sneak == 1;
                p.setYRot(y);
                p.setXRot(x);
                Vec3 at = wish.pos.getCenter().add(side.getStepX() * 0.5, side.getAxis() == Direction.Axis.Y ? side.getStepY() * 0.5 : up - 0.5, side.getStepZ() * 0.5);
                BlockState result = ((BlockItemAccessor) wish.item).endermcp$getPlacementState(new Assumed(p, new ItemStack(wish.item), new BlockHitResult(at, side.getOpposite(), wish.pos.relative(side), false)));
                if (result != null && (wish.wanted == null || wish.wanted.test(result))) return true;
            }
            return false;
        } finally {
            p.setBoundingBox(box);
            p.setYRot(yaw);
            p.setXRot(pitch);
            p.input.shiftKeyDown = sneaking;
        }
    }

    /** A click on a block that isn't there yet. */
    private static final class Assumed extends BlockPlaceContext {
        Assumed(LocalPlayer p, ItemStack stack, BlockHitResult hit) {
            super(p, InteractionHand.MAIN_HAND, stack, hit);
            replaceClicked = false;
        }
    }

    /** Whether a click on this block could do something else than place a block. */
    private static boolean hasFunction(Minecraft mc, BlockPos at) {
        BlockState s = mc.level.getBlockState(at);
        return s.hasBlockEntity() || s.getMenuProvider(mc.level, at) != null || !Describe.id(s.getBlock()).startsWith("minecraft:")
                || s.getCollisionShape(mc.level, at).isEmpty() || !s.isCollisionShapeFullBlock(mc.level, at);
    }
}
