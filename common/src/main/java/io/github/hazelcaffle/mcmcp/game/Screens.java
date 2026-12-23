package io.github.hazelcaffle.mcmcp.game;

import io.github.hazelcaffle.mcmcp.gui.ProtectedScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Names screens in a way that is the same on every loader. Class names aren't: Fabric renames Minecraft's own. */
public final class Screens {
    private Screens() {}

    public static String name(Screen screen) {
        return switch (screen) {
            case ProtectedScreen s -> "mcmcp:approval_prompt";
            case CreativeModeInventoryScreen s -> "minecraft:creative_inventory";
            case InventoryScreen s -> "minecraft:inventory";
            case HorseInventoryScreen s -> "minecraft:horse_inventory";
            case InBedChatScreen s -> "minecraft:in_bed";
            case ChatScreen s -> "minecraft:chat";
            case PauseScreen s -> "minecraft:pause_menu";
            case DeathScreen s -> "minecraft:death_screen";
            case BookEditScreen s -> "minecraft:book_edit";
            case BookViewScreen s -> "minecraft:book";
            case AbstractSignEditScreen s -> "minecraft:sign_edit";
            case AbstractContainerScreen<?> s when menuId(s.getMenu()) != null -> menuId(s.getMenu());
            default -> {
                String cls = screen.getClass().getName();
                // Minecraft's own classes have readable names only on some loaders, so fall back to the title.
                yield cls.startsWith("net.minecraft.") ? "minecraft:other" : cls.substring(cls.lastIndexOf('.') + 1);
            }
        };
    }

    /** The registry ID of a container menu, or null if it has none. */
    public static String menuId(AbstractContainerMenu menu) {
        try {
            var key = BuiltInRegistries.MENU.getKey(menu.getType());
            return key == null ? null : key.toString();
        } catch (UnsupportedOperationException e) {
            return null;
        }
    }
}
