package io.github.hazelcaffe.endermcp.version;

import org.lwjgl.sdl.SDLKeyboard;

/** Since 26.3 the game uses SDL instead of GLFW. These are SDL's numbers under the names from before. Keys are SDL scancodes. */
public final class GLFW {
    public static final int GLFW_RELEASE = 0, GLFW_PRESS = 1;
    public static final int GLFW_KEY_A = 4, GLFW_KEY_B = 5, GLFW_KEY_ENTER = 40, GLFW_KEY_ESCAPE = 41, GLFW_KEY_BACKSPACE = 42,
            GLFW_KEY_HOME = 74, GLFW_KEY_END = 77;
    /** The left one of each pair. */
    public static final int GLFW_MOD_SHIFT = 1, GLFW_MOD_CONTROL = 64, GLFW_MOD_ALT = 256;

    private GLFW() {}

    /** The second number of a key event: which letter the key gives, for shortcuts such as Ctrl+A. */
    public static int glfwGetKeyScancode(int key) { return SDLKeyboard.SDL_GetKeyFromScancode(key, (short) 0, true); }
}
