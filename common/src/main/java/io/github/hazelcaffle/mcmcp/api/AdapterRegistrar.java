package io.github.hazelcaffle.mcmcp.api;

/** Takes what an adapter offers. */
public interface AdapterRegistrar {
    /**
     * Starts the definition of a tool. Finish it with {@link ToolBuilder#handler}.
     *
     * @param name lower-case letters, digits and underscores. The AI sees it with your mod ID in front, such as
     *     {@code yourmod_open_map}
     */
    ToolBuilder tool(String name);

    /** Adds information about certain screens to the result of {@code read_screen}. */
    void screenReader(ScreenReader reader);
}
