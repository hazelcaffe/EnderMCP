package io.github.hazelcaffe.endermcp;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.hazelcaffe.endermcp.adapter.Adapters;
import io.github.hazelcaffe.endermcp.adapter.BuiltInAdapters;
import io.github.hazelcaffe.endermcp.config.Config;
import io.github.hazelcaffe.endermcp.game.ChatLog;
import io.github.hazelcaffe.endermcp.game.ClientThread;
import io.github.hazelcaffe.endermcp.game.Controls;
import io.github.hazelcaffe.endermcp.game.FrameCapture;
import io.github.hazelcaffe.endermcp.game.ScreenInput;
import io.github.hazelcaffe.endermcp.game.TextCapture;
import io.github.hazelcaffe.endermcp.task.PlayerBody;
import io.github.hazelcaffe.endermcp.task.PlayerControl;
import io.github.hazelcaffe.endermcp.mcp.McpHttpServer;
import io.github.hazelcaffe.endermcp.mcp.McpProtocol;
import io.github.hazelcaffe.endermcp.platform.Platform;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import io.github.hazelcaffe.endermcp.safety.Approvals;
import io.github.hazelcaffe.endermcp.safety.AuthToken;
import io.github.hazelcaffe.endermcp.safety.CommandAllowlist;
import io.github.hazelcaffe.endermcp.safety.ControlGate;
import io.github.hazelcaffe.endermcp.safety.ServerAllowlist;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import io.github.hazelcaffe.endermcp.tools.Tools;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;

/**
 * Shared entry point and owner of everything else. Each loader calls {@link #init} once while the client starts,
 * registers the two key bindings, and forwards client ticks and shutdown.
 */
public final class EnderMcp {
    public static final String MOD_ID = "endermcp";
    public static final Logger LOG = LoggerFactory.getLogger("EnderMCP");
    /** A client counts as connected for this long after its last request, since the protocol has no connection. */
    private static final long CONNECTED_MS = 2 * 60_000;
    /** The game keeps running without focus for this long after the last request. */
    private static final long KEEP_RUNNING_MS = 10 * 60_000;

    private static EnderMcp instance;

    private final Platform platform;
    private final Path configFile;
    private final ClientThread clientThread = new ClientThread();
    private final Controls controls = new Controls();
    private final PlayerControl playerControl = new PlayerControl(new PlayerBody(this));
    private final ControlGate gate = new ControlGate();
    private final Approvals approvals = new Approvals();
    private final ChatLog chat = new ChatLog();
    private final FrameCapture frames = new FrameCapture();
    private final TextCapture text = new TextCapture();
    private final ScreenInput input = new ScreenInput();
    private final ToolRegistry tools = new ToolRegistry(this);
    private final KeyMapping panicKey = key("panic", GLFW.GLFW_KEY_END);
    private final KeyMapping resumeKey = key("resume", GLFW.GLFW_KEY_HOME);

    private volatile Config config = new Config();
    private volatile CommandAllowlist commands = new CommandAllowlist(java.util.List.of());
    private AuthToken token;
    private McpHttpServer server;
    private boolean started;
    private volatile String serverError;
    private volatile String clientName;
    private volatile long lastSeen = Long.MIN_VALUE / 2;
    private Screen autoPauseScreen;

    private EnderMcp(Platform platform) {
        this.platform = platform;
        this.configFile = platform.configDir().resolve(MOD_ID).resolve("config.json");
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key." + MOD_ID + "." + name, InputConstants.Type.KEYSYM, code, "key.categories." + MOD_ID);
    }

    public static void init(Platform platform) {
        EnderMcp mod = new EnderMcp(platform);
        LOG.info("EnderMCP {} starting on {} {}", mod.version(), platform.loaderName(), platform.loaderVersion());
        try {
            mod.config = Config.load(mod.configFile);
            mod.token = AuthToken.loadOrCreate(platform.configDir().resolve(MOD_ID).resolve("token.txt"));
            mod.applyConfig();
        } catch (IOException e) {
            mod.serverError = "config problem, see the log";
            LOG.error("The MCP server stays off because its files in config/{} can't be used: {}", MOD_ID, e.getMessage());
        }
        Tools.registerAll(mod.tools);
        instance = mod;
    }

    /** False until the mod has loaded. Mixins check this, because Minecraft runs some of that code very early. */
    public static boolean isReady() { return instance != null; }

    public static EnderMcp get() { return instance; }

    // ---- events from the loaders ----

    /** At the start of every client tick, before Minecraft looks at the crosshair target and the keys. */
    public void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!started) {
            started = true;
            startServer();
        }
        if (panicKey.consumeClick()) panic();
        if (resumeKey.consumeClick()) resume();
        AiScope.tick();
        input.tick(mc);
        clientThread.runQueued();
        playerControl.tick(mc);
        // Whatever the AI did above, it can't have pressed the player's own two keys. Real presses arrive between ticks.
        while (panicKey.consumeClick() || resumeKey.consumeClick()) LOG.warn("Ignored a safety key that the AI pressed");
    }

    public void onClientStopping() {
        clientThread.close();
        if (server != null) server.close();
    }

    /** A new connection is a good moment to pick up edited settings. Called before any world exists. */
    public void onConnecting(ServerAddress address, ServerData data) {
        gate.onConnecting(address, data);
        reloadLists();
    }

    /** When a world is joined or left. */
    public void onWorldChange() {
        chat.clear();
        controls.clear();
        reloadLists();
        //#if MC >= 1.21.2
        //$$ io.github.hazelcaffe.endermcp.version.ClientRecipes.prepare(net.minecraft.client.Minecraft.getInstance());
        //#endif
    }

    // ---- server ----

    private void startServer() {
        BuiltInAdapters.add(platform);
        Adapters.load(tools);
        tools.freeze();
        if (token == null) return;
        try {
            McpProtocol protocol = new McpProtocol("endermcp", version(), Instructions.with(Adapters.hints()), tools);
            server = new McpHttpServer(config.port, protocol, token::matches, new HashSet<>(config.allowedOrigins),
                    e -> LOG.error("Unexpected error in the MCP server", e));
            server.start();
            LOG.info("MCP server ready at http://127.0.0.1:{}{} with {} tools. The token is in config/{}/token.txt",
                    server.port(), McpHttpServer.PATH, tools.size(), MOD_ID);
        } catch (BindException e) {
            serverError = "port " + config.port + " is in use";
            LOG.error("Port {} is in use, probably by another Minecraft window. Close it, or set another port in config/{}/config.json", config.port, MOD_ID);
        } catch (IOException | RuntimeException | LinkageError e) {
            serverError = "server failed, see the log";
            LOG.error("The MCP server could not start", e);
        }
    }

    private void applyConfig() {
        commands = new CommandAllowlist(config.commandAllowlist);
        gate.setServers(new ServerAllowlist(config.multiplayerServers));
    }

    private void reloadLists() {
        try {
            Config fresh = Config.load(configFile);
            fresh.port = config.port;
            config = fresh;
            applyConfig();
        } catch (IOException e) {
            LOG.error("Keeping the previous settings because the config file can't be read: {}", e.getMessage());
        }
    }

    public void onClientSeen(String name) {
        if (name != null) clientName = name;
        lastSeen = Util.getMillis();
    }

    public boolean isClientConnected() { return Util.getMillis() - lastSeen < CONNECTED_MS; }

    /** Whether the game should go on while its window isn't focused. */
    public boolean keepsGameRunning() {
        return !gate.isPaused() && (playerControl.isBusy() || Util.getMillis() - lastSeen < KEEP_RUNNING_MS);
    }

    public void onPausedByFocusLoss(Screen screen) { autoPauseScreen = screen; }

    /**
     * Closes the pause menu if it only opened because the window lost focus. One the player opened stays. Returns true if
     * it closed one. The game is still paused until its next frame then.
     */
    public boolean closeAutoPause(Minecraft mc) {
        boolean close = mc.screen != null && mc.screen == autoPauseScreen;
        if (close) mc.setScreen(null);
        autoPauseScreen = null;
        return close;
    }

    // ---- what the AI has seen ----

    private record View(Screen screen, int width, int height, double guiScale) {
        static View of(Minecraft mc) { return new View(mc.screen, mc.getWindow().getWidth(), mc.getWindow().getHeight(), mc.getWindow().getGuiScale()); }
    }

    private View lastView;

    /** Remembers which screen a screenshot or read_screen showed, so click_at can't hit something else. */
    public void seen(Minecraft mc) { lastView = View.of(mc); }

    public boolean isAsSeen(Minecraft mc) { return View.of(mc).equals(lastView); }

    // ---- panic ----

    /** Stops everything at once and keeps the AI from acting until the player resumes. */
    public void panic() {
        boolean wasPaused = gate.isPaused();
        gate.setPaused(true);
        playerControl.stop("stopped by the player's panic key");
        approvals.denyOpen();
        if (!wasPaused) LOG.info("Panic key pressed: AI control is paused");
    }

    /** Only the player's own key press leads here. No tool may call this. */
    public void resume() {
        if (!gate.isPaused()) return;
        gate.setPaused(false);
        LOG.info("The player turned AI control back on");
    }

    // ---- parts ----

    public Platform platform() { return platform; }

    public Config config() { return config; }

    public ClientThread clientThread() { return clientThread; }

    public Controls controls() { return controls; }

    public PlayerControl playerControl() { return playerControl; }

    public ControlGate gate() { return gate; }

    public Approvals approvals() { return approvals; }

    public CommandAllowlist commands() { return commands; }

    public ChatLog chat() { return chat; }

    public FrameCapture frames() { return frames; }

    public TextCapture text() { return text; }

    public ScreenInput input() { return input; }

    public ToolRegistry tools() { return tools; }

    public KeyMapping panicKey() { return panicKey; }

    public KeyMapping resumeKey() { return resumeKey; }

    public String clientName() { return clientName; }

    public String serverError() { return serverError; }

    /** What the AI is doing, for the HUD, or null. */
    public String currentTaskLabel() { return playerControl.label(); }

    public String version() {
        try (InputStream in = EnderMcp.class.getResourceAsStream("/endermcp.properties")) {
            Properties p = new Properties();
            p.load(in);
            return p.getProperty("version");
        } catch (IOException | RuntimeException e) {
            return "unknown";
        }
    }
}
