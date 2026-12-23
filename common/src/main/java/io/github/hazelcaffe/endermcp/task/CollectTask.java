package io.github.hazelcaffe.endermcp.task;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Collector;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.function.Predicate;

/** Picks up dropped items around the place where it started. */
public final class CollectTask extends Task {
    private final String what;
    private final Map<Item, Integer> before;
    private final Collector collector;

    public CollectTask(EnderMcp mod, Minecraft mc, String what, Predicate<ItemStack> items, int radius, PathOptions options) throws ToolException {
        super(mod);
        this.what = what;
        this.before = Items.totals(mc.player.getInventory());
        BlockPos center = mc.player.blockPosition();
        collector = new Collector(mod, e -> items.test(e.getItem()) && e.blockPosition().closerThan(center, radius), options);
        if (!collector.hasWork(mc) && !collector.ranOutOfRoom())
            throw new ToolException("There are no dropped items (" + what + ") within " + radius + " blocks. Use get_entities with category item to look further.");
    }

    @Override public String label() { return "collecting " + what; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (!collector.tick(mc)) return null;
        if (collector.ranOutOfRoom()) throw new ToolException("inventory full");
        if (collector.unreachable() > 0) {
            String left = collector.unreachable() + " item stacks could not be reached";
            if (Items.gained(before, mc.player.getInventory()).isEmpty()) throw new ToolException(left);
            return "collected what could be reached. " + left;
        }
        return "collected everything";
    }

    @Override
    public JsonObject progress(Minecraft mc) { return Json.obj("collected", gained(before, mc)); }

    static JsonObject gained(Map<Item, Integer> before, Minecraft mc) {
        return new Gson().toJsonTree(Items.gained(before, mc.player.getInventory())).getAsJsonObject();
    }
}
