package io.github.hazelcaffe.endermcp.adapter.create;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.SidedFilteringBehaviour;
import io.github.hazelcaffe.endermcp.act.Aim;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The small boxes on Create's machines where a player sets a filter or a value by hand. */
final class Boxes {
    /** @param side the side of the block it is on, or null if there is only one */
    record Box(ValueSettingsBehaviour behaviour, Direction side) {
        boolean isFilter() { return behaviour instanceof FilteringBehaviour; }

        FilteringBehaviour filter() { return (FilteringBehaviour) behaviour; }
    }

    private Boxes() {}

    static List<Box> of(SmartBlockEntity be) {
        List<Box> out = new ArrayList<>();
        for (BlockEntityBehaviour b : be.getAllBehaviours()) {
            if (b instanceof SidedFilteringBehaviour sided) {
                for (Direction d : Direction.values()) if (sided.get(d) != null) out.add(new Box(sided.get(d), d));
            } else if (b instanceof ValueSettingsBehaviour v && v.isActive()) out.add(new Box(v, null));
        }
        return out;
    }

    /** Where to look from this eye position to click the box, or null if it is hidden or too far away. */
    static Vec3 visible(LocalPlayer p, Vec3 eye, BlockPos pos, Box box, double reach) {
        Level level = p.level();
        ValueBoxTransform slot = box.behaviour.getSlotPositioning();
        if (slot instanceof ValueBoxTransform.Sided sided) {
            for (Direction d : box.side != null ? new Direction[]{box.side} : Direction.values()) {
                sided.fromSide(d);
                Vec3 point = sided.shouldRender(level, pos, level.getBlockState(pos)) ? visible(p, eye, pos, box, reach, d) : null;
                if (point != null) return point;
            }
            return null;
        }
        return visible(p, eye, pos, box, reach, box.side);
    }

    private static Vec3 visible(LocalPlayer p, Vec3 eye, BlockPos pos, Box box, double reach, Direction side) {
        Vec3 offset = box.behaviour.getSlotPositioning().getLocalOffset(p.level(), pos, p.level().getBlockState(pos));
        if (offset == null) return null;
        Vec3 at = Vec3.atLowerCornerOf(pos).add(offset), way = at.subtract(eye).normalize();
        if (at.distanceTo(eye) > reach) return null;
        // The box may float just in front of the block or lie just inside it.
        BlockHitResult hit = p.level().clip(new ClipContext(eye, at.add(way.scale(0.4)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos) || side != null && hit.getDirection() != side) return null;
        return box.behaviour.testHit(hit.getLocation()) ? hit.getLocation() : null;
    }

    /** Whether the crosshair is on the box now. */
    static boolean isOn(net.minecraft.client.Minecraft mc, BlockPos pos, Box box) {
        if (!Aim.isOn(mc, pos, null)) return false;
        BlockHitResult hit = (BlockHitResult) mc.hitResult;
        if (box.behaviour.getSlotPositioning() instanceof ValueBoxTransform.Sided sided) sided.fromSide(hit.getDirection());
        return (box.side == null || hit.getDirection() == box.side) && box.behaviour.testHit(hit.getLocation());
    }
}
