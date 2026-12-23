package io.github.hazelcaffe.endermcp.safety;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommandAllowlistTest {
    private final CommandAllowlist defaults = new CommandAllowlist(CommandAllowlist.DEFAULTS);

    @ParameterizedTest
    @ValueSource(strings = {"time set day", "/time set day", "  /time set night ", "weather clear", "seed", "list", "help", "help time",
            "locate structure minecraft:village_plains", "locate biome #minecraft:is_forest", "time query daytime", "difficulty"})
    void allowsHarmlessCommands(String command) {
        assertTrue(defaults.allows(CommandAllowlist.normalize(command)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "execute run time set day", "execute as @a run seed", "minecraft:execute run seed", "return run seed",
            "op Steve", "give @s diamond", "time add 5000", "time set 0", "time set day extra", "time", "timeset day",
            "time  set day", "TIME SET DAY", "Time set day", "minecraft:time set day", "weather clear 5", "difficulty peaceful",
            "seed run op Steve", "help a b", "list uuids", "function a:b", "locate structure", "locate structure a b",
            "gamemode creative", "stop", "kill", "tp 0 0 0", "say hi", "trigger x", "*", "**", "time set *"})
    void everythingElseNeedsApproval(String command) {
        assertFalse(defaults.allows(CommandAllowlist.normalize(command)), command);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "/", "//time set day", "/ time set day", "time set day\nop Steve", "time set day\rop Steve",
            "time\tset day", "time set day\0", "time\u00A0set day", "time set\u200B day", "time set day\u2028op x", "\u202Etime set day", "time set day\uF801", "time set \uDB80\uDC01day",
            "\u00A7ktime set day"})
    void refusesTextThatCouldMislead(String command) {
        assertThrows(IllegalArgumentException.class, () -> CommandAllowlist.normalize(command));
    }

    @Test void refusesOverlongCommands() {
        assertThrows(IllegalArgumentException.class, () -> CommandAllowlist.normalize("say " + "a".repeat(300)));
    }

    @Test void customPatterns() {
        CommandAllowlist list = new CommandAllowlist(List.of("/tp @s * * *", "say **", "gamemode survival|creative"));
        assertTrue(list.allows("tp @s 1 2 3"));
        assertFalse(list.allows("tp @s 1 2"));
        assertFalse(list.allows("tp @a 1 2 3"));
        assertTrue(list.allows("say hello there"));
        assertFalse(list.allows("say"));
        assertTrue(list.allows("gamemode creative"));
        assertFalse(list.allows("gamemode survival|creative"));
        assertFalse(list.allows("time set day"), "a custom list replaces the defaults");
    }

    @Test void wildcardsAtTheStartAreIgnored() {
        CommandAllowlist list = new CommandAllowlist(java.util.Arrays.asList("*", "**", "* *", "", null, "/"));
        assertFalse(list.allows("op Steve"));
        assertFalse(list.allows("seed"));
    }
}
