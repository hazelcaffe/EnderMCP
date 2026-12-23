package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** A long action that steers the player, one client tick at a time. */
public abstract class Task {
    protected final EnderMcp mod;

    protected Task(EnderMcp mod) { this.mod = mod; }

    /** What it does, for the AI and the HUD, such as "mining 32 minecraft:iron_ore". */
    public abstract String label();

    /**
     * Does one tick of work. Returns null to go on, or the final reason when the task succeeded. A {@link ToolException}
     * ends the task as failed, with its message as the reason. Held keys last one tick, so ask for them again each time.
     */
    public abstract String tick(Minecraft mc) throws ToolException;

    /** Facts worth reporting, while running and at the end. */
    public JsonObject progress(Minecraft mc) { return new JsonObject(); }

    /** Called instead of {@link #tick} while a screen is in the way. Nothing may go on moving the player then. */
    public void waiting(Minecraft mc) {}

    /** Cleans up. Called once, however the task ends. */
    public void end(Minecraft mc) {}

    /** Whether the task works with this screen. Otherwise it waits until the player closes it. */
    public boolean usesScreen(Screen screen) { return false; }

    /** Whether being hurt is part of the job. Other tasks stop when the player's health gets low. */
    public boolean expectsDamage() { return false; }
}
