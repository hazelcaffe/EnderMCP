package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.stacks.AEKey;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Locale;

/** Reads what an ME network holds. */
final class StorageTask extends TerminalTask {
    private final String query;
    private final boolean craftable;
    private final int limit;
    private final int skip;

    StorageTask(EnderMcp mod, BlockPos terminal, String query, boolean craftable, int limit, int skip) {
        super(mod, terminal, false);
        this.query = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        this.craftable = craftable;
        this.limit = limit;
        this.skip = skip;
    }

    @Override public String label() { return "looking into the ME network"; }

    private boolean fits(AEKey key) {
        if (query.isEmpty()) return true;
        String text = (key.getId() + " " + key.getDisplayName().getString()).toLowerCase(Locale.ROOT);
        for (String word : query.split("\\s+")) if (!text.contains(word)) return false;
        return true;
    }

    @Override
    protected String inTerminal(Minecraft mc, MEStorageMenu menu) {
        List<GridInventoryEntry> all = entries(menu, k -> true), found = all.stream().filter(e -> fits(e.getWhat()) && (!craftable || e.isCraftable())).toList();
        JsonArray list = new JsonArray();
        for (GridInventoryEntry e : found.subList(Math.min(skip, found.size()), Math.min(skip + limit, found.size()))) {
            JsonObject o = describe(e.getWhat());
            Json.put(o, "stored", e.getStoredAmount());
            if (e.getWhat().getUnitSymbol() != null) Json.put(o, "unit", amountUnit(e.getWhat()));
            if (e.isCraftable()) Json.put(o, "craftable", true);
            if (e.getRequestableAmount() > 0) Json.put(o, "requestable", e.getRequestableAmount());
            list.add(o);
        }
        result.add("entries", list);
        Json.put(result, "found", found.size());
        if (skip + limit < found.size()) Json.put(result, "next_offset", skip + limit);
        Json.put(result, "kinds_in_network", all.size());
        if (menu.activeCraftingJobs > 0) Json.put(result, "crafting_jobs_running", menu.activeCraftingJobs);
        return "read the network";
    }
}
