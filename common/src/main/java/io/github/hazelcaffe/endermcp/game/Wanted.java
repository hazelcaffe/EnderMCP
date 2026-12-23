package io.github.hazelcaffe.endermcp.game;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * A block as someone wants it to be. Only some properties count: the ones a builder decides, such as which way stairs
 * face, not the ones that follow from the neighbours or from use, such as fence connections or whether a door is open.
 */
public record Wanted(BlockState state, List<Property<?>> counting) {
    private static final Set<String> BUILDERS_CHOICE = Set.of("half", "face", "hanging", "orientation", "attachment", "vertical_direction", "hinge");
    /** Properties that are set by clicking the block after it is there, with the most clicks that can take. */
    private static final Map<Property<?>, Integer> CLICKED = Map.of(BlockStateProperties.DELAY, 3, BlockStateProperties.MODE_COMPARATOR, 1, BlockStateProperties.INVERTED, 1, BlockStateProperties.NOTE, 24,
            BlockStateProperties.OPEN, 1);

    /** Properties that count how many items went into the block. */
    private static final List<Property<Integer>> AMOUNTS = List.of(BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES, BlockStateProperties.EGGS,
            BlockStateProperties.FLOWER_AMOUNT);

    /** Everything about this state that a builder decides. */
    public static Wanted of(BlockState state) {
        List<Property<?>> counting = new ArrayList<>();
        for (Property<?> p : state.getProperties()) {
            String name = p.getName();
            if (isClicked(state, p) || BUILDERS_CHOICE.contains(name) || name.contains("facing") || name.contains("axis") || p == BlockStateProperties.SLAB_TYPE) counting.add(p);
        }
        return new Wanted(state, counting);
    }

    private static boolean isClicked(BlockState state, Property<?> p) {
        if (!CLICKED.containsKey(p)) return false;
        if (p != BlockStateProperties.OPEN) return true;
        // Iron doors don't react to a hand, and what redstone holds open opens by itself.
        Block b = state.getBlock();
        return (b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock) && b != Blocks.IRON_DOOR && b != Blocks.IRON_TRAPDOOR && !state.getValue(BlockStateProperties.POWERED);
    }

    /** What the block must be like right after it is placed, before any clicks on it. */
    private Wanted placed() { return without(p -> isClicked(state, p)); }

    private Wanted without(Predicate<Property<?>> gone) { return new Wanted(state, counting.stream().filter(p -> !gone.test(p)).toList()); }

    /** The most clicks it can need once it is there, such as for the delay of a repeater. */
    public int clicks() { return counting.stream().filter(p -> isClicked(state, p)).mapToInt(CLICKED::get).sum(); }

    /** Whether it can't be placed like this, but only be clicked into it afterwards. */
    public boolean needsClickOnceThere() { return needsClick(placedState()); }

    private BlockState placedState() {
        BlockState s = state;
        for (Property<?> p : counting) if (isClicked(state, p)) s = withDefault(s, p);
        return s;
    }

    private static <T extends Comparable<T>> BlockState withDefault(BlockState s, Property<T> p) { return s.setValue(p, s.getBlock().defaultBlockState().getValue(p)); }

    /** Whether the block is there and only needs clicks to become as wanted. */
    public boolean needsClick(BlockState now) { return !state.isAir() && !test(now) && placed().test(now); }

    /** The neighbours of a door can force its hinge to the other side. Returns the same without the hinge, or null if it doesn't count anyway. */
    public Wanted withAnyHinge() { return counting.contains(BlockStateProperties.DOOR_HINGE) ? without(p -> p == BlockStateProperties.DOOR_HINGE) : null; }

    /** Reads a block such as {@code oak_stairs[facing=north]}. Only the given properties count, and which way a pillar stands. */
    public static Wanted parse(String text) throws ToolException {
        String clean = text.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        Ids.find(BuiltInRegistries.BLOCK, clean.replaceAll("\\[.*", ""), "block");
        try {
            var result = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), clean, false);
            List<Property<?>> counting = new ArrayList<>(result.properties().keySet());
            if (result.blockState().hasProperty(BlockStateProperties.AXIS) && !counting.contains(BlockStateProperties.AXIS)) counting.add(BlockStateProperties.AXIS);
            return new Wanted(result.blockState(), counting);
        } catch (CommandSyntaxException e) {
            throw new ToolException("Can't read block '" + text + "': " + e.getMessage());
        }
    }

    /** Reads properties for a block that is known already, such as {@code facing=north,half=top}. */
    public static Wanted parse(Block block, String properties) throws ToolException {
        return parse(Describe.id(block) + "[" + properties.trim().replaceAll("^\\[|]$", "") + "]");
    }

    public boolean test(BlockState now) {
        return state.isAir() ? now.isAir() : now.is(state.getBlock()) && counting.stream().allMatch(p -> now.getValue(p).equals(state.getValue(p)));
    }

    /** What to aim for with the first item: a double slab starts as a single one. */
    public Wanted first() {
        return isDoubleSlab() ? new Wanted(state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM), counting) : placed();
    }

    private boolean isDoubleSlab() { return state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE; }

    /** Whether another item of the same kind has to go into the block that is there. */
    public boolean needsMore(BlockState now) {
        if (!now.is(state.getBlock())) return false;
        if (isDoubleSlab()) return now.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE;
        for (Property<Integer> p : AMOUNTS) if (state.hasProperty(p) && now.getValue(p) < state.getValue(p)) return true;
        return false;
    }

    /** How many items it takes to get from what is there to this. */
    public int itemsFrom(BlockState now) {
        if (test(now) && !needsMore(now) || needsClick(now)) return 0;
        if (!needsMore(now)) return items();
        if (isDoubleSlab()) return 1;
        for (Property<Integer> p : AMOUNTS) if (state.hasProperty(p)) return state.getValue(p) - now.getValue(p);
        return 1;
    }

    /** How many items it takes. */
    public int items() {
        if (isDoubleSlab()) return 2;
        for (Property<Integer> p : AMOUNTS) if (state.hasProperty(p)) return state.getValue(p);
        return 1;
    }

    /** The upper half of a door and the head of a bed appear on their own. */
    public boolean comesWithOther() {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                || state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;
    }

    public record Other(BlockPos pos, Wanted wanted) {}

    /** The second half that appears along with this one, or null. */
    public Other other(BlockPos pos) {
        if (comesWithOther()) return null;
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return new Other(pos.above(), new Wanted(state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), List.of()));
        if (state.hasProperty(BlockStateProperties.BED_PART))
            return new Other(pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING)), new Wanted(state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), List.of()));
        return null;
    }

    /** The item that places it, or null if there is none. */
    public Item item() {
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? null : item;
    }

    /** Such as "facing=north,half=top", or nothing. */
    public String properties() { return counting.stream().map(p -> p.getName() + "=" + Describe.value(state, p)).collect(Collectors.joining(",")); }

    /** For placing: a matcher of the resulting state, or null if any will do. */
    public Ids.Matcher<BlockState> matcher() {
        return new Ids.Matcher<>(counting.isEmpty() ? Describe.id(state.getBlock()) : properties(), this::test);
    }
}
