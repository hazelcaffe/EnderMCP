package io.github.hazelcaffe.endermcp.game;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import io.github.hazelcaffe.endermcp.mixin.KeyboardHandlerAccessor;
import io.github.hazelcaffe.endermcp.mixin.MouseHandlerAccessor;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Mouse and keyboard input from the AI. It enters Minecraft where the real input does, but never touches the computer's
 * own pointer or keyboard. The caller has to open an {@link AiScope}. Client thread only.
 */
public final class ScreenInput {
    private static int held;

    /** Keys that are down in the world, with the ticks left until they go up. */
    private final Map<Integer, Integer> down = new HashMap<>();

    /** Whether the AI's current click or key press has this GLFW modifier. */
    public static boolean isHeld(int modifier) { return (held & modifier) != 0; }

    private static void with(int modifiers, Runnable action) {
        int before = held;
        held = modifiers;
        try {
            action.run();
        } finally {
            held = before;
        }
    }

    /** Where the player's own pointer is while the game believes in the AI's. */
    private static double playerX, playerY, aiX = Double.NaN, aiY;

    private static boolean isMovedByAi(MouseHandler mouse) { return mouse.xpos() == aiX && mouse.ypos() == aiY; }

    /**
     * Puts the pointer back when the player uses the mouse. Without this, a click made without moving the mouse would land
     * where the AI pointed last, which could be the "Allow" button of the next prompt.
     */
    public static void returnPointer(MouseHandler mouse) {
        if (isMovedByAi(mouse)) {
            ((MouseHandlerAccessor) mouse).endermcp$setX(playerX);
            ((MouseHandlerAccessor) mouse).endermcp$setY(playerY);
        }
        aiX = Double.NaN;
    }

    /** Moves the pointer that the game sees, in GUI coordinates. */
    public void point(Minecraft mc, double x, double y) {
        Window w = mc.getWindow();
        MouseHandlerAccessor mouse = (MouseHandlerAccessor) mc.mouseHandler;
        if (!isMovedByAi(mc.mouseHandler)) {
            playerX = mc.mouseHandler.xpos();
            playerY = mc.mouseHandler.ypos();
        }
        aiX = x * w.getScreenWidth() / w.getGuiScaledWidth();
        aiY = y * w.getScreenHeight() / w.getGuiScaledHeight();
        mouse.endermcp$setX(aiX);
        mouse.endermcp$setY(aiY);
        if (mc.screen != null) mc.screen.mouseMoved(x, y);
    }

    public void click(Minecraft mc, double x, double y, int button, int modifiers, int times) {
        point(mc, x, y);
        MouseHandlerAccessor mouse = (MouseHandlerAccessor) mc.mouseHandler;
        long window = mc.getWindow().getWindow();
        // A click may open another screen, which must not get the clicks that were meant for this one.
        Screen screen = mc.screen;
        with(modifiers, () -> {
            for (int i = 0; i < times && mc.screen != null && mc.screen == screen; i++) {
                mouse.endermcp$press(window, button, GLFW.GLFW_PRESS, modifiers);
                mouse.endermcp$press(window, button, GLFW.GLFW_RELEASE, modifiers);
            }
        });
    }

    public void drag(Minecraft mc, double x, double y, double toX, double toY, int button, int modifiers) {
        point(mc, x, y);
        MouseHandlerAccessor mouse = (MouseHandlerAccessor) mc.mouseHandler;
        long window = mc.getWindow().getWindow();
        Screen screen = mc.screen;
        with(modifiers, () -> {
            mouse.endermcp$press(window, button, GLFW.GLFW_PRESS, modifiers);
            int steps = 10;
            for (int i = 1; i <= steps && mc.screen != null && mc.screen == screen; i++) {
                double nx = x + (toX - x) * i / steps, ny = y + (toY - y) * i / steps;
                point(mc, nx, ny);
                mc.screen.mouseDragged(nx, ny, button, (toX - x) / steps, (toY - y) / steps);
            }
            mouse.endermcp$press(window, button, GLFW.GLFW_RELEASE, modifiers);
        });
    }

    /** @param notches positive is up, as with a mouse wheel */
    public void scroll(Minecraft mc, double x, double y, double notches, int modifiers) {
        point(mc, x, y);
        Screen screen = mc.screen;
        with(modifiers, () -> {
            for (int i = 0; i < Math.ceil(Math.abs(notches)) && mc.screen == screen; i++) ((MouseHandlerAccessor) mc.mouseHandler).endermcp$scroll(mc.getWindow().getWindow(), 0, Math.signum(notches));
        });
    }

    /** A short key press while a screen is open. */
    public void key(Minecraft mc, int key, int modifiers) {
        int scan = GLFW.glfwGetKeyScancode(key);
        long window = mc.getWindow().getWindow();
        with(modifiers, () -> {
            mc.keyboardHandler.keyPress(window, key, scan, GLFW.GLFW_PRESS, modifiers);
            mc.keyboardHandler.keyPress(window, key, scan, GLFW.GLFW_RELEASE, modifiers);
        });
    }

    public void type(Minecraft mc, int codePoint) { ((KeyboardHandlerAccessor) mc.keyboardHandler).endermcp$type(mc.getWindow().getWindow(), codePoint, 0); }

    /** Presses a key in the world, where key bindings are looked at on later ticks, and lets go of it after some ticks. */
    public void hold(Minecraft mc, int key, int modifiers, int ticks) {
        AiScope.hold(ticks + 3);
        with(modifiers, () -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, GLFW.glfwGetKeyScancode(key), GLFW.GLFW_PRESS, modifiers));
        down.put(key, ticks);
    }

    public void tick(Minecraft mc) {
        for (Iterator<Map.Entry<Integer, Integer>> it = down.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Integer> e = it.next();
            e.setValue(e.getValue() - 1);
            if (e.getValue() > 0) continue;
            it.remove();
            release(mc, e.getKey());
        }
    }

    public void releaseAll(Minecraft mc) {
        for (int key : down.keySet().toArray(new Integer[0])) release(mc, key);
        down.clear();
    }

    private static void release(Minecraft mc, int key) {
        try {
            AiScope.run(() -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, GLFW.glfwGetKeyScancode(key), GLFW.GLFW_RELEASE, 0));
        } catch (Exception e) {
            // Whatever a mod did wrong with the event, the key must not stay down.
            net.minecraft.client.KeyMapping.set(InputConstants.getKey(key, GLFW.glfwGetKeyScancode(key)), false);
        }
    }
}
