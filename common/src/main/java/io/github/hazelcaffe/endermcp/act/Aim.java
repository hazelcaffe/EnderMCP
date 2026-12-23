package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.mixin.MinecraftAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Turns the player's head and clicks. A click always goes through Minecraft's own crosshair, so nothing can be used or
 * hit that the player couldn't reach and see.
 */
public final class Aim {
    /** Fast, but not instant. */
    public static final float TURN_SPEED = 40;

    private Aim() {}

    /**
     * How high the eyes will be for a click. Sneaking lowers them, so what is in sight while standing may not be while sneaking.
     */
    public static double eyeHeight(LocalPlayer p, boolean sneak) {
        Pose now = p.getPose();
        return now == Pose.STANDING || now == Pose.CROUCHING ? p.getEyeHeight(sneak ? Pose.CROUCHING : Pose.STANDING) : p.getEyeHeight();
    }

    public static Vec3 eye(LocalPlayer p, boolean sneak) { return p.position().add(0, eyeHeight(p, sneak), 0); }

    public static float yaw(Vec3 from, Vec3 to) { return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90; }

    public static float pitch(Vec3 from, Vec3 to) {
        return (float) -(Mth.atan2(to.y - from.y, Math.hypot(to.x - from.x, to.z - from.z)) * Mth.RAD_TO_DEG);
    }

    /** Turns towards a point. Returns true once the player looks at it. */
    public static boolean at(LocalPlayer p, Vec3 target) {
        return to(p, yaw(p.getEyePosition(), target), pitch(p.getEyePosition(), target), TURN_SPEED);
    }

    /**
     * Like {@link #at}, but true only once the server knows it too. It hears of a turn at the end of a tick, which matters
     * where it decides by the direction, such as which way a block faces.
     *
     * @param tolerance how far the last turn may have been, in degrees
     */
    public static boolean steadyAt(LocalPlayer p, Vec3 target, float tolerance) {
        float yaw = p.getYRot(), pitch = p.getXRot();
        return at(p, target) && Math.abs(Mth.wrapDegrees(p.getYRot() - yaw)) <= tolerance && Math.abs(p.getXRot() - pitch) <= tolerance;
    }

    public static boolean to(LocalPlayer p, float yaw, float pitch, float speed) {
        float dy = Mth.wrapDegrees(yaw - p.getYRot()), dp = Mth.clamp(pitch, -90, 90) - p.getXRot();
        p.setYRot(p.getYRot() + Mth.clamp(dy, -speed, speed));
        p.setXRot(p.getXRot() + Mth.clamp(dp, -speed, speed));
        return Math.abs(dy) <= speed && Math.abs(dp) <= speed;
    }

    /**
     * A point on a block that can be seen from the eye position, or null.
     *
     * @param face only this side of the block, or null for any
     */
    public static Vec3 visiblePoint(LocalPlayer p, Vec3 eye, BlockPos pos, Direction face, double reach) { return visiblePoint(p, eye, pos, face, reach, null); }

    /** @param wanted which points will do, or null for all */
    public static Vec3 visiblePoint(LocalPlayer p, Vec3 eye, BlockPos pos, Direction face, double reach, Predicate<Vec3> wanted) {
        Level level = p.level();
        if (new AABB(pos).distanceToSqr(eye) > reach * reach) return null;
        var shape = level.getBlockState(pos).getShape(level, pos);
        if (shape.isEmpty()) return null;
        List<Vec3> points = new ArrayList<>();
        for (AABB box : shape.toAabbs()) {
            for (Direction d : Direction.values()) {
                if (face != null && d != face) continue;
                // Sides that point away from the eye can't be seen.
                double plane = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(d.getAxis()) : box.min(d.getAxis());
                double beyond = eye.get(d.getAxis()) - (pos.get(d.getAxis()) + plane);
                if (beyond * d.getAxisDirection().getStep() <= 0) continue;
                for (double[] uv : SPOTS) points.add(onFace(box, d, uv[0], uv[1]).add(pos.getX(), pos.getY(), pos.getZ()));
            }
            if (points.size() > 120) break;
        }
        points.sort(Comparator.comparingDouble(eye::distanceToSqr));
        for (Vec3 point : points) {
            if (point.distanceToSqr(eye) > reach * reach) break;
            if (wanted != null && !wanted.test(point)) continue;
            Vec3 through = point.add(point.subtract(eye).normalize().scale(0.05));
            BlockHitResult hit = level.clip(new ClipContext(eye, through, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) && (face == null || hit.getDirection() == face)) return point;
        }
        return null;
    }

    private static final double[][] SPOTS = {{0.5, 0.5}, {0.2, 0.5}, {0.8, 0.5}, {0.5, 0.2}, {0.5, 0.8}, {0.1, 0.1}, {0.9, 0.1}, {0.1, 0.9}, {0.9, 0.9}};

    private static Vec3 onFace(AABB b, Direction d, double u, double v) {
        double x = b.minX + (b.maxX - b.minX) * u, y = b.minY + (b.maxY - b.minY) * v, z = b.minZ + (b.maxZ - b.minZ) * (d.getAxis() == Direction.Axis.X ? u : v);
        return switch (d) {
            case DOWN -> new Vec3(x, b.minY, z);
            case UP -> new Vec3(x, b.maxY, z);
            case NORTH -> new Vec3(x, y, b.minZ);
            case SOUTH -> new Vec3(x, y, b.maxZ);
            case WEST -> new Vec3(b.minX, y, z);
            case EAST -> new Vec3(b.maxX, y, z);
        };
    }

    public static Vec3 visiblePoint(LocalPlayer p, BlockPos pos, Direction face) {
        return visiblePoint(p, p.getEyePosition(), pos, face, p.blockInteractionRange() - 0.05);
    }

    /** A point on an entity that is in reach and not behind a block, or null. */
    public static Vec3 visiblePoint(LocalPlayer p, Entity e) {
        AABB box = e.getBoundingBox();
        Vec3 eye = p.getEyePosition(), c = box.getCenter();
        double reach = p.entityInteractionRange();
        for (Vec3 point : new Vec3[]{new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ)).lerp(c, 0.3),
                c, new Vec3(c.x, box.maxY - 0.1, c.z), new Vec3(c.x, box.minY + 0.1, c.z)}) {
            Vec3 surface = box.clip(eye, point.add(point.subtract(eye).normalize())).orElse(point);
            if (surface.distanceToSqr(eye) > reach * reach) continue;
            if (p.level().clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return point;
        }
        return null;
    }

    /** Whether the crosshair is on this block now, by Minecraft's own rules. */
    public static boolean isOn(Minecraft mc, BlockPos pos, Direction face) {
        mc.gameRenderer.pick(1);
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)
                && (face == null || hit.getDirection() == face);
    }

    public static boolean isOn(Minecraft mc, Entity entity) {
        mc.gameRenderer.pick(1);
        return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == entity;
    }

    /** One right click at whatever the crosshair is on. */
    public static void use(Minecraft mc) { ((MinecraftAccessor) mc).endermcp$startUseItem(); }

    /** One left click at whatever the crosshair is on. */
    public static void attack(Minecraft mc) { ((MinecraftAccessor) mc).endermcp$startAttack(); }
}
