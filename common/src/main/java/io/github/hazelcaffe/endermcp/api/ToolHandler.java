package io.github.hazelcaffe.endermcp.api;

import com.google.gson.JsonElement;

/** The code behind a tool. */
@FunctionalInterface
public interface ToolHandler {
    /**
     * Does the work. A world is open and the player exists.
     *
     * @return the result. Keep it small, refer to content by registry ID, and end the names of fields that hold text
     *     written by other players in {@code _untrusted}
     * @throws AdapterException to tell the AI what went wrong and what to try. Anything else that is thrown is logged and
     *     reported as an internal error of your mod
     */
    JsonElement run(ToolCall call) throws Exception;
}
