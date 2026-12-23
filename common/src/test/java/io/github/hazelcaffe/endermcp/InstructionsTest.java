package io.github.hazelcaffe.endermcp;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InstructionsTest {
    @Test void hintsAreAddedWhileThereIsRoom() {
        assertEquals(Instructions.TEXT, Instructions.with(Map.of()));
        String one = Instructions.with(Map.of("somemod", "Use somemod_x to do x."));
        assertTrue(one.startsWith(Instructions.TEXT) && one.contains("- somemod: Use somemod_x to do x."));
    }

    @Test void neverLongerThanClientsRead() {
        Map<String, String> many = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) many.put("mod" + i, "x".repeat(200));
        String text = Instructions.with(many);
        assertTrue(text.length() <= Instructions.MAX, text.length() + " characters");
        assertTrue(text.contains("mod0, mod1") && text.contains("mod11"));
    }
}
