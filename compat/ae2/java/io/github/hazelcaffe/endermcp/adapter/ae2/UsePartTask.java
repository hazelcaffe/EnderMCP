package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.items.materials.UpgradeCardItem;
import appeng.parts.BusCollisionHelper;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Screens;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Clicks one part of a cable block. A bus between a cable and a chest can only be hit from the side. */
final class UsePartTask extends Task {
    private static final int WATCH_TICKS = 15;

    private final BlockPos pos;
    private final Direction side;
    private final Item item;
    private final boolean sneak;
    private final String what;
    private Approach approach;
    private int sneaked;
    private int aiming;
    private int watched = -1;

    UsePartTask(EnderMcp mod, Minecraft mc, BlockPos pos, Direction side, Item item, boolean sneak) throws ToolException {
        super(mod);
        this.pos = pos;
        this.side = side;
        this.item = item;
        // Cards only go in while sneaking.
        this.sneak = sneak || item instanceof UpgradeCardItem;
        IPart part = part(mc);
        if (part == null) throw new ToolException("There is no part " + (side == null ? "in the center of " : "on the side " + side.getName() + " of ") + pos.toShortString() + ". ae2_inspect lists the parts of a block.");
        this.what = Describe.id(part.getPartItem().asItem()) + " at " + pos.toShortString();
        if (item != null && Items.find(mc.player.getInventory(), s -> s.is(item)) < 0) throw new ToolException("You don't carry " + Describe.id(item) + ".");
    }

    private IPart part(Minecraft mc) { return mc.level.getBlockEntity(pos) instanceof IPartHost host ? host.getPart(side) : null; }

    @Override public String label() { return "using " + what; }

    @Override public boolean usesScreen(Screen screen) { return watched >= 0; }

    private boolean hits(Minecraft mc, BlockHitResult hit) {
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) && mc.level.getBlockEntity(pos) instanceof IPartHost host
                && host.selectPartWorld(hit.getLocation()).part == part(mc);
    }

    private Vec3 visible(Minecraft mc, Vec3 eye, double reach) {
        IPart part = part(mc);
        if (part == null) return null;
        List<AABB> boxes = new ArrayList<>();
        part.getBoxes(new BusCollisionHelper(boxes, side, true));
        for (AABB box : boxes) {
            for (Direction d : Direction.values()) {
                Vec3 half = new Vec3(box.getXsize() / 2 * d.getStepX(), box.getYsize() / 2 * d.getStepY(), box.getZsize() / 2 * d.getStepZ());
                Vec3 point = Vec3.atLowerCornerOf(pos).add(box.getCenter()).add(half);
                if (point.distanceTo(eye) > reach) continue;
                Vec3 into = point.add(point.subtract(eye).normalize().scale(0.03));
                BlockHitResult hit = mc.level.clip(new ClipContext(eye, into, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
                if (hits(mc, hit)) return hit.getLocation();
            }
        }
        return null;
    }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (watched >= 0) {
            if (mc.screen != null && watched >= 5) return "opened " + Screens.name(mc.screen);
            return ++watched < WATCH_TICKS ? null : "clicked " + what;
        }
        if (part(mc) == null) throw new ToolException(what + " is gone");
        if (approach == null) approach = Approach.spot(mod, what, q -> visible(mc, Aim.eye(q, sneak), q.blockInteractionRange() - 0.05),
                Approach.seeing(p, pos, sneak, eye -> visible(mc, eye, p.blockInteractionRange() - 0.4) != null), PathOptions.WALK);
        Vec3 point = approach.tick(mc);
        if (point == null) return null;
        mod.controls().take();
        if (item != null && !p.getMainHandItem().is(item)) {
            Items.hold(mc, Items.find(p.getInventory(), s -> s.is(item)));
            return null;
        }
        if (item == null && !p.getMainHandItem().isEmpty())
            for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).isEmpty()) p.getInventory().selected = i;
        if (sneak) {
            mod.controls().sneak();
            if (sneaked++ < 3) return null;
        }
        boolean aimed = Aim.at(p, point);
        Aim.isOn(mc, pos, null);
        if (!(mc.hitResult instanceof BlockHitResult hit) || !hits(mc, hit)) {
            if (aimed && ++aiming > 40) throw new ToolException("can't aim at " + what + ". Something is in the way");
            return null;
        }
        Aim.use(mc);
        watched = 0;
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        if (watched < 0) return new JsonObject();
        IPart now = part(mc);
        return Json.obj("open_screen", mc.screen == null ? null : Screens.name(mc.screen), "part", now == null ? "removed" : Describe.id(now.getPartItem().asItem()));
    }
}
