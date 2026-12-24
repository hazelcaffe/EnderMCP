package io.github.hazelcaffe.endermcp.adapter.xaerominimap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ToolBuilder;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointPurpose;
import xaero.hud.minimap.waypoint.set.WaypointSet;
import xaero.hud.minimap.world.MinimapWorld;
import xaero.hud.minimap.world.container.MinimapWorldRootContainer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Lets the AI read, set and remove the waypoints of Xaero's Minimap, which Xaero's World Map shows too. */
public final class XaeroAdapter implements EnderMcpAdapter {
    private static final int MAX_LISTED = 200;
    private static final int MAX_NAME = 50;
    private static final String[] COLORS = Arrays.stream(WaypointColor.values()).map(c -> c.name().toLowerCase(Locale.ROOT)).toArray(String[]::new);

    /** A waypoint and where it is kept. Its coordinates are those of its own dimension. */
    private record Place(Waypoint point, WaypointSet set, MinimapWorld world) {
        ResourceKey<Level> dimension() { return world.getDimId(); }
    }

    @Override public String modId() { return "xaerominimap"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("The player's map: xaerominimap_waypoints finds saved places (go there with goto), xaerominimap_add_waypoint marks a place, xaerominimap_remove_waypoint deletes one.");

        registrar.tool("waypoints")
                .description("List the waypoints that the player has on Xaero's Minimap and World Map, nearest first: places such as Home, and where the player died. Use this when the user names a place. "
                        + "Then walk there with goto: pass x, z, and y if there is one. The coordinates count in the waypoint's own dimension, so the player has to go to that dimension first.")
                .param(Param.string("search", "Only waypoints with this in their name."))
                .param(Param.bool("all_dimensions", "Also list other dimensions of this world. Default true."))
                .readOnly()
                .handler(XaeroAdapter::list);

        position(registrar.tool("add_waypoint")
                .description("Mark a place on the player's minimap and world map with a waypoint. It is saved in the dimension where the player is now. Without coordinates it marks where the player stands.")
                .param(Param.string("name", "What to call it, up to " + MAX_NAME + " characters.").required()), "Leave y out if the height isn't known.")
                .param(Param.string("symbol", "One to three characters shown on the map. Default: the first letter of the name."))
                .param(Param.choice("color", "Default: a random one.", COLORS))
                .handler(XaeroAdapter::add);

        position(registrar.tool("remove_waypoint")
                .description("Delete one waypoint from the player's map. This can't be undone, so only do it when the user asked for it.")
                .param(Param.string("name", "The whole name, as xaerominimap_waypoints lists it.").required()), "Only needed when several waypoints have this name.")
                .handler(XaeroAdapter::remove);
    }

    private static ToolBuilder position(ToolBuilder tool, String note) {
        return tool.param(Param.integer("x", "Block X. " + note, -30_000_000, 30_000_000)).param(Param.integer("y", "Block Y.", -2048, 2048)).param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000));
    }

    // ---- reading ----

    private static MinimapSession session(LocalPlayer p) throws AdapterException {
        MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
        MinimapWorld world = session == null ? null : session.getWorldManager().getAutoWorld();
        if (world == null) throw new AdapterException("Xaero's Minimap hasn't loaded its map of this world yet. Try again in a few seconds.");
        // The map changes a moment after the player does.
        if (world.getDimId() != null && !world.getDimId().equals(p.level().dimension())) throw new AdapterException("Xaero's Minimap is still changing to this dimension. Try again in a few seconds.");
        return session;
    }

    /** The waypoints of the world or server that the player is in, whichever map they have opened by hand. */
    private static List<Place> places(MinimapSession session) {
        List<Place> all = new ArrayList<>();
        MinimapWorld here = session.getWorldManager().getAutoWorld();
        MinimapWorldRootContainer root = here.getContainer().getRoot();
        for (MinimapWorld world : root.getAllWorldsIterable()) {
            // Servers with several worlds behind one address have more than one map for a dimension. Only the current one counts.
            if (world != here && (world.getDimId() == null || world.getDimId().equals(here.getDimId()))) continue;
            for (WaypointSet set : world.getIterableWaypointSets())
                for (Waypoint w : set.getWaypoints()) all.add(new Place(w, set, world));
        }
        return all;
    }

    private static String name(Waypoint w) { return Json.untrusted(w.getLocalizedName()); }

    private static JsonObject describe(LocalPlayer p, MinimapSession session, Place place) {
        Waypoint w = place.point;
        boolean here = place.world == session.getWorldManager().getAutoWorld();
        JsonObject o = Json.obj("name_untrusted", name(w), "x", w.getX(), "y", w.isYIncluded() ? w.getY() : null, "z", w.getZ(),
                "dimension", place.dimension() == null ? "unknown" : place.dimension().location());
        if (here) Json.put(o, "distance", Math.round(Math.hypot(w.getX() + 0.5 - p.getX(), w.getZ() + 0.5 - p.getZ())));
        else {
            double there = session.getDimensionHelper().getDimCoordinateScale(place.world), scale = p.level().dimensionType().coordinateScale();
            if (there != scale) Json.put(o, "same_spot_in_this_dimension", Json.obj("x", (int) Math.floor(w.getX() * there / scale), "z", (int) Math.floor(w.getZ() * there / scale)));
        }
        if (w.getPurpose().isDeath()) Json.put(o, "kind", w.getPurpose() == WaypointPurpose.DEATH ? "last death" : "older death");
        if (w.isTemporary()) Json.put(o, "temporary", true);
        if (w.isDisabled()) Json.put(o, "hidden", true);
        if (place.world.getSetCount() > 1) Json.put(o, "set_untrusted", Json.untrusted(net.minecraft.client.resources.language.I18n.get(place.set.getName())));
        return o;
    }

    private static JsonObject list(ToolCall call) throws AdapterException {
        LocalPlayer p = call.minecraft().player;
        MinimapSession session = session(p);
        MinimapWorld here = session.getWorldManager().getAutoWorld();
        String search = call.string("search", "").strip().toLowerCase(Locale.ROOT);
        List<Place> all = places(session), found = all.stream().filter(a -> call.bool("all_dimensions", true) || a.world == here)
                .filter(a -> name(a.point).toLowerCase(Locale.ROOT).contains(search))
                .sorted(Comparator.comparing((Place a) -> a.world != here).thenComparingDouble(a -> Math.hypot(a.point.getX() - p.getX(), a.point.getZ() - p.getZ()))).toList();
        JsonArray list = new JsonArray();
        for (Place a : found.subList(0, Math.min(MAX_LISTED, found.size()))) list.add(describe(p, session, a));
        JsonObject o = Json.obj("current_dimension", p.level().dimension().location(), "waypoints", list);
        if (found.size() > MAX_LISTED) Json.put(o, "note", (found.size() - MAX_LISTED) + " more are left out. Use search.");
        else if (found.isEmpty()) Json.put(o, "note", all.isEmpty() ? "There are no waypoints in this world. xaerominimap_add_waypoint makes one." : "None of the " + all.size() + " waypoints fit. Leave out search to see them all.");
        return o;
    }

    // ---- changing ----

    private static JsonObject add(ToolCall call) throws AdapterException {
        LocalPlayer p = call.minecraft().player;
        MinimapSession session = session(p);
        String name = Json.untrusted(call.string("name", "")).replace('\n', ' ').strip();
        if (name.isEmpty() || name.length() > MAX_NAME) throw new AdapterException("The name must have 1 to " + MAX_NAME + " characters.");
        if (call.has("x") != call.has("z") || call.has("y") && !call.has("x")) throw new AdapterException("Give x and z, and y if it is known. Or none of them, to mark where the player stands.");
        MinimapWorld world = session.getWorldManager().getAutoWorld();
        for (Place a : places(session)) {
            if (a.world == world && name(a.point).equalsIgnoreCase(name))
                throw new AdapterException("There is already a waypoint of this name at " + a.point.getX() + ", " + a.point.getZ() + ". Take another name, or remove that one first if the user wants it moved.");
        }
        BlockPos feet = p.blockPosition();
        String symbol = Json.untrusted(call.string("symbol", "")).strip();
        if (symbol.isEmpty()) symbol = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
        if (symbol.length() > 3) throw new AdapterException("The symbol can have at most 3 characters.");
        WaypointColor color = call.has("color") ? WaypointColor.valueOf(call.string("color", "").toUpperCase(Locale.ROOT)) : WaypointColor.getRandom();
        Waypoint w = new Waypoint(call.integer("x", feet.getX()), call.integer("y", call.has("x") ? 0 : feet.getY()), call.integer("z", feet.getZ()), name, symbol, color,
                WaypointPurpose.NORMAL, false, !call.has("x") || call.has("y"));
        WaypointSet set = world.getCurrentWaypointSet();
        set.add(w);
        save(session, world);
        return Json.obj("added", describe(p, session, new Place(w, set, world)));
    }

    private static JsonObject remove(ToolCall call) throws AdapterException {
        LocalPlayer p = call.minecraft().player;
        MinimapSession session = session(p);
        String name = Json.untrusted(call.string("name", "")).strip();
        List<Place> all = places(session), named = all.stream().filter(a -> name(a.point).strip().equalsIgnoreCase(name)).toList();
        if (named.isEmpty()) throw new AdapterException("There is no waypoint of exactly this name. xaerominimap_waypoints lists the names.");
        List<Place> found = named.stream().filter(a -> (!call.has("x") || a.point.getX() == call.integer("x", 0)) && (!call.has("z") || a.point.getZ() == call.integer("z", 0))
                && (!call.has("y") || a.point.isYIncluded() && a.point.getY() == call.integer("y", 0))).toList();
        if (found.size() != 1) {
            String where = String.join("; ", named.stream().limit(10).map(a -> a.point.getX() + ", " + (a.point.isYIncluded() ? a.point.getY() : "?") + ", " + a.point.getZ()
                    + (a.dimension() == null ? "" : " in " + a.dimension().location())).toList());
            throw new AdapterException((found.isEmpty() ? "No waypoint of this name is at these coordinates. " : "Several waypoints have this name. Give x, y and z too. ") + "They are at: " + where + ".");
        }
        Place gone = found.getFirst();
        JsonObject removed = describe(p, session, gone);
        gone.set.remove(gone.point);
        save(session, gone.world);
        return Json.obj("removed", removed);
    }

    private static void save(MinimapSession session, MinimapWorld world) throws AdapterException {
        try {
            session.getWorldManagerIO().saveWorld(world);
        } catch (IOException e) {
            EnderMcp.LOG.error("Xaero's Minimap could not save its waypoints", e);
            throw new AdapterException("The map shows the change, but it could not be saved to disk, so it will be lost when the game closes. Tell the user.");
        }
    }
}
