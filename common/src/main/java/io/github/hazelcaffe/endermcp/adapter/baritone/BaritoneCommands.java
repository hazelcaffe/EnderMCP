package io.github.hazelcaffe.endermcp.adapter.baritone;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Which of Baritone's commands and settings the AI may use. Everything that isn't listed is refused. */
final class BaritoneCommands {
    /** Commands that change the world, so breaking and placing blocks is part of them. */
    private static final Set<String> WORK = Set.of("mine", "build", "litematica", "schematica", "tunnel", "farm", "sel", "selection", "s");
    /** Commands that walk. Without permission they leave the world as it is. */
    private static final Set<String> WALK = Set.of("goto", "path", "follow", "explore", "come", "surface", "top", "thisway", "forward", "axis", "highway", "invert",
            "pickup", "elytra", "goal", "blacklist");
    /** Commands that only answer. */
    private static final Set<String> ASK = Set.of("help", "?", "find", "eta", "proc", "version", "wp", "waypoint", "waypoints");

    enum Type { BOOLEAN, INTEGER, NUMBER }

    /** Settings that change how Baritone works, but not what a player can't do or what it writes to disk. */
    static final Map<String, Type> SETTINGS = Map.ofEntries(
            Map.entry("allowBreak", Type.BOOLEAN), Map.entry("allowPlace", Type.BOOLEAN), Map.entry("allowSprint", Type.BOOLEAN), Map.entry("allowParkour", Type.BOOLEAN),
            Map.entry("allowParkourPlace", Type.BOOLEAN), Map.entry("allowInventory", Type.BOOLEAN), Map.entry("allowDownward", Type.BOOLEAN),
            Map.entry("legitMine", Type.BOOLEAN), Map.entry("legitMineYLevel", Type.INTEGER), Map.entry("mineScanDroppedItems", Type.BOOLEAN), Map.entry("minYLevelWhileMining", Type.INTEGER), Map.entry("maxYLevelWhileMining", Type.INTEGER),
            Map.entry("avoidance", Type.BOOLEAN), Map.entry("mobAvoidanceRadius", Type.INTEGER), Map.entry("backfill", Type.BOOLEAN), Map.entry("replantCrops", Type.BOOLEAN),
            Map.entry("farmWaitForGrowth", Type.BOOLEAN), Map.entry("followRadius", Type.INTEGER), Map.entry("followOffsetDistance", Type.NUMBER), Map.entry("maxFallHeightNoWater", Type.INTEGER),
            Map.entry("buildInLayers", Type.BOOLEAN), Map.entry("layerOrder", Type.BOOLEAN), Map.entry("layerHeight", Type.INTEGER), Map.entry("startAtLayer", Type.INTEGER),
            Map.entry("buildOnlySelection", Type.BOOLEAN), Map.entry("buildIgnoreExisting", Type.BOOLEAN), Map.entry("mapArtMode", Type.BOOLEAN), Map.entry("goalBreakFromAbove", Type.BOOLEAN),
            Map.entry("exploreForBlocks", Type.BOOLEAN), Map.entry("axisHeight", Type.INTEGER));

    private BaritoneCommands() {}

    /** Whether the command breaks and places blocks unless it is told not to. */
    static boolean isWork(String command) { return WORK.contains(name(command)); }

    private static String name(String command) { return command.split("\\s+", 2)[0].toLowerCase(Locale.ROOT); }

    /** Removes the chat prefix and spare spaces. */
    static String tidy(String command) { return command.strip().replaceFirst("^[#.]\\s*(b(aritone)?\\s+)?", "").replaceAll("\\s+", " "); }

    /** Returns why a command is refused, or null if it may run. */
    static String problem(String command) {
        if (command.isEmpty()) return "Say which command to run, such as mine 32 iron_ore.";
        String name = name(command);
        if (List.of("stop", "cancel", "c", "forcecancel", "pause", "p", "resume", "r", "unpause").contains(name)) return "To stop Baritone, use cancel_task.";
        if (SETTINGS.keySet().stream().anyMatch(name::equalsIgnoreCase) || name.equals("set")) return "Settings go into the parameter settings, such as [\"legitMine=true\"].";
        if (!WORK.contains(name) && !WALK.contains(name) && !ASK.contains(name))
            return "'" + name + "' is not a Baritone command that EnderMCP allows. Allowed: goto, mine, farm, build, litematica, tunnel, sel, explore, follow, pickup, come, surface, thisway, path, goal, axis, invert, find, wp, eta, proc, help.";
        // Schematics come from Baritone's own folder and nowhere else.
        if (name.equals("build") && command.matches(".*(\\.\\.|[\\\\:/]).*")) return "build only takes the name of a file in the folder schematics, such as build house.schem 100 64 200.";
        return null;
    }

    /** Reads "name=value". Returns null if it isn't an allowed setting with a fitting value. */
    static Map.Entry<String, Object> setting(String text) {
        String[] p = text.split("[=\\s]+", 2);
        if (p.length < 2) return null;
        for (var e : SETTINGS.entrySet()) {
            if (!e.getKey().equalsIgnoreCase(p[0].strip())) continue;
            String v = p[1].strip().toLowerCase(Locale.ROOT);
            try {
                return switch (e.getValue()) {
                    case BOOLEAN -> v.equals("true") || v.equals("false") ? Map.entry(e.getKey(), v.equals("true")) : null;
                    case INTEGER -> Map.entry(e.getKey(), Integer.parseInt(v));
                    case NUMBER -> Double.isFinite(Double.parseDouble(v)) ? Map.entry(e.getKey(), Double.parseDouble(v)) : null;
                };
            } catch (NumberFormatException x) {
                return null;
            }
        }
        return null;
    }
}
