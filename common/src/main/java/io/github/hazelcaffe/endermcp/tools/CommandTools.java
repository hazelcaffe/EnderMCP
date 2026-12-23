package io.github.hazelcaffe.endermcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.game.ChatLog;
import io.github.hazelcaffe.endermcp.game.Screens;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import io.github.hazelcaffe.endermcp.safety.CommandAllowlist;
import io.github.hazelcaffe.endermcp.tool.Args;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.Tool;
import io.github.hazelcaffe.endermcp.tool.Tool.Access;
import io.github.hazelcaffe.endermcp.tool.ToolContext;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class CommandTools {
    private static final long FIRST_FEEDBACK_MS = 1500;
    private static final long QUIET_MS = 150;
    private static final long MAX_FEEDBACK_MS = 4000;

    private CommandTools() {}

    static void register(ToolRegistry tools) {
        tools.add(new Tool("run_command", "Run command",
                "Run a Minecraft command as the player and return its feedback, for example \"time set day\". Harmless commands on the player's list run at once. "
                        + "For any other command the player sees the exact text and must allow it in the game within a time limit, so tell them to look at Minecraft. "
                        + "If it is denied, don't retry it or try another command with the same effect: ask the player.",
                Schema.object().require("command", Schema.string("The command, with or without the leading slash.").length(1, CommandAllowlist.MAX_LENGTH + 1)),
                Access.ACT, CommandTools::runCommand));
    }

    private static ToolResult runCommand(Args args, ToolContext ctx) throws ToolException {
        String command;
        try {
            command = CommandAllowlist.normalize(args.str("command"));
        } catch (IllegalArgumentException e) {
            throw new ToolException(e.getMessage());
        }
        ctx.onClient(mc -> {
            Screens.requireRunning(mc);
            return null;
        });
        if (!ctx.mod().commands().allows(command)) askPlayer(command, ctx);

        String name = command.split(" ", 2)[0];
        boolean offered = ctx.onClient(mc -> mc.player.connection.getCommands().getRoot().getChild(name) != null);
        Long before = null;
        // Right after press_key every command is still held back, this one too. That is over a few ticks later.
        for (long end = System.currentTimeMillis() + ToolContext.DEFAULT_TIMEOUT_MS; before == null; ) {
            before = ctx.onClient(mc -> {
                if (AiScope.isOpen()) return null;
                long id = ctx.mod().chat().lastId();
                mc.player.connection.sendCommand(command);
                return id;
            });
            if (before != null) break;
            if (System.currentTimeMillis() > end) throw new ToolException("A key press is still being handled, so the command was not run. Try again in a moment.");
            pause("The command was not run.");
        }
        JsonArray feedback = new JsonArray();
        for (ChatLog.Entry e : collectFeedback(ctx.mod().chat(), before)) feedback.add(Json.untrusted(e.text()));
        JsonObject out = Json.obj("sent", "/" + command, "feedback_untrusted", feedback);
        if (!offered) Json.put(out, "note", "The game doesn't offer /" + name + " to this player. In singleplayer, commands like /time only work with cheats on: "
                + "Allow Commands when creating the world, or Open to LAN with Allow Commands. Tell the player, or do it without the command.");
        else if (feedback.isEmpty()) Json.put(out, "note", "No feedback arrived. The command may still have worked. Check the result another way.");
        return ToolResult.json(out);
    }

    private static void askPlayer(String command, ToolContext ctx) throws ToolException {
        long timeoutMs = ctx.mod().config().approvalTimeoutSeconds * 1000L;
        CompletableFuture<Boolean> answer = ctx.onClient(mc -> ctx.mod().approvals().ask(mc, ctx.client(), command, timeoutMs));
        boolean allowed;
        try {
            allowed = answer.get(timeoutMs + 5000, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException e) {
            // The game froze, so the prompt couldn't close itself. Close it as soon as the game is back.
            ctx.mod().clientThread().call(ToolContext.DEFAULT_TIMEOUT_MS, () -> { ctx.mod().approvals().denyOpen(); return null; });
            allowed = false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolException("The request was interrupted.");
        }
        if (!allowed) throw new ToolException("The player did not allow \"/" + command
                + "\" (denied, or no answer in time). It was not run. Don't retry it: tell the player what you wanted to do and why.");
    }

    /** Waits for the first message, then until no more arrive for a moment. */
    private static List<ChatLog.Entry> collectFeedback(ChatLog chat, long after) throws ToolException {
        long start = System.currentTimeMillis();
        long lastId = after;
        long lastChange = start;
        while (true) {
            long now = System.currentTimeMillis();
            long id = chat.lastId();
            if (id != lastId) {
                lastId = id;
                lastChange = now;
            }
            boolean any = lastId > after;
            if (any ? now - lastChange >= QUIET_MS : now - start >= FIRST_FEEDBACK_MS) break;
            if (now - start >= MAX_FEEDBACK_MS) break;
            pause("The command was already sent.");
        }
        return chat.after(after, 30);
    }

    private static void pause(String ifInterrupted) throws ToolException {
        try {
            Thread.sleep(25);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolException("The request was interrupted. " + ifInterrupted);
        }
    }
}
