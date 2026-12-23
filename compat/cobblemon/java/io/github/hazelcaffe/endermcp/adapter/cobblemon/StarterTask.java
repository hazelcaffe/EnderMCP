package io.github.hazelcaffe.endermcp.adapter.cobblemon;

import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.client.gui.startselection.StarterSelectionScreen;
import com.cobblemon.mod.common.config.starter.RenderableStarterCategory;
import com.cobblemon.mod.common.net.messages.server.SelectStarterPacket;
import com.cobblemon.mod.common.net.messages.server.starter.RequestStarterScreenPacket;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Opens the screen for choosing the first Pokémon, lists it, and takes one if asked. */
final class StarterTask extends Task {
    private static final int MAX_TICKS = 100;

    private final String wanted;
    private final JsonObject result = new JsonObject();
    private int ticks;
    private boolean asked;
    private boolean chosen;

    StarterTask(EnderMcp mod, String wanted) {
        super(mod);
        this.wanted = wanted;
    }

    @Override public String label() { return wanted == null ? "looking at the starter Pokémon" : "choosing " + wanted; }

    @Override public boolean usesScreen(Screen screen) { return screen instanceof StarterSelectionScreen; }

    @Override public JsonObject progress(Minecraft mc) { return result; }

    @Override
    @SuppressWarnings("unchecked")
    public String tick(Minecraft mc) throws ToolException {
        if (++ticks > MAX_TICKS) throw new ToolException(chosen ? "the server did not give the Pokémon" : "the server did not offer any starter Pokémon. The player may have one already");
        if (chosen) return State.party().stream().anyMatch(Objects::nonNull) ? "you have your first Pokémon" : null;
        if (!(mc.screen instanceof StarterSelectionScreen screen)) {
            if (!asked) CobblemonNetwork.sendToServer(new RequestStarterScreenPacket());
            asked = true;
            return null;
        }
        List<RenderableStarterCategory> categories;
        try {
            Field f = StarterSelectionScreen.class.getDeclaredField("categories");
            f.setAccessible(true);
            categories = (List<RenderableStarterCategory>) f.get(screen);
        } catch (ReflectiveOperationException e) {
            throw new ToolException("can't read the starter screen of this version of Cobblemon. Use screenshot and click_at");
        }
        JsonArray all = new JsonArray();
        for (RenderableStarterCategory c : categories) {
            JsonArray names = new JsonArray();
            for (int i = 0; i < c.getPokemon().size(); i++) {
                String name = c.getPokemon().get(i).getSpecies().getResourceIdentifier().getPath();
                names.add(name);
                if (wanted == null || !name.equals(wanted.toLowerCase(Locale.ROOT).replaceAll("^.*:|[ _-]", ""))) continue;
                CobblemonNetwork.sendToServer(new SelectStarterPacket(c.getName(), i));
                screen.onClose();
                chosen = true;
                ticks = 0;
                return null;
            }
            all.add(Json.obj("group", c.getDisplayNameText().getString(), "pokemon", names));
        }
        result.add("starters", all);
        screen.onClose();
        if (wanted != null) throw new ToolException("there is no starter called " + wanted);
        return "these can be chosen. Ask the player which one they want, unless they have said so";
    }
}
