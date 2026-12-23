package io.github.hazelcaffe.endermcp.api;

/** Takes what an adapter offers. */
public interface AdapterRegistrar {
    /**
     * Starts the definition of a tool. Finish it with {@link ToolBuilder#handler}.
     *
     * @param name lower-case letters, digits and underscores. The AI sees it with your mod ID in front, such as
     *     {@code yourmod_open_map}
     */
    ToolBuilder tool(String name);

    /**
     * Tells the AI, as soon as it connects, that your tools exist and when to use them. One sentence of at most 200
     * characters, such as "Use yourmod_open_map to find places the player has visited."
     */
    void hint(String hint);

    /**
     * Keeps the AI from pressing a key in the world with {@code press_key}, for keys that do what the player has to decide,
     * such as changing the game mode.
     *
     * @param key a key name as {@code press_key} takes it, such as {@code right.shift}, or the ID of a key binding
     * @param reason told to the AI, such as "This key opens the editor, which changes the game mode."
     */
    void reserveKey(String key, String reason);

    /** Adds information about certain screens to the result of {@code read_screen}. */
    void screenReader(ScreenReader reader);
}
