package io.github.hazelcaffe.endermcp.api;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.screens.Screen;

/** Explains screens that {@code read_screen} can't understand by itself, such as ones that draw everything by hand. */
public interface ScreenReader {
    /** Whether this reader has something to say about the screen. */
    boolean canRead(Screen screen);

    /**
     * Describes the screen. The result appears in {@code read_screen} under your mod ID. Give positions through
     * {@code at}, so the AI can pass them to {@code click_at}.
     */
    JsonObject read(Screen screen, Positions at);

    /** Turns GUI coordinates, as used when drawing a screen, into the pixels that screenshots and click_at use. */
    interface Positions {
        int x(double guiX);

        int y(double guiY);
    }
}
