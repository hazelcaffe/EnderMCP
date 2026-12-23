package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.game.Worlds;
import io.github.hazelcaffe.endermcp.path.Cell;
import io.github.hazelcaffe.endermcp.path.PathWorld;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Shows the loaded world to the pathfinder. Remembers what it has read, so make a new one for each search. */
public final class LevelPathWorld implements PathWorld {
    /** Things players build with. Paths never break them, only what looks like natural ground. */
    private static final List<TagKey<Block>> BUILT = List.of(BlockTags.PLANKS, BlockTags.WOOL, BlockTags.WOOL_CARPETS, BlockTags.STONE_BRICKS, BlockTags.BUTTONS,
            BlockTags.PRESSURE_PLATES, BlockTags.DOORS, BlockTags.TRAPDOORS, BlockTags.STAIRS, BlockTags.SLABS, BlockTags.WALLS, BlockTags.FENCES, BlockTags.FENCE_GATES,
            BlockTags.BANNERS, BlockTags.RAILS, BlockTags.BEDS, BlockTags.CANDLES, BlockTags.FLOWER_POTS, BlockTags.ALL_SIGNS, BlockTags.ANVIL, BlockTags.CAULDRONS,
            BlockTags.IMPERMEABLE, BlockTags.CROPS, BlockTags.BEACON_BASE_BLOCKS, common("glass_blocks"), common("glass_panes"), common("concretes"), common("bookshelves"),
            common("glazed_terracottas"), common("player_workstations/crafting_tables"));

    private final LocalPlayer player;
    private final Level level;
    private final boolean dig;
    private final Predicate<BlockPos> mustStay;
    private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();
    private final Map<BlockState, Cell> byState = new IdentityHashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private LevelChunk chunk;
    private int chunkX = Integer.MIN_VALUE, chunkZ;

    /** @param mustStay positions that may never be dug, on top of the general rules */
    public LevelPathWorld(LocalPlayer player, boolean dig, Predicate<BlockPos> mustStay) {
        this.player = player;
        this.level = player.level();
        this.dig = dig;
        this.mustStay = mustStay;
    }

    private static TagKey<Block> common(String path) { return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", path)); }

    @Override
    public Cell cell(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        Cell c = cells.get(key);
        if (c == null) cells.put(key, c = read(x, y, z));
        return c;
    }

    private Cell read(int x, int y, int z) {
        if (y < level.getMinBuildHeight()) return Cell.OUTSIDE;
        if (x >> 4 != chunkX || z >> 4 != chunkZ) {
            chunkX = x >> 4;
            chunkZ = z >> 4;
            chunk = Worlds.chunk(level, chunkX, chunkZ);
        }
        if (chunk == null) return Cell.OUTSIDE;
        if (y >= level.getMaxBuildHeight()) return Cell.AIR;
        pos.set(x, y, z);
        BlockState state = chunk.getBlockState(pos);
        if (state.isAir()) return Cell.AIR;
        Cell known = byState.get(state);
        if (known == null) {
            known = make(state);
            if (!state.getBlock().hasDynamicShape()) byState.put(state, known);
        }
        if (known.digTicks() != Cell.NEVER && mustStay.test(pos)) return new Cell(known.flags(), known.bottom(), known.top(), Cell.NEVER);
        return known;
    }

    private Cell make(BlockState state) {
        Block block = state.getBlock();
        int flags = 0;
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) flags |= fluid.is(FluidTags.WATER) ? Cell.WATER : fluid.is(FluidTags.LAVA) ? Cell.LAVA : Cell.DANGER;
        VoxelShape shape = state.getCollisionShape(level, pos);
        float bottom = 0, top = 0;
        if (!shape.isEmpty()) {
            flags |= Cell.SOLID;
            bottom = (float) shape.min(Direction.Axis.Y);
            top = (float) shape.max(Direction.Axis.Y);
        }
        else if (!state.canBeReplaced()) flags |= Cell.FILLED;
        if (state.is(BlockTags.CLIMBABLE)) flags |= Cell.CLIMB;
        if (state.is(BlockTags.FIRE) || block == Blocks.CACTUS || block == Blocks.SWEET_BERRY_BUSH || block == Blocks.POWDER_SNOW || block == Blocks.WITHER_ROSE
                || block == Blocks.LAVA_CAULDRON || block == Blocks.POINTED_DRIPSTONE || block == Blocks.BUBBLE_COLUMN) flags |= Cell.DANGER;
        if (block == Blocks.MAGMA_BLOCK || block instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) flags |= Cell.HOT_FLOOR;
        if (state.is(BlockTags.PORTALS)) flags |= Cell.PORTAL;
        if (block == Blocks.COBWEB || block == Blocks.SOUL_SAND || block == Blocks.HONEY_BLOCK || block == Blocks.TURTLE_EGG || block == Blocks.TRIPWIRE
                || state.is(BlockTags.PRESSURE_PLATES)) flags |= Cell.SLOW;
        if (block instanceof FallingBlock) flags |= Cell.FALLS;
        if (block instanceof DoorBlock || block instanceof FenceGateBlock) {
            flags |= Cell.DOOR;
            if (state.getValue(BlockStateProperties.OPEN)) flags |= Cell.DOOR_OPEN;
            if (!(block instanceof DoorBlock door) || door.type().canOpenByHand()) flags |= Cell.DOOR_BY_HAND;
            if (state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == Direction.Axis.X) flags |= Cell.DOOR_ALONG_X;
        }
        return new Cell(flags, bottom, top, dig && !shape.isEmpty() && mayDig(state) ? Items.digTicks(player, state) : Cell.NEVER);
    }

    /** Whether a path may break this block to get through. */
    private static boolean mayDig(BlockState state) {
        if (state.hasBlockEntity() || state.isSignalSource() || !state.getFluidState().isEmpty() || state.is(Blocks.CRAFTING_TABLE)) return false;
        for (TagKey<Block> tag : BUILT) if (state.is(tag)) return false;
        return true;
    }
}
