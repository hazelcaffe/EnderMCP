package io.github.hazelcaffe.endermcp.version;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.mixin.KeyboardHandlerAccessor;
import io.github.hazelcaffe.endermcp.mixin.MouseHandlerAccessor;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.resources.ResourceLocation;

/** Keys and clicks as events (1.21.9), called with the plain numbers from before. Buttons are 0 left, 1 right, 2 middle. */
public final class Input {
    private Input() {}

    /** @param scan what GLFW.glfwGetKeyScancode says, which since 26.3 is the SDL key code */
    public static KeyEvent event(int key, int scan) { return event(key, scan, 0); }

    private static KeyEvent event(int key, int scan, int modifiers) {
        //#if MC >= 26.4
        return new KeyEvent(key, scan, modifiers, false);
        //#else
        //$$ return new KeyEvent(key, scan, modifiers);
        //#endif
    }

    public static InputConstants.Key getKey(int key, int scan) { return InputConstants.getKey(event(key, scan)); }

    public static void keyPress(KeyboardHandler keyboard, long window, int key, int scan, int action, int modifiers) {
        ((KeyboardHandlerAccessor) keyboard).endermcp$key(window, action, event(key, scan, modifiers));
    }

    public static void type(KeyboardHandlerAccessor keyboard, long window, int codePoint, int modifiers) {
        //#if MC >= 26.1
        keyboard.endermcp$typed(window, new CharacterEvent(codePoint));
        //#else
        //$$ keyboard.endermcp$typed(window, new CharacterEvent(codePoint, modifiers));
        //#endif
    }

    private static MouseButtonInfo button(int button, int modifiers) {
        //#if MC >= 26.3
        return new MouseButtonInfo(button == 1 ? 3 : button == 2 ? 2 : button + 1, modifiers);
        //#else
        //$$ return new MouseButtonInfo(button, modifiers);
        //#endif
    }

    public static void press(MouseHandlerAccessor mouse, long window, int button, int action, int modifiers) {
        mouse.endermcp$button(window, button(button, modifiers), action);
    }

    private static final net.minecraft.client.KeyMapping.Category KEYS = net.minecraft.client.KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(EnderMcp.MOD_ID, "main"));

    /** The headings of Minecraft's own keys. */
    public static final java.util.Set<net.minecraft.client.KeyMapping.Category> VANILLA = java.util.Set.of(net.minecraft.client.KeyMapping.Category.MOVEMENT, net.minecraft.client.KeyMapping.Category.MISC,
        net.minecraft.client.KeyMapping.Category.MULTIPLAYER, net.minecraft.client.KeyMapping.Category.GAMEPLAY, net.minecraft.client.KeyMapping.Category.INVENTORY,
        //#if MC >= 1.21.11
        net.minecraft.client.KeyMapping.Category.DEBUG,
        //#endif
        net.minecraft.client.KeyMapping.Category.CREATIVE, net.minecraft.client.KeyMapping.Category.SPECTATOR);

    /** Our heading in the controls menu. Its translation key is key.category.endermcp.main, see endermcp.base.gradle. */
    public static net.minecraft.client.KeyMapping.Category category() { return KEYS; }

    //#if MC >= 26.4
    public static double x(net.minecraft.client.MouseHandler mouse) { return ((MouseHandlerAccessor) mouse).endermcp$x(); }
    public static double y(net.minecraft.client.MouseHandler mouse) { return ((MouseHandlerAccessor) mouse).endermcp$y(); }
    //#endif

    public static boolean drag(Screen screen, double x, double y, int button, double dx, double dy) {
        return screen.mouseDragged(new MouseButtonEvent(x, y, button(button, 0)), dx, dy);
    }
}
