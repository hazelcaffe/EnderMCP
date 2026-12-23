package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.act.Placement;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Ids.Matcher;
import io.github.hazelcaffe.endermcp.game.Screens;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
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

import java.util.ArrayList;
import java.util.List;

/** Places one block by clicking a side of a neighbour, as a player does. */
public final class PlaceTask extends Task {
    /** How long to watch the new block, as a server may take it back. */
    private static final int CONFIRM_TICKS = 6;
    private static final int MAX_CLICKS = 3;
    private static final int MAX_TURNING = 100;

    private final Placement.Wish wish;
    private final Matcher<BlockState> wanted;
    private final BlockItem item;
    private final BlockPos pos;
    private final BlockState before;
    private final PathOptions options;
    private final int confirmTicks;
    private Approach approach;
    private int sneaked;
    private int turning;
    private int clicks;
    private int waited = -1;

    /**
     * @param against the direction of the neighbour to click, seen from the new block, or null for any
     * @param sneak whether to sneak, or null to do it where the neighbour could be used instead
     * @param wanted what the new block must be like, such as which way it faces, or null for anything
     */
    public PlaceTask(EnderMcp mod, Minecraft mc, Item item, BlockPos pos, Direction against, Boolean sneak, Matcher<BlockState> wanted, PathOptions options) throws ToolException {
        this(mod, mc, item, pos, against, sneak, wanted, options, CONFIRM_TICKS);
    }

    PlaceTask(EnderMcp mod, Minecraft mc, Item item, BlockPos pos, Direction against, Boolean sneak, Matcher<BlockState> wanted, PathOptions options, int confirmTicks) throws ToolException {
        super(mod);
        if (!(item instanceof BlockItem block)) throw new ToolException(Describe.id(item) + " is not a block. For buckets, seeds and tools use interact_block with this item. Parts of AE2 need ae2_place_part.");
        this.item = block;
        this.pos = pos;
        this.wanted = wanted;
        this.wish = new Placement.Wish(block, pos, against, sneak, wanted);
        this.options = options.keeping(pos);
        this.confirmTicks = confirmTicks;
        this.before = mc.level.getBlockState(pos);
        if (!before.canBeReplaced()) throw new ToolException("There is already " + Describe.id(before.getBlock()) + " at " + pos.toShortString() + ". Remove it first with break_block, or choose another position.");
        if (Items.find(mc.player.getInventory(), s -> s.is(item)) < 0) throw new ToolException("You don't carry " + Describe.id(item) + ".");
        boolean any = false;
        for (Direction d : Direction.values()) if ((against == null || d == against) && Placement.canClick(mc, pos.relative(d))) any = true;
        if (!any) throw new ToolException(against == null ? "Nothing next to " + pos.toShortString() + " to place it against. Place another block there first."
                : "There is nothing to place it against on the side '" + against.getName() + "'.");
        if (wanted == null) return;
        // A log only lies down against a wall, for example.
        List<String> helpful = new ArrayList<>();
        for (Direction d : Direction.values()) {
            if (against != null && d != against || !Placement.wouldHelp(mc.player, wish, d)) continue;
            if (Placement.canClick(mc, pos.relative(d))) return;
            helpful.add(d.getName());
        }
        if (!helpful.isEmpty()) throw new ToolException("Nothing next to " + pos.toShortString() + " lets it come out with " + wanted.label() + ". That takes a click on a block on one of these sides of it, so put one there first: " + String.join(" or ", helpful) + ". It can go away afterwards.");
    }

    private boolean isInTheWay(LocalPlayer p) {
        return p.getBoundingBox().intersects(new AABB(pos)) && !item.getBlock().defaultBlockState().getCollisionShape(p.level(), pos).isEmpty();
    }

    private Placement click(LocalPlayer p) { return isInTheWay(p) ? null : Placement.find(p, p.position(), wish, p.blockInteractionRange() - 0.05); }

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
            if (now != before && waited >= confirmTicks)
                return "placed " + Describe.id(now.getBlock()) + (wanted == null || wanted.test(now) ? "" : ", but it did not come out as " + wanted.label() + ". See its properties");
            if (now == before && waited > CONFIRM_TICKS * 2) {
                if (clicks >= MAX_CLICKS)
                    throw new ToolException(Describe.id(item) + " can't be placed at " + pos.toShortString() + ". Someone may stand in the way, the block may need other ground, or the server protects this area");
                waited = -1;
            }
            return null;
        }
        if (approach == null) {
            String what = wanted == null ? "the place at " + pos.toShortString() : "a spot from which " + Describe.id(item) + " can be placed with " + wanted.label();
            approach = Approach.spot(mod, what, q -> {
                Placement click = click(q);
                return click == null ? null : click.point();
            }, Approach.seeing(p, pos, eye -> {
                Vec3 feet = eye.subtract(0, Aim.eyeHeight(p, false), 0);
                BlockPos at = BlockPos.containing(feet.x, feet.y + 0.01, feet.z);
                return !at.equals(pos) && !at.above().equals(pos) && Placement.find(p, feet, wish, p.blockInteractionRange() - 0.5) != null;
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
        Placement click = click(p);
        if (click == null) return null;
        // Sneaking keeps chests, doors and other blocks with a function from being used instead.
        if (click.sneak()) {
            mod.controls().sneak();
            if (sneaked++ < 3) return null;
        }
        // The way a block faces depends on where the server thinks the player looks.
        boolean steady = wanted == null || turning > 10 ? Aim.at(p, click.point()) : Aim.steadyAt(p, click.point(), 0.5f);
        turning++;
        if (!steady || !Aim.isOn(mc, click.neighbour(), click.face())) {
            if (turning > MAX_TURNING) throw new ToolException("can't aim at the block next to " + pos.toShortString() + ". Something is in the way");
            return null;
        }
        turning = 0;
        Aim.use(mc);
        clicks++;
        waited = 0;
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        BlockState now = mc.level.getBlockState(pos);
        JsonObject o = Json.obj("position", pos, "block", Describe.id(now.getBlock()));
        JsonObject state = Describe.state(now);
        if (state.size() > 0) o.add("properties", state);
        if (mc.screen != null) Json.put(o, "open_screen", Screens.name(mc.screen));
        return o;
    }
}
