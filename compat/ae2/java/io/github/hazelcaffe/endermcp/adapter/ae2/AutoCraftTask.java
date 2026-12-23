package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.networking.crafting.CraftingSubmitErrorCode;
import appeng.api.stacks.AEKey;
import appeng.helpers.InventoryAction;
import appeng.core.network.serverbound.SwitchGuisPacket;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.crafting.CraftAmountMenu;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.crafting.CraftingPlanSummary;
import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import appeng.menu.me.crafting.CraftingStatusMenu;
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

import java.util.List;

/** Orders something from an ME network, as a player does: pick it, say how many, look at the plan, start, watch. */
final class AutoCraftTask extends TerminalTask {
    private static final int PLAN_TICKS = 20 * 120;
    private static final int SUBMIT_TICKS = 60;

    private enum Stage { PICK, AMOUNT, PLAN, START, WATCH, DONE }

    private final Matcher<AEKey> match;
    private final int count;
    private final boolean start;
    private final boolean wait;
    private Stage stage = Stage.PICK;
    private AEKey key;
    private int ticks;
    private boolean seenRunning;

    AutoCraftTask(EnderMcp mod, BlockPos terminal, Matcher<AEKey> match, int count, boolean start, boolean wait) {
        super(mod, terminal, false);
        this.match = match;
        this.count = count;
        this.start = start;
        this.wait = wait;
    }

    @Override public String label() { return "crafting " + count + " " + match.label() + " in the ME network"; }

    @Override
    protected boolean accepts(AbstractContainerMenu menu) {
        return isTerminal(menu) || stage != Stage.PICK && (menu instanceof CraftAmountMenu || menu instanceof CraftConfirmMenu || menu instanceof CraftingStatusMenu);
    }

    private void go(Stage next) {
        stage = next;
        ticks = 0;
    }

    @Override
    protected String work(Minecraft mc, AbstractContainerMenu menu) throws ToolException {
        ticks++;
        switch (stage) {
            case PICK -> { return super.work(mc, menu); }
            case AMOUNT -> {
                if (menu instanceof CraftAmountMenu amount && amount.getWhatToCraft() != null) {
                    amount.confirm(count, false, false);
                    go(Stage.PLAN);
                } else if (ticks > SUBMIT_TICKS) throw new ToolException("the network did not ask how many to craft");
            }
            case PLAN -> {
                if (menu instanceof CraftConfirmMenu confirm && confirm.getPlan() != null) return plan(confirm);
                if (ticks > PLAN_TICKS) throw new ToolException("the network is still working out how to craft this. Ask for fewer");
            }
            case START -> {
                if (menu instanceof CraftConfirmMenu confirm) {
                    var error = confirm.submitError.result();
                    if (error != null && !error.successful()) throw new ToolException("the network did not start the job: " + explain(error.errorCode()));
                    if (ticks > SUBMIT_TICKS) throw new ToolException("the network did not start the job");
                } else if (isTerminal(menu)) {
                    Json.put(result, "started", true);
                    if (!wait) return "started the job. ae2_crafting shows how far it is";
                    PacketDistributor.sendToServer(SwitchGuisPacket.openSubMenu(CraftingStatusMenu.TYPE));
                    go(Stage.WATCH);
                }
            }
            case WATCH -> {
                if (menu instanceof CraftingStatusMenu status) return watch(status);
                if (ticks > SUBMIT_TICKS) return "started the job. ae2_crafting shows how far it is";
            }
            case DONE -> { }
        }
        return null;
    }

    @Override
    protected String inTerminal(Minecraft mc, MEStorageMenu menu) throws ToolException {
        List<GridInventoryEntry> all = entries(menu, match), craftable = all.stream().filter(GridInventoryEntry::isCraftable).toList();
        if (craftable.isEmpty())
            throw new ToolException("the network has no pattern for " + match.label() + ". Make one with ae2_encode_pattern and put it into a pattern provider"
                    + (all.isEmpty() ? "" : ". It holds " + all.stream().mapToLong(GridInventoryEntry::getStoredAmount).sum()));
        key = craftable.getFirst().getWhat();
        menu.handleInteraction(craftable.getFirst().getSerial(), InventoryAction.AUTO_CRAFT);
        go(Stage.AMOUNT);
        return null;
    }

    private String plan(CraftConfirmMenu menu) throws ToolException {
        CraftingPlanSummary plan = menu.getPlan();
        JsonArray missing = new JsonArray(), uses = new JsonArray(), makes = new JsonArray();
        for (CraftingPlanSummaryEntry e : plan.getEntries()) {
            if (e.getMissingAmount() > 0) missing.add(amount(e.getWhat(), e.getMissingAmount()));
            if (e.getStoredAmount() > 0) uses.add(amount(e.getWhat(), e.getStoredAmount()));
            if (e.getCraftAmount() > 0) makes.add(amount(e.getWhat(), e.getCraftAmount()));
        }
        JsonObject o = Json.obj("bytes", plan.getUsedBytes(), "uses", uses, "crafts", makes);
        if (!missing.isEmpty()) o.add("missing", missing);
        result.add("plan", o);
        if (plan.isSimulation()) throw new ToolException("the network lacks what is listed under plan.missing. Get it, store it with ae2_put and try again");
        if (!start) return "made a plan, and started nothing";
        // The menu needs a moment to say whether a free CPU is large enough.
        if (menu.hasNoCPU()) {
            if (ticks < 40) return null;
            throw new ToolException("no crafting CPU is free and large enough. The job needs " + plan.getUsedBytes() + " bytes. ae2_crafting lists the CPUs");
        }
        menu.startJob();
        go(Stage.START);
        return null;
    }

    private static String explain(CraftingSubmitErrorCode code) {
        if (code == null) return "it gives no reason";
        return switch (code) {
            case INCOMPLETE_PLAN -> "the plan is not complete";
            case NO_CPU_FOUND -> "the network has no crafting CPU. Build one from crafting storage";
            case NO_SUITABLE_CPU_FOUND -> "no crafting CPU is free and large enough";
            case CPU_BUSY -> "the crafting CPU is busy";
            case CPU_OFFLINE -> "the crafting CPU has no power or channel";
            case CPU_TOO_SMALL -> "the crafting CPU is too small";
            case MISSING_INGREDIENT -> "an ingredient has been used up in the meantime";
        };
    }

    private String watch(CraftingStatusMenu menu) {
        var job = menu.cpuList.cpus().stream().filter(c -> c.currentJob() != null && c.currentJob().what().equals(key)).findFirst();
        if (job.isPresent()) {
            seenRunning = true;
            Json.put(result, "percent", Math.round(job.get().progress() * 100));
            return null;
        }
        // Small jobs can be done before the list arrives.
        if (!seenRunning && (menu.cpuList.cpus().isEmpty() || ticks < 40)) return null;
        Json.put(result, "percent", 100);
        return "crafted " + count + " " + match.label() + ". It is in the network";
    }
}
