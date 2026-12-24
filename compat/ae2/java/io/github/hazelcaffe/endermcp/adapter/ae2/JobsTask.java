package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.stacks.AEKey;
import appeng.client.gui.me.crafting.CraftingCPUScreen;
import appeng.core.network.serverbound.SwitchGuisPacket;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.crafting.CraftingStatus;
import appeng.menu.me.crafting.CraftingStatusEntry;
import appeng.menu.me.crafting.CraftingStatusMenu;
import appeng.menu.me.crafting.CraftingStatusMenu.CraftingCpuListEntry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.Ids.Matcher;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** Lists the crafting CPUs and what they work on, and can cancel a job. */
final class JobsTask extends TerminalTask {
    private static final int LIST_TICKS = 25;
    private static final int DETAIL_TICKS = 8;
    private static final int MAX_DETAILS = 5;
    private static final int MAX_STEPS = 30;

    private final Matcher<AEKey> cancel;
    private boolean asked;
    private int ticks;
    private List<CraftingCpuListEntry> cpus;
    private final Deque<CraftingCpuListEntry> busy = new ArrayDeque<>();
    private CraftingCpuListEntry looking;
    private int cancelled;

    JobsTask(EnderMcp mod, BlockPos terminal, Matcher<AEKey> cancel) {
        super(mod, terminal, false);
        this.cancel = cancel;
    }

    @Override public String label() { return cancel == null ? "looking at the crafting jobs" : "cancelling the crafting of " + cancel.label(); }

    @Override protected boolean accepts(AbstractContainerMenu menu) { return isTerminal(menu) || asked && menu instanceof CraftingStatusMenu; }

    @Override
    protected String inTerminal(Minecraft mc, MEStorageMenu menu) {
        if (!asked) PacketDistributor.sendToServer(SwitchGuisPacket.openSubMenu(CraftingStatusMenu.TYPE));
        asked = true;
        return null;
    }

    @Override
    protected String work(Minecraft mc, AbstractContainerMenu menu) throws ToolException {
        if (!(menu instanceof CraftingStatusMenu status)) return super.work(mc, menu);
        ticks++;
        if (cpus == null) {
            if (status.cpuList.cpus().isEmpty() && ticks < LIST_TICKS || ticks < 5) return null;
            cpus = status.cpuList.cpus();
            JsonArray list = new JsonArray();
            for (CraftingCpuListEntry c : cpus) {
                JsonObject o = Json.obj("cpu", c.serial(), "name_untrusted", c.name() == null ? null : Json.untrusted(c.name().getString()), "bytes", c.storage(), "co_processors", c.coProcessors());
                if (c.currentJob() == null) Json.put(o, "idle", true);
                else {
                    o.add("crafting", amount(c.currentJob().what(), c.currentJob().amount()));
                    Json.put(o, "percent", Math.round(c.progress() * 100));
                    Json.put(o, "running_seconds", c.elapsedTimeNanos() / 1_000_000_000L);
                    if (cancel == null ? busy.size() < MAX_DETAILS : cancel.test(c.currentJob().what())) busy.add(c);
                }
                list.add(o);
            }
            result.add("cpus", list);
            if (list.isEmpty()) return "the network has no crafting CPU";
            if (cancel != null && busy.isEmpty()) throw new ToolException("no CPU is crafting " + cancel.label());
        }
        if (looking == null) {
            if (busy.isEmpty()) {
                if (cancel == null) return "read the crafting jobs";
                Json.put(result, "cancelled", cancelled);
                return "cancelled " + cancelled + (cancelled == 1 ? " job" : " jobs") + ". Unused ingredients are back in the network";
            }
            looking = busy.poll();
            status.selectCpu(looking.serial());
            ticks = 0;
            return null;
        }
        if (ticks < DETAIL_TICKS) return null;
        if (cancel != null) {
            status.cancelCrafting();
            cancelled++;
        } else details(mc);
        looking = null;
        return null;
    }

    private void details(Minecraft mc) {
        CraftingStatus s = mc.screen instanceof CraftingCPUScreen<?> screen ? Hidden.read(CraftingCPUScreen.class, "status", screen, CraftingStatus.class) : null;
        if (s == null) return;
        JsonArray steps = new JsonArray();
        for (CraftingStatusEntry e : s.getEntries()) {
            if (steps.size() >= MAX_STEPS) break;
            if (e.getWhat() == null || e.getActiveAmount() + e.getPendingAmount() + e.getStoredAmount() == 0) continue;
            JsonObject o = Json.obj("id", e.getWhat().getId());
            if (e.getActiveAmount() > 0) Json.put(o, "being_made", e.getActiveAmount());
            if (e.getPendingAmount() > 0) Json.put(o, "waiting", e.getPendingAmount());
            if (e.getStoredAmount() > 0) Json.put(o, "ready", e.getStoredAmount());
            steps.add(o);
        }
        for (var e : result.getAsJsonArray("cpus")) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("cpu").getAsInt() != looking.serial()) continue;
            o.add("steps", steps);
            //#if MC >= 1.21
            if (s.isSuspended()) Json.put(o, "suspended", true);
            //#endif
        }
    }
}
