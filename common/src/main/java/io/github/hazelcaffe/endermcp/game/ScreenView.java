package io.github.hazelcaffe.endermcp.game;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/**
 * The one coordinate system for screenshots, read_screen and click_at: pixels of the image that the screenshot tool
 * returns. The image size depends only on the window and the config, so all three agree at any GUI scale.
 *
 * @param pixelsPerGui image pixels per unit of Minecraft's scaled GUI coordinates
 */
public record ScreenView(int width, int height, double pixelsPerGui) {
    public static ScreenView of(Minecraft mc, int maxSize) {
        Window w = mc.getWindow();
        return of(w.getWidth(), w.getHeight(), w.getGuiScale(), maxSize);
    }

    static ScreenView of(int frameWidth, int frameHeight, double guiScale, int maxSize) {
        double shrink = Math.min(1, (double) maxSize / Math.max(1, Math.max(frameWidth, frameHeight)));
        return new ScreenView(Math.max(1, (int) Math.round(frameWidth * shrink)), Math.max(1, (int) Math.round(frameHeight * shrink)), guiScale * shrink);
    }

    public int toImage(double gui) { return (int) Math.round(gui * pixelsPerGui); }

    /** The middle of an image pixel, in GUI coordinates. */
    public double toGui(int image) { return (image + 0.5) / pixelsPerGui; }

    public boolean contains(int x, int y) { return x >= 0 && y >= 0 && x < width && y < height; }
}
