package io.github.hazelcaffe.endermcp.tool;

import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;

/**
 * One tool. The handler runs on an HTTP thread and reaches the game only through {@link ToolContext}.
 *
 * @param access what must be true before the handler runs
 */
public record Tool(String name, String title, String description, Schema schema, Access access, Handler handler) {
    public enum Access {
        /** Needs no world, and never changes anything. */
        LOOKUP,
        /** Looks at the world. Refused on multiplayer servers the player hasn't allowed. */
        SEE,
        /** Changes something. Also refused while the player has paused AI control. */
        ACT,
        /** Stops things. Always allowed. */
        STOP
    }

    @FunctionalInterface
    public interface Handler {
        ToolResult run(Args args, ToolContext context) throws ToolException;
    }
}
