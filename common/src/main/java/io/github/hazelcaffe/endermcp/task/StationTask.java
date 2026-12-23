package io.github.hazelcaffe.endermcp.task;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.game.BlockScan;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Work in the menu of a block such as a crafting table or furnace: finds one nearby, opens it, works, closes it. */
public abstract class StationTask extends Task {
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
    private boolean lookedInInventory;
    private int gone;

    protected StationTask(EnderMcp mod, BlockPos given, int radius) {
        super(mod);
        this.given = given;
        this.radius = radius;
    }

    /** The kind of block, for messages, such as "crafting table". */
    protected abstract String stationName();

    protected abstract boolean isStation(BlockState state);

    /** Whether this block really is one, for stations that the block state alone doesn't tell. */
    protected boolean isStationAt(Minecraft mc, BlockPos pos) { return true; }

    /** The side of the block to click, or null for any. */
    protected Direction face(Minecraft mc, BlockPos pos) { return null; }

    /** Opens one that the player carries. Returns false if there is none. */
    protected boolean openCarried(Minecraft mc) { return false; }

    protected abstract boolean accepts(AbstractContainerMenu menu);

    /** Gets ready to click, such as by taking a tool in hand. Returns true when done. */
    protected boolean prepare(Minecraft mc) throws ToolException { return true; }

    /** How long the task may be without a menu, for stations that go from one menu to the next. */
    protected int menuGap() { return 0; }

    /** One tick of work in the open menu. */
    protected abstract String work(Minecraft mc, AbstractContainerMenu menu) throws ToolException;

    @Override public boolean usesScreen(Screen screen) { return screen instanceof AbstractContainerScreen<?> s && accepts(s.getMenu()); }

    @Override
    public final String tick(Minecraft mc) throws ToolException {
        AbstractContainerMenu now = mc.player.containerMenu;
        if (menu != null && now != menu && !(menuGap() > 0 && accepts(now))) {
            if (now == mc.player.inventoryMenu && gone++ < menuGap()) return null;
            throw new ToolException("the " + stationName() + " screen was closed");
        }
        if (accepts(now)) {
            menu = now;
            gone = 0;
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
        if (!lookedInInventory) {
            lookedInInventory = true;
            if (given == null && openCarried(mc)) {
                sinceClick = 0;
                opened = true;
                return;
            }
        }
        if (pos == null && !choose(mc)) return;
        Direction face = face(mc, pos);
        if (approach == null) approach = Approach.block(mod, mc.player, pos, face, Describe.id(mc.level.getBlockState(pos).getBlock()) + " at " + pos.toShortString(), PathOptions.WALK);
        Vec3 point;
        try {
            point = approach.tick(mc);
        } catch (ToolException e) {
            next(mc, e.getMessage());
            return;
        }
        if (point == null) return;
        mod.controls().take();
        if (!prepare(mc) || !Aim.at(mc.player, point) || !Aim.isOn(mc, pos, face)) return;
        // Held items such as a bucket would be used instead of opening the block if the player sneaked. They don't here.
        Aim.use(mc);
        clicks++;
        sinceClick = 0;
        opened = true;
    }

    private boolean choose(Minecraft mc) throws ToolException {
        if (candidates == null) {
            if (given != null) {
                if (!isStation(mc.level.getBlockState(given)) || !isStationAt(mc, given)) throw new ToolException("there is no " + stationName() + " at " + given.toShortString());
                candidates = new ArrayList<>(List.of(given));
            }
            else {
                if (scan == null) scan = new BlockScan(mc.level, mc.player.blockPosition(), radius, 4, this::isStation, p -> isStationAt(mc, p));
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
