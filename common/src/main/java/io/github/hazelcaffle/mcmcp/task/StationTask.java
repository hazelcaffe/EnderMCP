package io.github.hazelcaffle.mcmcp.task;

import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.act.Aim;
import io.github.hazelcaffle.mcmcp.act.Approach;
import io.github.hazelcaffle.mcmcp.game.BlockScan;
import io.github.hazelcaffle.mcmcp.game.Describe;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Work in the menu of a block such as a crafting table or furnace: finds one nearby, opens it, works, closes it. */
abstract class StationTask extends Task {
    private static final int OPEN_TICKS = 40;

    /** Where the player said the station is, or null to look for one. */
    private final BlockPos given;
    private final int radius;
    private BlockScan scan;
    private List<BlockPos> candidates;
    protected BlockPos pos;
    private Approach approach;
    private int sinceClick = -1;
    private int clicks;
    private boolean opened;
    private AbstractContainerMenu menu;
    private String problem;

    StationTask(McMcp mod, BlockPos given, int radius) {
        super(mod);
        this.given = given;
        this.radius = radius;
    }

    /** The kind of block, for messages, such as "crafting table". */
    protected abstract String stationName();

    protected abstract boolean isStation(BlockState state);

    protected abstract boolean accepts(AbstractContainerMenu menu);

    /** One tick of work in the open menu. */
    protected abstract String work(Minecraft mc, AbstractContainerMenu menu) throws ToolException;

    @Override public boolean usesScreen(Screen screen) { return screen instanceof AbstractContainerScreen<?> s && accepts(s.getMenu()); }

    @Override
    public final String tick(Minecraft mc) throws ToolException {
        AbstractContainerMenu now = mc.player.containerMenu;
        if (menu != null && now != menu) throw new ToolException("the " + stationName() + " screen was closed");
        if (accepts(now)) {
            menu = now;
            return work(mc, now);
        }
        open(mc);
        return null;
    }

    private void open(Minecraft mc) throws ToolException {
        if (sinceClick >= 0) {
            if (++sinceClick < OPEN_TICKS) {
                mod.controls().take();
                return;
            }
            sinceClick = -1;
            if (clicks >= 2) next(mc, "it did not open. Something may block it, or the server doesn't allow it");
            return;
        }
        if (pos == null && !choose(mc)) return;
        if (approach == null) approach = Approach.block(mod, mc.player, pos, null, Describe.id(mc.level.getBlockState(pos).getBlock()) + " at " + pos.toShortString(), PathOptions.WALK);
        Vec3 point;
        try {
            point = approach.tick(mc);
        } catch (ToolException e) {
            next(mc, e.getMessage());
            return;
        }
        if (point == null) return;
        mod.controls().take();
        if (!Aim.at(mc.player, point) || !Aim.isOn(mc, pos, null)) return;
        // Held items such as a bucket would be used instead of opening the block if the player sneaked. They don't here.
        Aim.use(mc);
        clicks++;
        sinceClick = 0;
        opened = true;
    }

    private boolean choose(Minecraft mc) throws ToolException {
        if (candidates == null) {
            if (given != null) candidates = new ArrayList<>(List.of(given));
            else {
                if (scan == null) scan = new BlockScan(mc.level, mc.player.blockPosition(), radius, 4, this::isStation, p -> true);
                if (!scan.run(BlockScan.SLICE_NANOS)) return false;
                candidates = new ArrayList<>(scan.results());
            }
            if (candidates.isEmpty())
                throw new ToolException("there is no " + stationName() + " within " + radius + " blocks. Place one with place_block, or go to one and try again");
        }
        pos = candidates.removeFirst();
        approach = null;
        clicks = 0;
        return true;
    }

    private void next(Minecraft mc, String why) throws ToolException {
        problem = why;
        String at = pos.toShortString();
        pos = null;
        if (candidates.isEmpty()) throw new ToolException("the " + stationName() + " at " + at + " can't be used: " + problem);
    }

    /** Closing gives back what is left in a crafting grid. */
    @Override
    public void end(Minecraft mc) {
        if (opened && mc.player != null && menu != null && mc.player.containerMenu == menu && menu != mc.player.inventoryMenu) mc.player.closeContainer();
    }
}
