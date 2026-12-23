package io.github.hazelcaffe.endermcp.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.hazelcaffe.endermcp.safety.CommandAllowlist;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings from {@code config/endermcp/config.json}. They are read at startup and again whenever a world is joined or left,
 * except for the port. Only a person editing the file can change them: no tool and no in-game screen writes them.
 */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public int port = 25599;
    /** Commands that run without asking. See CommandAllowlist for the pattern format. */
    public List<String> commandAllowlist = new ArrayList<>(CommandAllowlist.DEFAULTS);
    /** Seconds before an unanswered approval prompt counts as "deny". */
    public int approvalTimeoutSeconds = 30;
    /** Multiplayer servers where AI control may run, such as "play.example.com" or "192.168.1.5:25570". */
    public List<String> multiplayerServers = new ArrayList<>();
    /** Extra browser origins that may connect. Leave empty unless a browser-based MCP client needs it. */
    public List<String> allowedOrigins = new ArrayList<>();
    /** Longest side of screenshots, in pixels. Also the coordinate system of click_at and read_screen. */
    public int screenshotMaxSize = 1024;
    /** Never use knowledge of blocks that the player can't see: mine searches by digging, and find_blocks lists only what is in sight. */
    public boolean fairMining = false;
    /** Use Baritone for walking if it is installed. */
    public boolean useBaritone = false;

    /** Loads the file, or writes one with the defaults. A broken file is reported, never overwritten. */
    public static Config load(Path file) throws IOException {
        if (!Files.exists(file)) {
            Config fresh = new Config();
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(fresh) + "\n", StandardCharsets.UTF_8);
            return fresh;
        }
        try {
            Config config = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Config.class);
            if (config == null) throw new IOException(file.getFileName() + " is empty");
            config.tidy();
            return config;
        } catch (JsonParseException e) {
            throw new IOException(file.getFileName() + " is not valid JSON: " + e.getMessage(), e);
        }
    }

    private void tidy() {
        if (port < 0 || port > 65535) port = 25599;
        // A missing or null list means "nothing extra is allowed", never "everything is".
        if (commandAllowlist == null) commandAllowlist = List.of();
        if (multiplayerServers == null) multiplayerServers = List.of();
        if (allowedOrigins == null) allowedOrigins = List.of();
        approvalTimeoutSeconds = Math.clamp(approvalTimeoutSeconds, 5, 300);
        screenshotMaxSize = Math.clamp(screenshotMaxSize, 320, 2048);
    }
}
