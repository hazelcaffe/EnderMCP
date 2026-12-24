package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.core.definitions.AEItems;
import appeng.core.network.serverbound.HotkeyPacket;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import appeng.parts.encoding.PatternEncodingTerminalPart;
import appeng.parts.reporting.AbstractTerminalPart;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.task.StationTask;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Work in an ME terminal: the open one, a wireless one from the inventory, or one nearby. */
abstract class TerminalTask extends StationTask {
    static final int RADIUS = 32;
    /** A terminal gets its contents a moment after it opens. */
    private static final int LOAD_TICKS = 10;

    private final boolean patterns;
    private int opened;
    /** What the AI gets to know, filled in while working. */
    protected final JsonObject result = new JsonObject();

    /** @param patterns whether it must be a terminal that can encode patterns */
    TerminalTask(EnderMcp mod, BlockPos given, boolean patterns) {
        super(mod, given, RADIUS);
        this.patterns = patterns;
    }

    @Override protected String stationName() { return patterns ? "ME pattern encoding terminal" : "ME terminal"; }

    @Override protected boolean isStation(BlockState state) { return state.hasBlockEntity() && Describe.id(state.getBlock()).equals("ae2:cable_bus"); }

    @Override protected boolean isStationAt(Minecraft mc, BlockPos pos) { return face(mc, pos) != null; }

    @Override
    protected Direction face(Minecraft mc, BlockPos pos) {
        if (!(mc.level.getBlockEntity(pos) instanceof IPartHost host)) return null;
        Direction found = null;
        for (Direction d : Direction.values()) {
            IPart part = host.getPart(d);
            if (!(patterns ? part instanceof PatternEncodingTerminalPart : part instanceof AbstractTerminalPart)) continue;
            found = d;
            if (((AbstractTerminalPart) part).isActive()) return d;
        }
        return found;
    }

    /** With a network tool or wrench in the hand, a click would use that instead of opening the terminal. */
    @Override
    protected boolean prepare(Minecraft mc) {
        var inventory = mc.player.getInventory();
        if (isHarmless(mc.player.getMainHandItem())) return true;
        for (int i = 0; i < 9; i++) if (isHarmless(inventory.getItem(i))) {
            inventory.selected = i;
            return false;
        }
        return true;
    }

    private static boolean isHarmless(ItemStack s) { return s.isEmpty() || s.getItem() instanceof BlockItem || Describe.id(s.getItem()).startsWith("minecraft:"); }

    /** AE2 has a key for this, which works from any slot. */
    @Override
    protected boolean openCarried(Minecraft mc) {
        if (patterns || Items.count(mc.player.getInventory(), s -> AEItems.WIRELESS_TERMINAL.is(s) || AEItems.WIRELESS_CRAFTING_TERMINAL.is(s)) == 0) return false;
        PacketDistributor.sendToServer(new HotkeyPacket("wireless_terminal"));
        return true;
    }

    @Override protected int menuGap() { return 40; }

    @Override protected boolean accepts(AbstractContainerMenu menu) { return isTerminal(menu); }

    protected final boolean isTerminal(AbstractContainerMenu menu) {
        return patterns ? menu instanceof appeng.menu.me.items.PatternEncodingTermMenu : menu instanceof MEStorageMenu;
    }

    @Override
    protected String work(Minecraft mc, AbstractContainerMenu menu) throws ToolException {
        if (!(menu instanceof MEStorageMenu terminal)) return null;
        if (++opened < LOAD_TICKS || terminal.getClientRepo() == null) return null;
        //#if MC >= 1.21
        boolean connected = terminal.getLinkStatus().connected();
        //#else
        //$$ boolean connected = terminal.isPowered();
        //#endif
        if (!connected) {
            if (opened < LOAD_TICKS * 3) return null;
            //#if MC >= 1.21
            var why = terminal.getLinkStatus().statusDescription();
            //#else
            //$$ net.minecraft.network.chat.Component why = null;
            //#endif
            throw new ToolException("the terminal has no connection to an ME network" + (why == null ? "" : ": " + why.getString()) + ". ae2_network shows what is wrong");
        }
        return inTerminal(mc, terminal);
    }

    /** One tick of work once the terminal shows the network's contents. */
    protected abstract String inTerminal(Minecraft mc, MEStorageMenu menu) throws ToolException;

    @Override public JsonObject progress(Minecraft mc) { return result; }

    // ---- entries ----

    static List<GridInventoryEntry> entries(MEStorageMenu menu, Predicate<AEKey> match) {
        return menu.getClientRepo().getAllEntries().stream().filter(e -> e.getWhat() != null && match.test(e.getWhat()))
                .sorted(Comparator.comparingLong(GridInventoryEntry::getStoredAmount).reversed()).toList();
    }

    static long stored(MEStorageMenu menu, Predicate<AEKey> match) { return entries(menu, match).stream().mapToLong(GridInventoryEntry::getStoredAmount).sum(); }

    /** An item, fluid or anything else that a network can hold. */
    static JsonObject describe(AEKey key) {
        JsonObject o = Json.obj("id", key.getId());
        if (!(key instanceof AEItemKey item)) Json.put(o, "kind", key.getType().getId());
        else Describe.stack(item.toStack()).entrySet().stream().filter(e -> !e.getKey().equals("item") && !e.getKey().equals("count")).forEach(e -> o.add(e.getKey(), e.getValue()));
        String name = key.getDisplayName().getString();
        if (!o.has("name_untrusted")) Json.put(o, "name", Json.untrusted(name));
        return o;
    }

    static JsonObject amount(AEKey key, long amount) {
        JsonObject o = Json.obj("id", key.getId(), "amount", amount);
        if (key.getUnitSymbol() != null) Json.put(o, "unit", amountUnit(key));
        return o;
    }

    /** Fluids are counted in thousandths of a bucket. */
    static String amountUnit(AEKey key) { return key.getAmountPerUnit() == 1000 ? "mB, 1000 per " + key.getUnitSymbol() : key.getAmountPerUnit() + " per " + key.getUnitSymbol(); }
}
