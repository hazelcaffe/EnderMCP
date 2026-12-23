package io.github.hazelcaffe.endermcp.tools;

import io.github.hazelcaffe.endermcp.tool.ToolRegistry;

/** Registers every built-in tool, in the order clients see them. */
public final class Tools {
    private Tools() {}

    public static void registerAll(ToolRegistry registry) {
        StatusTools.register(registry);
        SeeTools.register(registry);
        LookupTools.register(registry);
        TaskTools.registerActions(registry);
        ActTools.register(registry);
        ScreenTools.register(registry);
        CommandTools.register(registry);
        TaskTools.registerControl(registry);
    }
}
