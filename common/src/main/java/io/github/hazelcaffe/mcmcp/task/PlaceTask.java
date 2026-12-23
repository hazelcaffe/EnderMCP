package io.github.hazelcaffe.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.act.Aim;
import io.github.hazelcaffe.mcmcp.act.Approach;
import io.github.hazelcaffe.mcmcp.act.Items;
import io.github.hazelcaffe.mcmcp.game.Describe;
import io.github.hazelcaffe.mcmcp.game.Screens;
import io.github.hazelcaffe.mcmcp.path.PathOptions;
import io.github.hazelcaffe.mcmcp.tool.Json;
import io.github.hazelcaffe.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Places one block by clicking a side of a neighbour, as a player does. */
public final class PlaceTask extends Task {
    /** How long to watch the new block, as a server may take it back. */
    private static final int CONFIRM_TICKS = 6;
    private static final int MAX_CLICKS = 3;

    private record Spot(BlockPos neighbour, Direction face, Vec3 point) {}

    private final BlockItem item;
    private final BlockPos pos;
    private final Direction against;
    private final BlockState before;
    private final PathOptions options;
    private final Boolean sneak;
    private Approach approach;
    private int sneaked;
    private int clicks;
    private int waited = -1;

    /**
     * @param against the direction of the neighbour to click, seen from the new block, or null for any
     * @param sneak whether to sneak, or null to do it where the neighbour could be used instead
     */
    public PlaceTask(McMcp mod, Minecraft mc, Item item, BlockPos pos, Direction against, Boolean sneak, PathOptions options) throws ToolException {
        super(mod);
        if (!(item instanceof BlockItem block)) throw new ToolException(Describe.id(item) + " is not a block. For buckets, seeds and tools use interact_block with this item. Parts of AE2 need ae2_place_part.");
        this.item = block;
        this.pos = pos;
        this.against = against;
        this.sneak = sneak;
        this.options = options;
        this.before = mc.level.getBlockState(pos);
        if (!before.canBeReplaced()) throw new ToolException("There is already " + Describe.id(before.getBlock()) + " at " + pos.toShortString() + ". Mine it first, or choose another position.");
        if (Items.find(mc.player.getInventory(), s -> s.is(item)) < 0) throw new ToolException("You don't carry " + Describe.id(item) + ".");
        boolean any = false;
        for (Direction d : Direction.values()) if ((against == null || d == against) && canClick(mc, pos.relative(d))) any = true;
        if (!any) throw new ToolException(against == null ? "Nothing next to " + pos.toShortString() + " to place it against. Place another block there first."
                : "There is nothing to place it against on the side '" + against.getName() + "'.");
    }

    private static boolean canClick(Minecraft mc, BlockPos neighbour) {
        BlockState s = mc.level.getBlockState(neighbour);
        return !s.canBeReplaced() && !s.getShape(mc.level, neighbour).isEmpty();
    }

    private Spot spot(LocalPlayer p, Vec3 eye, double reach) {
        Minecraft mc = Minecraft.getInstance();
        // The floor first: that is what a player would do, and it gives the usual orientation.
        for (Direction d : Direction.values()) {
            if (against != null && d != against || !canClick(mc, pos.relative(d))) continue;
            Vec3 point = Aim.visiblePoint(p, eye, pos.relative(d), d.getOpposite(), reach);
            if (point != null) return new Spot(pos.relative(d), d.getOpposite(), point);
        }
        return null;
    }

    private boolean isInTheWay(LocalPlayer p) {
        return p.getBoundingBox().intersects(new AABB(pos)) && !item.getBlock().defaultBlockState().getCollisionShape(p.level(), pos).isEmpty();
    }

    private Vec3 sight(LocalPlayer p) {
        if (isInTheWay(p)) return null;
        Spot s = spot(p, p.getEyePosition(), p.blockInteractionRange() - 0.05);
        return s == null ? null : s.point;
    }

    @Override public String label() { return "placing " + Describe.id(item) + " at " + pos.toShortString(); }

    /** Placing a sign opens its editor. */
    @Override public boolean usesScreen(Screen screen) { return clicks > 0; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        mod.controls().take();
        BlockState now = mc.level.getBlockState(pos);
        if (waited >= 0) {
            waited++;
            if (now != before && waited >= CONFIRM_TICKS) return "placed " + Describe.id(now.getBlock());
            if (now == before && waited > CONFIRM_TICKS * 2) {
                if (clicks >= MAX_CLICKS)
                    throw new ToolException(Describe.id(item) + " can't be placed at " + pos.toShortString() + ". Someone may stand in the way, the block may need other ground, or the server protects this area");
                waited = -1;
            }
            return null;
        }
        if (approach == null) {
            approach = Approach.spot(mod, "the place at " + pos.toShortString(), this::sight, Approach.seeing(p, pos, eye -> {
                BlockPos feet = BlockPos.containing(eye.x, eye.y - p.getEyeHeight() + 0.01, eye.z);
                return !feet.equals(pos) && !feet.above().equals(pos) && spot(p, eye, p.blockInteractionRange() - 0.5) != null;
            }), options);
        }
        if (approach.tick(mc) == null) {
            sneaked = 0;
            return null;
        }
        if (!p.getMainHandItem().is(item)) {
            int slot = Items.find(p.getInventory(), s -> s.is(item));
            if (slot < 0) throw new ToolException("no " + Describe.id(item) + " left");
            Items.hold(mc, slot);
        }
        Spot s = spot(p, p.getEyePosition(), p.blockInteractionRange() - 0.05);
        if (s == null) return null;
        // Sneaking keeps chests, doors and other blocks with a function from being used instead.
        if (sneak == null ? hasFunction(mc, s.neighbour) : sneak) {
            mod.controls().sneak();
            if (sneaked++ < 3) return null;
        }
        if (!Aim.at(p, s.point) || !Aim.isOn(mc, s.neighbour, s.face)) return null;
        Aim.use(mc);
        clicks++;
        waited = 0;
        return null;
    }

    private static boolean hasFunction(Minecraft mc, BlockPos at) {
        BlockState s = mc.level.getBlockState(at);
        return s.hasBlockEntity() || s.getMenuProvider(mc.level, at) != null || !Describe.id(s.getBlock()).startsWith("minecraft:")
                || s.getCollisionShape(mc.level, at).isEmpty() || !s.isCollisionShapeFullBlock(mc.level, at);
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        BlockState now = mc.level.getBlockState(pos);
        JsonObject o = Json.obj("position", pos, "block", Describe.id(now.getBlock()));
        JsonObject state = Describe.state(now);
        if (!state.isEmpty()) o.add("properties", state);
        if (mc.screen != null) Json.put(o, "open_screen", Screens.name(mc.screen));
        return o;
    }
}
