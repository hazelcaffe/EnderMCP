package io.github.hazelcaffe.endermcp.config;

import io.github.hazelcaffe.endermcp.safety.CommandAllowlist;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigTest {
    @TempDir Path dir;

    @Test void writesDefaultsOnce() throws Exception {
        Path file = dir.resolve("endermcp/config.json");
        Config config = Config.load(file);
        assertEquals(25599, config.port);
        assertTrue(config.multiplayerServers.isEmpty());
        assertTrue(Files.readString(file).contains("time set day|noon|night|midnight"));
        assertEquals(config.commandAllowlist, Config.load(file).commandAllowlist);
    }

    @Test void missingAndNullListsAllowNothingExtra() throws Exception {
        Path file = dir.resolve("config.json");
        Files.writeString(file, "{\"commandAllowlist\":null,\"multiplayerServers\":null,\"approvalTimeoutSeconds\":99999,\"port\":-5}");
        Config config = Config.load(file);
        assertTrue(config.commandAllowlist.isEmpty());
        assertTrue(config.multiplayerServers.isEmpty());
        assertEquals(300, config.approvalTimeoutSeconds);
        assertEquals(25599, config.port);
        Files.writeString(file, "{\"port\":1234}");
        assertEquals(CommandAllowlist.DEFAULTS, Config.load(file).commandAllowlist);
    }

    @Test void brokenFileIsReportedAndKept() throws Exception {
        Path file = dir.resolve("config.json");
        Files.writeString(file, "{ port: ");
        assertThrows(IOException.class, () -> Config.load(file));
        assertEquals("{ port: ", Files.readString(file));
    }
}
