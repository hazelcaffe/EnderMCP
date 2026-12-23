package io.github.hazelcaffe.endermcp.api;

/** The code behind a tool that starts a task. */
@FunctionalInterface
public interface TaskHandler {
    /**
     * Prepares the task. Check here what can be checked at once, so the AI hears about mistakes immediately. A world is
     * open and the player exists.
     *
     * @throws AdapterException to tell the AI what went wrong and what to try
     */
    AdapterTask start(ToolCall call) throws Exception;
}
