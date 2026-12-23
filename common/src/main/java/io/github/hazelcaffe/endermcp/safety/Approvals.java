package io.github.hazelcaffe.endermcp.safety;

import io.github.hazelcaffe.endermcp.gui.ApprovalScreen;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Shows approval prompts, one at a time, and keeps the AI from wearing the player down by asking again and again. */
public final class Approvals {
    private static final long REPEAT_MS = 60_000;
    private static final int MAX_DENIALS_IN_A_ROW = 3;

    private ApprovalScreen open;
    private final Map<String, Long> denied = new HashMap<>();
    private int denialsInARow;
    private long lastDenial;

    /** Opens the prompt. Client thread only. The future completes with the player's answer. */
    public CompletableFuture<Boolean> ask(Minecraft mc, String client, String command, long timeoutMs) throws ToolException {
        if (open != null) throw new ToolException("Another command is waiting for the player's approval. Wait for the answer first.");
        long now = Util.getMillis();
        denied.values().removeIf(t -> now - t > REPEAT_MS);
        if (now - lastDenial > REPEAT_MS) denialsInARow = 0;
        if (denied.containsKey(command))
            throw new ToolException("The player just denied this command, so they weren't asked again. Talk to them before retrying.");
        if (denialsInARow >= MAX_DENIALS_IN_A_ROW)
            throw new ToolException("The player denied several commands in a row. Stop asking and talk to them about what they want.");

        CompletableFuture<Boolean> result = new CompletableFuture<>();
        ApprovalScreen screen = new ApprovalScreen(mc.screen, client == null ? "MCP client" : client, command, timeoutMs, allowed -> {
            open = null;
            if (allowed) {
                denialsInARow = 0;
            } else {
                denied.put(command, Util.getMillis());
                denialsInARow++;
                lastDenial = Util.getMillis();
            }
            result.complete(allowed);
        });
        open = screen;
        mc.setScreen(screen);
        return result;
    }

    public void denyOpen() {
        if (open != null) open.finish(false);
    }
}
