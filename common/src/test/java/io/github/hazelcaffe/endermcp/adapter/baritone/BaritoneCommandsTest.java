package io.github.hazelcaffe.endermcp.adapter.baritone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BaritoneCommandsTest {
    @ParameterizedTest
    @ValueSource(strings = {"mine 32 iron_ore", "GOTO 1 2 3", "sel pos1 1 2 3", "build house.schem 100 64 200", "build my house.schem ~ ~5 ~", "litematica 1", "help", "wp save user home", "tunnel 3 2 100"})
    void usefulCommandsAreAllowed(String command) { assertNull(BaritoneCommands.problem(command)); }

    @ParameterizedTest
    @ValueSource(strings = {"", "set allowBreak true", "allowbreak true", "gc", "saveall", "reloadall", "render", "click", "explorefilter x.json", "damn", "nonsense", "cancel", "forcecancel",
            "build ../../secret.schem", "build C:\\Users\\x.schem", "build /etc/x", "build ~/x.schem", "build sub\\x"})
    void everythingElseIsRefused(String command) { assertNotNull(BaritoneCommands.problem(command)); }

    @Test void chatPrefixesAreRemoved() {
        assertEquals("mine 3 dirt", BaritoneCommands.tidy("  #mine   3 dirt "));
        assertEquals("goto 1 2", BaritoneCommands.tidy(".b goto 1 2"));
        assertNotNull(BaritoneCommands.problem(BaritoneCommands.tidy("# set allowBreak true")));
        assertEquals("build x.schem", BaritoneCommands.tidy("build x.schem"));
    }

    @Test void onlyWorkBreaksBlocksByDefault() {
        assertTrue(BaritoneCommands.isWork("mine dirt"));
        assertTrue(BaritoneCommands.isWork("Sel cleararea"));
        assertFalse(BaritoneCommands.isWork("goto 1 2 3"));
        assertFalse(BaritoneCommands.isWork("follow players"));
    }

    @Test void settingsAreReadByType() {
        assertEquals(Map.entry("legitMine", true), BaritoneCommands.setting("legitmine=true"));
        assertEquals(Map.entry("followRadius", 5), BaritoneCommands.setting("followRadius = 5"));
        assertEquals(Map.entry("followOffsetDistance", 2.5), BaritoneCommands.setting("followOffsetDistance 2.5"));
        for (String bad : new String[]{"legitMine", "legitMine=maybe", "followRadius=x", "chatControl=false", "logger=x", "prefix=!", "antiCheatCompatibility=false", "followOffsetDistance=NaN"})
            assertNull(BaritoneCommands.setting(bad), bad);
    }
}
