package io.github.hazelcaffle.mcmcp.api;

/** Describes one tool. The AI reads the descriptions, so say what the tool does, when to use it and what it returns. */
public interface ToolBuilder {
    ToolBuilder description(String description);

    /** Adds a parameter. Arguments are checked against it before your handler runs. */
    ToolBuilder param(Param param);

    /**
     * Says that the tool only looks and never changes anything. It then also works while the player has paused AI
     * control. Without this, the tool counts as an action: it is refused while AI control is off, and commands or chat
     * that your code sends during the call are blocked like those of any other tool.
     */
    ToolBuilder readOnly();

    /** Finishes the definition. The handler runs on the client thread, so it must be quick. */
    void handler(ToolHandler handler);
}
