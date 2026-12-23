package io.github.hazelcaffe.endermcp.api;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Work that takes longer than one tick. Only one task runs at a time. It ends when {@link #tick} returns a reason or
 * throws, when the player dies, leaves the world or presses the panic key, or when the AI cancels it.
 */
public interface AdapterTask {
    /** What it does, for the AI and the player, such as "baking 8 pies". */
    String label();

    /**
     * Does one tick of work on the client thread, so it must be quick. Returns null to go on, or the final reason once
     * everything worked, such as "baked 8 pies".
     *
     * @throws AdapterException to end the task as failed. Say what went wrong and what to try
     */
    String tick(Minecraft minecraft) throws AdapterException;

    /** Facts worth reporting while the task runs and when it has ended. May be null. */
    default JsonObject progress(Minecraft minecraft) { return null; }

    /** Whether the task works with this screen. Any other screen makes it wait until the player closes it. */
    default boolean usesScreen(Screen screen) { return false; }

    /** Called instead of {@link #tick} while the task waits. Stop whatever would go on moving the player. */
    default void waiting(Minecraft minecraft) {}

    /** Cleans up. Called exactly once, however the task ends. The player may be null by then. */
    default void end(Minecraft minecraft) {}
}
