package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IPartItem;
import appeng.items.parts.ColoredPartItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Places cables, buses, terminals and other parts. Several can share one block: a cable in the middle and one part on
 * each side.
 */
final class PlacePartTask extends Task {
    private static final int CONFIRM_TICKS = 6;
    private static final int MAX_CLICKS = 3;

    private record Spot(BlockPos block, Direction face, Vec3 point) {}

    private final Item item;
    private final Direction side;
    private final Deque<BlockPos> left;
    private final JsonArray placed = new JsonArray();
    private BlockPos pos;
    private Approach approach;
    private int sneaked;
    private int clicks;
    private int waited = -1;

    /** @param side where in the block the part goes, or null for cables, which go into the middle */
    PlacePartTask(EnderMcp mod, Minecraft mc, Item item, List<BlockPos> positions, Direction side) throws ToolException {
        super(mod);
        if (!(item instanceof IPartItem<?>)) throw new ToolException(Describe.id(item) + " is not an AE2 part. Place blocks with place_block.");
        boolean cable = isCable(item);
        if (!cable && side == null) throw new ToolException("Say on which side of the block " + Describe.id(item) + " goes. A bus or storage bus works on the block at that side. A terminal faces that way.");
        this.item = item;
        this.side = cable ? null : side;
        this.left = new ArrayDeque<>(positions);
        int have = Items.count(mc.player.getInventory(), s -> s.is(item));
        if (have == 0) throw new ToolException("You don't carry " + Describe.id(item) + ".");
        if (have < positions.size() && !mc.player.getAbilities().instabuild) throw new ToolException("You carry only " + have + " " + Describe.id(item) + ", and " + positions.size() + " are needed.");
    }

    private static boolean isCable(Item item) { return item instanceof ColoredPartItem<?>; }

    @Override public String label() { return "placing " + Describe.id(item) + (left.size() + placed.size() > 1 ? " in " + (left.size() + placed.size()) + " places" : ""); }

    private static IPart part(Minecraft mc, BlockPos at, Direction side) { return mc.level.getBlockEntity(at) instanceof IPartHost host ? host.getPart(side) : null; }

    private boolean isThere(Minecraft mc) {
        IPart p = part(mc, pos, side);
        return p != null && p.getPartItem() == item;
    }

    /** AE2 looks at the block that was clicked first, and then at the one in front of the clicked side. */
    private Spot spot(Minecraft mc, Vec3 eye, double reach) {
        LocalPlayer p = mc.player;
        if (side == null) {
            for (Direction d : Direction.values()) {
                Spot s = neighbour(mc, eye, reach, d);
                if (s != null) return s;
            }
            return null;
        }
        // The side of the cable that is already there, or else the block that the part is for.
        if (mc.level.getBlockEntity(pos) instanceof IPartHost) {
            Vec3 point = core(p, eye, reach);
            if (point != null) return new Spot(pos, side, point);
        }
        return neighbour(mc, eye, reach, side);
    }

    /** A point on the middle of the cable. On its arms, AE2 would put the part where the arm goes. */
    private Vec3 core(LocalPlayer p, Vec3 eye, double reach) {
        Vec3 center = Vec3.atCenterOf(pos), out = Vec3.atLowerCornerOf(side.getNormal());
        for (int sixteenths = 2; sixteenths <= 5; sixteenths++)
            for (double[] uv : new double[][]{{0, 0}, {0, 0.08}, {0, -0.08}, {0.08, 0}, {-0.08, 0}}) {
                Vec3 across = side.getAxis() == Direction.Axis.Y ? new Vec3(uv[0], 0, uv[1]) : side.getAxis() == Direction.Axis.X ? new Vec3(0, uv[1], uv[0]) : new Vec3(uv[0], uv[1], 0);
                Vec3 point = center.add(out.scale(sixteenths / 16.0)).add(across);
                if (point.distanceTo(eye) > reach) continue;
                var hit = p.level().clip(new ClipContext(eye, point.add(point.subtract(eye).normalize().scale(0.05)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
                if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos) || hit.getDirection() != side) continue;
                Vec3 off = hit.getLocation().subtract(center);
                off = off.subtract(out.scale(off.dot(out)));
                if (Math.max(Math.abs(off.x), Math.max(Math.abs(off.y), Math.abs(off.z))) <= 0.11) return hit.getLocation();
            }
        return null;
    }

    private Spot neighbour(Minecraft mc, Vec3 eye, double reach, Direction d) {
        BlockPos at = pos.relative(d);
        BlockState s = mc.level.getBlockState(at);
        if (s.canBeReplaced() || s.getShape(mc.level, at).isEmpty()) return null;
        // Clicking another cable would put a bus on that one.
        if (side != null && mc.level.getBlockEntity(at) instanceof IPartHost) return null;
        Vec3 point = Aim.visiblePoint(mc.player, eye, at, d.getOpposite(), reach);
        return point == null ? null : new Spot(at, d.getOpposite(), point);
    }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (pos == null) {
            if (left.isEmpty()) return "placed " + placed.size() + " " + Describe.id(item);
            pos = left.poll();
            approach = null;
            clicks = 0;
            waited = -1;
            if (isThere(mc)) {
                done();
                return null;
            }
            if (part(mc, pos, side) != null) throw new ToolException("there is already " + Describe.id(part(mc, pos, side).getPartItem().asItem()) + " at " + pos.toShortString() + (side == null ? "" : ", side " + side.getName()));
            if (!(mc.level.getBlockEntity(pos) instanceof IPartHost) && !mc.level.getBlockState(pos).canBeReplaced())
                throw new ToolException("there is " + Describe.id(mc.level.getBlockState(pos).getBlock()) + " at " + pos.toShortString() + ". A part needs a free block or one with a cable");
        }
        mod.controls().take();
        if (waited >= 0) {
            waited++;
            if (isThere(mc) && waited >= CONFIRM_TICKS) done();
            else if (waited > CONFIRM_TICKS * 2) {
                if (clicks >= MAX_CLICKS) throw new ToolException(Describe.id(item) + " can't be placed at " + pos.toShortString() + ". Someone may stand in the way, or the server protects this area");
                waited = -1;
            }
            return null;
        }
        if (approach == null) {
            BlockPos at = pos;
            approach = Approach.spot(mod, "the place at " + at.toShortString(), q -> {
                Spot s = spot(mc, Aim.eye(q, true), q.blockInteractionRange() - 0.05);
                return s == null || q.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(at)) ? null : s.point;
            }, Approach.seeing(p, at, true, eye -> {
                BlockPos feet = BlockPos.containing(eye.x, eye.y - Aim.eyeHeight(p, true) + 0.01, eye.z);
                return !feet.equals(at) && !feet.above().equals(at) && spot(mc, eye, p.blockInteractionRange() - 0.5) != null;
            }), PathOptions.WALK);
        }
        if (!hasAnything(mc)) throw new ToolException("nothing next to " + pos.toShortString() + " to place it against" + (side == null ? "" : " on the side " + side.getName() + ". Place a cable there first"));
        if (approach.tick(mc) == null) {
            sneaked = 0;
            return null;
        }
        if (!p.getMainHandItem().is(item)) {
            int slot = Items.find(p.getInventory(), s -> s.is(item));
            if (slot < 0) throw new ToolException("no " + Describe.id(item) + " left");
            Items.hold(mc, slot);
            return null;
        }
        Spot s = spot(mc, Aim.eye(p, true), p.blockInteractionRange() - 0.05);
        if (s == null) return null;
        // Sneaking keeps chests and machines from being opened instead.
        mod.controls().sneak();
        if (sneaked++ < 3) return null;
        if (!Aim.at(p, s.point) || !Aim.isOn(mc, s.block, s.face)) return null;
        Aim.use(mc);
        clicks++;
        waited = 0;
        return null;
    }

    private boolean hasAnything(Minecraft mc) {
        if (side != null && mc.level.getBlockEntity(pos) instanceof IPartHost) return true;
        for (Direction d : Direction.values()) {
            BlockPos at = pos.relative(d);
            if ((side == null || side == d) && !mc.level.getBlockState(at).canBeReplaced() && !(side != null && mc.level.getBlockEntity(at) instanceof IPartHost)) return true;
        }
        return false;
    }

    private void done() {
        placed.add(Json.pos(pos));
        pos = null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("part", Describe.id(item), "placed_at", placed);
        if (side != null) Json.put(o, "side", side.getName());
        return o;
    }
}
