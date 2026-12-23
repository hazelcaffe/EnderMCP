package io.github.hazelcaffe.endermcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Screens;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;
import io.github.hazelcaffe.endermcp.task.PlayerControl;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.Tool;
import io.github.hazelcaffe.endermcp.tool.Tool.Access;
import io.github.hazelcaffe.endermcp.tool.ToolContext;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;

final class StatusTools {
    private StatusTools() {}

    static void register(ToolRegistry tools) {
        tools.add(new Tool("get_status", "Status",
                "Get the player's position, health, food, game mode, held item, open screen, running task, dimension, biome, time and weather. "
                        + "Also says whether AI control is allowed right now. Call this first.",
                Schema.object(), Access.LOOKUP, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> status(mc, ctx)))));
        tools.add(new Tool("get_inventory", "Inventory",
                "List the items the player carries. Slots: 0-8 hotbar, 9-35 main inventory, 36-39 armor (boots to helmet), 40 offhand. Empty slots are left out. An open screen has its own slot numbers, which read_screen tells.",
                Schema.object(), Access.SEE, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> inventory(mc.player)))));
    }

    private static JsonObject status(Minecraft mc, ToolContext ctx) {
        JsonObject o = new JsonObject();
        String problem = ctx.mod().gate().actionProblem(mc);
        Json.put(o, "ai_control", problem == null ? "on" : "off");
        Json.put(o, "ai_control_reason", problem);
        // On a server the player hasn't allowed, say nothing about the world.
        if (ctx.mod().gate().worldProblem(mc) != null) {
            Json.put(o, "in_world", mc.level != null);
            if (mc.level == null && mc.screen != null) Json.put(o, "open_screen", Screens.name(mc.screen));
            return o;
        }
        LocalPlayer p = mc.player;
        BlockPos pos = p.blockPosition();
        var level = mc.level;
        Json.put(o, "world", mc.hasSingleplayerServer() ? "singleplayer" : "multiplayer");
        if (mc.isPaused()) Json.put(o, "game_paused", "The open screen pauses the game, so nothing moves. Call close_screen to continue.");
        Json.put(o, "position", Json.obj("x", p.getX(), "y", p.getY(), "z", p.getZ(), "block", pos));
        Json.put(o, "facing", Json.obj("direction", p.getDirection().getName(), "yaw", net.minecraft.util.Mth.wrapDegrees(p.getYRot()), "pitch", p.getXRot()));
        Json.put(o, "dimension", level.dimension().location().toString());
        Json.put(o, "biome", level.getBiome(pos).unwrapKey().map(k -> k.location().toString()).orElse("unknown"));
        Json.put(o, "game_mode", mc.gameMode.getPlayerMode().getName());
        Json.put(o, "health", p.getHealth() + "/" + p.getMaxHealth());
        Json.put(o, "food", p.getFoodData().getFoodLevel() + "/20");
        if (p.getAirSupply() < p.getMaxAirSupply()) Json.put(o, "air", p.getAirSupply() + "/" + p.getMaxAirSupply());
        Json.put(o, "xp_level", p.experienceLevel);
        if (!p.getActiveEffects().isEmpty()) {
            JsonArray effects = new JsonArray();
            for (var e : p.getActiveEffects()) {
                String id = BuiltInRegistries.MOB_EFFECT.getKey(e.getEffect().value()).toString();
                effects.add(id + " " + (e.getAmplifier() + 1) + (e.isInfiniteDuration() ? "" : " (" + e.getDuration() / 20 + " s)"));
            }
            o.add("effects", effects);
        }
        if (p.isDeadOrDying()) Json.put(o, "dead", "Use click_button on the Respawn button of the death screen.");
        if (p.isSleeping()) Json.put(o, "sleeping", true);
        if (p.isPassenger()) Json.put(o, "riding", Describe.id(p.getVehicle()));
        if (p.isInWater()) Json.put(o, "in_water", true);
        Json.put(o, "danger", PlayerControl.danger(mc));
        ItemStack held = p.getMainHandItem();
        if (!held.isEmpty()) o.add("held", Describe.stack(held));
        long day = level.getDayTime();
        long t = day % 24000;
        Json.put(o, "time", Json.obj("day", day / 24000, "ticks", t, "phase", t < 12000 ? "day" : t < 13000 ? "sunset" : t < 23000 ? "night" : "sunrise"));
        Json.put(o, "weather", level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear");
        Json.put(o, "light", Json.obj("block", level.getBrightness(LightLayer.BLOCK, pos), "sky", level.getBrightness(LightLayer.SKY, pos)));
        if (mc.screen != null) Json.put(o, "open_screen", Screens.name(mc.screen));
        Json.put(o, "task", ctx.mod().currentTaskLabel());
        return o;
    }

    private static JsonObject inventory(LocalPlayer p) {
        Inventory inv = p.getInventory();
        JsonArray slots = new JsonArray();
        int free = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                if (i < Inventory.INVENTORY_SIZE) free++;
                continue;
            }
            JsonObject s = Json.obj("slot", i, "worn", i < Inventory.INVENTORY_SIZE ? null : i == Inventory.SLOT_OFFHAND ? "offhand" : i < 40 ? new String[]{"feet", "legs", "chest", "head"}[i - 36] : "other");
            Describe.stack(stack).entrySet().forEach(e -> s.add(e.getKey(), e.getValue()));
            slots.add(s);
        }
        return Json.obj("slots", slots, "free_slots", free, "selected_hotbar_slot", inv.selected);
    }
}
