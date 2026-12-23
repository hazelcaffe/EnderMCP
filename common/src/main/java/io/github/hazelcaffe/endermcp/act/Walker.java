package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.Controls;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.path.PathSearch;
import io.github.hazelcaffe.endermcp.path.PathStep;
import io.github.hazelcaffe.endermcp.path.PathStep.Kind;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Walks along one path, with the same inputs a player has: looking, moving, jumping, sneaking and clicking. */
public final class Walker {
    enum Status { WALKING, ARRIVED, BLOCKED }

    private static final int STUCK_TICKS = 45;

    private final EnderMcp mod;
    private final PathOptions options;
    private final List<PathStep> steps;
    private final Predicate<BlockPos> mustStay;
    private final BiConsumer<BlockPos, Block> onBroken;
    private BlockPos from;
    private float fromHeight;
    private int next;
    private double closest = Double.MAX_VALUE;
    private int stuck;
    private int checked = -1;
    private Breaker breaker;
    private int clickWait;
    private int doorTries;
    private final Deque<BlockPos> opened = new ArrayDeque<>();
    private int closing;
    private int doorAge;

    Walker(EnderMcp mod, List<PathStep> steps, BlockPos from, float fromHeight, PathOptions options, Predicate<BlockPos> mustStay, BiConsumer<BlockPos, Block> onBroken) {
        this.mod = mod;
        this.steps = steps;
        this.from = from;
        this.fromHeight = fromHeight;
        this.options = options;
        this.mustStay = mustStay;
        this.onBroken = onBroken;
    }

    int remaining() { return steps.size() - next; }

    /** Whether this is a good moment to stop: on the ground, not in the middle of a jump or of breaking something. */
    boolean canPause(LocalPlayer p) { return breaker == null && opened.isEmpty() && (p.onGround() || p.isInWater() || p.onClimbable()); }

    Status tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        mod.controls().take();
        if (clickWait > 0) clickWait--;
        advance(p);
        if (closeDoorBehind(mc, p)) return Status.WALKING;
        if (next >= steps.size()) return Status.ARRIVED;
        PathStep step = steps.get(next);

        if (breaker == null) {
            for (BlockPos b : step.breaks()) {
                if (mc.level.getBlockState(b).getCollisionShape(mc.level, b).isEmpty()) continue;
                breaker = new Breaker(mod, mc, b);
                break;
            }
        }
        if (breaker != null) {
            stuck = 0;
            if (!breaker.tick(mc)) return Status.WALKING;
            onBroken.accept(breaker.pos(), breaker.block());
            breaker = null;
            // Sand or gravel may have fallen into the gap, so look again on the next tick.
            return Status.WALKING;
        }
        if (step.kind() != Kind.PILLAR && next != checked) {
            // The world may have changed since the path was made.
            checked = next;
            if (!step.breaks().isEmpty() || next > 0 && steps.get(next - 1).kind() == Kind.PILLAR) checked = next;
            else if (!PathSearch.isStillPossible(new LevelPathWorld(p, options.dig(), mustStay), options, from, fromHeight, step)) return Status.BLOCKED;
        }
        BlockPos door = closedDoor(mc, step);
        if (door != null) return openDoor(mc, p, door);
        if (step.kind() == Kind.PILLAR) pillar(mc, p, step);
        else move(mc, p, step);
        return isStuck(p, step) ? Status.BLOCKED : Status.WALKING;
    }

    /** Skips every step that the player has already made. */
    private void advance(LocalPlayer p) {
        for (int i = Math.min(next + 3, steps.size() - 1); i >= next; i--) {
            if (!isAt(p, i)) continue;
            // Blocks that later steps need to be broken or doors that need opening can't be skipped.
            boolean skips = false;
            for (int j = next; j < i; j++) if (steps.get(j + 1).kind() == Kind.PILLAR || !steps.get(j + 1).breaks().isEmpty()) skips = true;
            if (skips) continue;
            from = steps.get(i).pos();
            fromHeight = steps.get(i).height();
            next = i + 1;
            closest = Double.MAX_VALUE;
            stuck = 0;
            doorTries = 0;
            return;
        }
    }

    private boolean isAt(LocalPlayer p, int i) {
        PathStep s = steps.get(i);
        double dx = Math.abs(p.getX() - s.pos().getX() - 0.5), dz = Math.abs(p.getZ() - s.pos().getZ() - 0.5), dy = p.getY() - s.feetY();
        boolean last = i == steps.size() - 1;
        boolean precise = last || steps.get(i + 1).kind() != Kind.WALK || !steps.get(i + 1).breaks().isEmpty() || turns(i);
        double r = last ? 0.2 : precise ? 0.3 : 0.5;
        if (dx > r || dz > r) return false;
        return switch (s.kind()) {
            case SWIM -> Math.abs(dy) < 1 && (p.isInWater() || p.onGround());
            case CLIMB -> dy > -0.3 && dy < 0.8;
            case PILLAR -> p.onGround() && Math.abs(dy) < 0.1;
            default -> p.onGround() && Math.abs(dy) < 0.6;
        };
    }

    private boolean turns(int i) {
        if (i + 1 >= steps.size()) return true;
        BlockPos a = i == 0 ? from : steps.get(i - 1).pos(), b = steps.get(i).pos(), c = steps.get(i + 1).pos();
        return b.getX() - a.getX() != c.getX() - b.getX() || b.getZ() - a.getZ() != c.getZ() - b.getZ();
    }

    private void move(Minecraft mc, LocalPlayer p, PathStep step) {
        Controls keys = mod.controls();
        double dx = step.pos().getX() + 0.5 - p.getX(), dz = step.pos().getZ() + 0.5 - p.getZ();
        double flat = Math.hypot(dx, dz);
        double rise = step.feetY() - p.getY();
        boolean water = p.isInWater();
        boolean climbing = p.onClimbable();
        boolean inPlace = flat < 0.12;
        float yaw = inPlace ? p.getYRot() : (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
        Aim.to(p, yaw, Mth.clamp(p.getXRot(), -10, 25), 45);
        float off = Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));
        // On a ladder, only correct larger errors, so the player doesn't slip off.
        if (!inPlace && off < 50 && !(step.kind() == Kind.CLIMB && climbing && flat < 0.2)) keys.move(1, 0);

        if (water) {
            // Hold jump to stay up, climb out or rise. Sneak to sink.
            if (step.kind() == Kind.SWIM && rise < -0.6) keys.sneak();
            else if (rise > -0.3 || p.isUnderWater()) keys.jump();
        } else if (climbing && step.kind() != Kind.JUMP) {
            if (rise > 0.05) keys.jump();
            else if (rise < -0.05 && mc.level.getBlockState(p.blockPosition()).is(Blocks.SCAFFOLDING)) keys.sneak();
        } else if (step.kind() == Kind.CLIMB && rise < -0.05 && mc.level.getBlockState(step.pos()).is(Blocks.SCAFFOLDING)) {
            keys.sneak();
        } else if (rise > 0.6 && p.onGround() && flat < 1.5 && off < 25) {
            keys.jump();
        } else if (rise > 0.6 && climbing) {
            keys.jump();
        } else if (stuck == 20 && p.onGround()) {
            // Odd shapes from other mods may need a hop.
            keys.jump();
        }
        if (canSprint(p)) {
            keys.sprint();
            keys.applySprint(p);
        } else if (p.isSprinting() && step.kind() != Kind.WALK) p.setSprinting(false);
    }

    /** Only on a straight, level stretch, so a sprint never carries the player over an edge. */
    private boolean canSprint(LocalPlayer p) {
        if (next + 2 >= steps.size() || p.isInWater()) return false;
        for (int i = next; i <= next + 2; i++) {
            PathStep s = steps.get(i);
            if (s.kind() != Kind.WALK || !s.breaks().isEmpty() || i < next + 2 && turns(i)) return false;
        }
        return true;
    }

    private boolean isStuck(LocalPlayer p, PathStep step) {
        double distance = p.position().distanceTo(new Vec3(step.pos().getX() + 0.5, step.feetY(), step.pos().getZ() + 0.5));
        if (distance < closest - 0.05) {
            closest = distance;
            stuck = 0;
        } else stuck++;
        return stuck > STUCK_TICKS;
    }

    // ---- doors ----

    /** A closed door or gate that this step goes through, or null. */
    private BlockPos closedDoor(Minecraft mc, PathStep step) {
        for (BlockPos base : new BlockPos[]{from, step.pos()})
            for (BlockPos pos : new BlockPos[]{base, base.above()}) {
                BlockState s = mc.level.getBlockState(pos);
                if (isDoor(s) && !s.getValue(BlockStateProperties.OPEN)) return pos;
            }
        return null;
    }

    private static boolean isDoor(BlockState s) { return s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock; }

    private Status openDoor(Minecraft mc, LocalPlayer p, BlockPos door) {
        if (clickWait > 0) return Status.WALKING;
        Vec3 point = Aim.visiblePoint(p, door, null);
        if (point == null) return Status.BLOCKED;
        if (!Aim.at(p, point) || !Aim.isOn(mc, door, null)) return ++stuck > STUCK_TICKS ? Status.BLOCKED : Status.WALKING;
        if (++doorTries > 3) return Status.BLOCKED;
        Aim.use(mc);
        clickWait = 8;
        stuck = 0;
        if (!opened.contains(door)) opened.addLast(door.immutable());
        return Status.WALKING;
    }

    /** Closes a door that the path opened, once the player is through. Returns true while busy with it. */
    private boolean closeDoorBehind(Minecraft mc, LocalPlayer p) {
        BlockPos door = opened.peekFirst();
        if (door == null) return false;
        BlockState s = mc.level.getBlockState(door);
        boolean open = isDoor(s) && s.getValue(BlockStateProperties.OPEN);
        if (!open) {
            // It opens a moment after the click. If it is closed later, somebody else did it.
            if (++doorAge > 20) forgetDoor();
            return false;
        }
        if (!p.onGround()) return false;
        for (int i = next; i < Math.min(next + 3, steps.size()); i++)
            if (steps.get(i).pos().getX() == door.getX() && steps.get(i).pos().getZ() == door.getZ()) return false;
        // Still in the doorway.
        if (Math.max(Math.abs(p.getX() - door.getX() - 0.5), Math.abs(p.getZ() - door.getZ() - 0.5)) < 0.85) return false;
        Vec3 point = Aim.visiblePoint(p, door, null);
        if (point == null || ++closing > 30) {
            forgetDoor();
            return false;
        }
        if (Aim.at(p, point) && Aim.isOn(mc, door, null) && clickWait == 0) {
            Aim.use(mc);
            clickWait = 4;
            forgetDoor();
        }
        return true;
    }

    private void forgetDoor() {
        opened.removeFirst();
        closing = doorAge = 0;
    }

    // ---- pillar ----

    /** A plain full block that is fine to leave behind. */
    public static boolean isFiller(ItemStack s) {
        if (!(s.getItem() instanceof BlockItem item)) return false;
        Block b = item.getBlock();
        BlockState state = b.defaultBlockState();
        return !(b instanceof FallingBlock) && !state.hasBlockEntity() && (state.is(net.minecraft.tags.BlockTags.DIRT)
                || state.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || state.is(net.minecraft.tags.BlockTags.BASE_STONE_NETHER)
                || b == Blocks.COBBLESTONE || b == Blocks.COBBLED_DEEPSLATE || b == Blocks.NETHERRACK || b == Blocks.END_STONE);
    }

    /** The slot with the filler that is quickest to take away again, such as dirt before cobblestone, or -1. */
    public static int findFiller(LocalPlayer p) {
        int best = -1;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++)
            if (isFiller(p.getInventory().getItem(i)) && (best < 0 || hardness(p.getInventory().getItem(i)) < hardness(p.getInventory().getItem(best)))) best = i;
        return best;
    }

    private static float hardness(ItemStack s) { return ((BlockItem) s.getItem()).getBlock().defaultDestroyTime(); }

    static int fillers(LocalPlayer p) { return Items.count(p.getInventory(), Walker::isFiller); }

    private void pillar(Minecraft mc, LocalPlayer p, PathStep step) throws ToolException {
        Controls keys = mod.controls();
        BlockPos below = from.below();
        int slot = findFiller(p);
        if (slot < 0) throw new ToolException("no blocks left to pillar up with. Carry dirt or cobblestone");
        if (!p.getMainHandItem().is(p.getInventory().getItem(slot).getItem())) Items.hold(mc, slot);
        double dx = from.getX() + 0.5 - p.getX(), dz = from.getZ() + 0.5 - p.getZ();
        if (Math.hypot(dx, dz) > 0.25 && p.onGround()) {
            Aim.to(p, (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, 60, 60);
            keys.move(1, 0).sneak();
            return;
        }
        Aim.to(p, p.getYRot(), 90, 60);
        boolean placed = !mc.level.getBlockState(from).canBeReplaced();
        if (placed) return;
        keys.jump();
        if (p.getY() > from.getY() + 1.0 && clickWait == 0 && Aim.isOn(mc, below, Direction.UP)) {
            Aim.use(mc);
            clickWait = 4;
            if (options.onPillar() != null) options.onPillar().accept(from.asLong());
        }
    }
}
