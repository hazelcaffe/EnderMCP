package io.github.hazelcaffe.endermcp.adapter.baritone;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters.BuiltInTask;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.AdapterTask;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.task.BaritoneTask;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lets the AI use Baritone the way a player does: with its commands. */
public final class BaritoneAdapter implements EnderMcpAdapter {
    @Override public String modId() { return "baritone"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("Baritone is installed. For big jobs (mining lots, digging tunnels, farming, building schematics, far travel) or when the user names Baritone, use baritone_run.");
        registrar.tool("run")
                .description("""
                        Run a command of the auto-pilot Baritone, without # in front. Best for big or long jobs. It mines straight through terrain to get to things. Commands:
                        - mine 32 iron_ore deepslate_iron_ore: until the inventory holds that many. Without a number it never ends. It knows where hidden ore is; for mining without cheating, add the setting legitMine=true and legitMineYLevel=<height>
                        - goto x y z, goto x z, or goto crafting_table: walk to a place or the nearest block of a kind
                        - tunnel, or tunnel 3 2 100 (height, width, length): dig ahead, where the player looks
                        - sel pos1 x y z, sel pos2 x y z, then sel cleararea, sel fill stone, sel walls stone, sel shell stone, sel replace dirt stone. x y z are world coordinates. Afterwards sel clear, which also removes the outline. cleararea can leave the player in the hole
                        - farm, or farm 20: harvest and replant the ripe crops in range
                        - build file.schem x y z: build a schematic from the folder schematics. litematica 1 builds the first Litematica placement
                        - follow player Name, follow entity cow, pickup: for ever
                        - explore, explore x z: see new land, for ever. surface: go up into the open
                        - wp save user name, wp goal user name then path: waypoints. find diamond_ore: where it has seen a block
                        - help, or help mine: Baritone's own help
                        Commands that go on for ever need seconds, or cancel_task.""")
                .param(Param.string("command", "The command, such as mine 32 iron_ore.").required())
                .param(Param.bool("allow_break", "May break blocks to get somewhere. Default: true for mine, tunnel, sel, farm and build, false for the commands that only walk."))
                .param(Param.bool("allow_place", "May place cheap blocks such as dirt to get somewhere. Default: as allow_break."))
                .param(Param.integer("seconds", "Stop after this time. Without it, the command runs until it is done or cancelled.", 1, 86_400))
                .param(Param.strings("settings", "Baritone settings for this run only, as name=value: " + String.join(", ", BaritoneCommands.SETTINGS.keySet().stream().sorted().toList()) + ".", 20))
                .task(BaritoneAdapter::run);
    }

    private static AdapterTask run(ToolCall call) throws Exception {
        String command = BaritoneCommands.tidy(call.string("command", ""));
        String problem = BaritoneCommands.problem(command);
        if (problem != null) throw new AdapterException(problem);
        checkNames(call.minecraft(), command.split(" "));
        boolean work = BaritoneCommands.isWork(command), dig = call.bool("allow_break", work);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("allowBreak", dig);
        settings.put("allowPlace", call.bool("allow_place", call.has("allow_break") ? dig : work));
        // Emptying a bucket in mid-air is a trick for experts, and a miss is deadly.
        settings.put("allowWaterBucketFall", false);
        for (String s : call.strings("settings")) {
            var e = BaritoneCommands.setting(s);
            if (e == null) throw new AdapterException("'" + s + "' is not a setting that can be changed here. Write name=value, with one of: " + String.join(", ", BaritoneCommands.SETTINGS.keySet().stream().sorted().toList()) + ".");
            settings.put(e.getKey(), e.getValue());
        }
        if (EnderMcp.get().config().fairMining) {
            // Both go by what the game has loaded, seen or not.
            if (command.matches("(?i)(find|goto)\\s.*[a-z].*")) throw new AdapterException("The user's settings ask for fair play, so Baritone may not look up where a block is. Use coordinates, or mine, which then searches by digging.");
            settings.put("legitMine", true);
        }
        return new BuiltInTask(new BaritoneTask(EnderMcp.get(), call.minecraft(), command, settings, call.integer("seconds", 0) * 20));
    }

    /** Baritone's own answers to unknown blocks and files don't help much. */
    private static void checkNames(Minecraft mc, String[] words) throws Exception {
        if (words[0].equalsIgnoreCase("mine")) {
            for (int i = 1; i < words.length; i++)
                if (!words[i].matches("\\d+")) Ids.find(BuiltInRegistries.BLOCK, words[i].replaceFirst("\\[.*", ""), "block");
        }
        if (!words[0].equalsIgnoreCase("build")) return;
        String[] files = mc.gameDirectory.toPath().resolve("schematics").toFile().list((d, n) -> n.matches(".+\\.(schem|schematic|litematic)"));
        List<String> names = files == null ? List.of() : Arrays.stream(files).sorted().toList();
        String wanted = words.length < 2 ? "" : words[1];
        if (names.stream().anyMatch(n -> n.equalsIgnoreCase(wanted) || n.replaceFirst("\\.[^.]+$", "").equalsIgnoreCase(wanted))) return;
        throw new AdapterException("There is no schematic '" + wanted + "'. " + (names.isEmpty() ? "The folder schematics is empty." : "The folder schematics holds: " + String.join(", ", names.subList(0, Math.min(50, names.size()))))
                + (names.stream().anyMatch(n -> n.contains(" ")) ? ". Baritone can't open names with spaces" : ""));
    }
}
