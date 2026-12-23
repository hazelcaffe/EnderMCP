package io.github.hazelcaffe.endermcp.tool;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;

import java.util.Optional;

/** What a tool handler gets besides its arguments: access to the client thread, with the safety gate built in. */
public final class ToolContext {
    public static final long DEFAULT_TIMEOUT_MS = 10_000;

    private final EnderMcp mod;
    private final Tool.Access access;
    private final String client;

    public ToolContext(EnderMcp mod, Tool.Access access, String client) {
        this.mod = mod;
        this.access = access;
        this.client = client;
    }

    @FunctionalInterface
    public interface GameWork<T> {
        T run(Minecraft mc) throws Exception;
    }

    public EnderMcp mod() { return mod; }

    /** The name the MCP client gave itself, or null. For display only. */
    public String client() { return client; }

    /**
     * Runs work on the client thread. The gate is checked there, right before the work, so an action that was already
     * waiting when the player pressed the panic key doesn't happen.
     */
    public <T> T onClient(GameWork<T> work) throws ToolException {
        while (true) {
            Optional<T> result = mod.clientThread().call(DEFAULT_TIMEOUT_MS, () -> {
                Minecraft mc = Minecraft.getInstance();
                String problem = switch (access) {
                    case LOOKUP, STOP -> null;
                    case SEE -> mod.gate().worldProblem(mc);
                    case ACT -> mod.gate().actionProblem(mc);
                };
                if (problem != null) throw new ToolException(problem);
                // Null means: the game was paused only because its window lost focus. Do the work on the next tick.
                if (access == Tool.Access.ACT && mod.closeAutoPause(mc)) return null;
                return Optional.ofNullable(work.run(mc));
            });
            if (result != null) return result.orElse(null);
        }
    }
}
