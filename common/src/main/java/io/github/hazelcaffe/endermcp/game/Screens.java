package io.github.hazelcaffe.endermcp.game;

import io.github.hazelcaffe.endermcp.gui.ProtectedScreen;
import com.google.common.collect.MapMaker;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.ShareToLanScreen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.JigsawBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.StructureBlockEditScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.reporting.AbstractReportScreen;
import net.minecraft.client.gui.screens.reporting.ChatSelectionScreen;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.realms.RealmsScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;

import java.util.List;
import java.util.Map;

/** Names screens in a way that is the same on every loader. Class names aren't: Fabric renames Minecraft's own. */
public final class Screens {
    private Screens() {}

    public static String name(Screen screen) {
        return switch (screen) {
            case ProtectedScreen s -> "endermcp:approval_prompt";
            case CreativeModeInventoryScreen s -> "minecraft:creative_inventory";
            case InventoryScreen s -> "minecraft:inventory";
            case HorseInventoryScreen s -> "minecraft:horse_inventory";
            case InBedChatScreen s -> "minecraft:in_bed";
            case ChatScreen s -> "minecraft:chat";
            case PauseScreen s -> "minecraft:pause_menu";
            case TitleScreen s -> "minecraft:title";
            case SelectWorldScreen s -> "minecraft:select_world";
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

    private static final Map<Screen, Integer> IDS = new MapMaker().weakKeys().makeMap();
    private static int nextId = 1;

    /** A number for this very screen object, so the AI's clicks can't land on another one that opened meanwhile. */
    public static String id(Screen screen) { return "s" + IDS.computeIfAbsent(screen, s -> nextId++); }

    /** Config screens of loaders and well-known mods, by the start of their class names. Those aren't renamed. */
    private static final List<String> SETTINGS = List.of("net.neoforged.neoforge.client.gui.", "net.minecraftforge.client.gui.", "com.terraformersmc.modmenu.",
            "me.shedaniel.clothconfig2.", "dev.isxander.yacl", "net.caffeinemc.mods.sodium.");

    /** Returns null if the AI may click and type in this screen, otherwise the reason. */
    public static String inputProblem(Screen screen) {
        String settings = "This is a settings screen. Settings belong to the player. Ask them to change it or to close it.";
        String cls = screen.getClass().getName();
        for (String s : SETTINGS) if (cls.startsWith(s)) return settings;
        // Minecraft has them since 26.2, from where on its classes keep their names in the game.
        if (cls.startsWith("net.minecraft.client.gui.screens.friends.")) return "Friends and invitations are up to the player.";
        if (cls.startsWith("net.minecraft.client.gui.screens.social.")) return "Blocking and reporting people is up to the player.";
        return switch (screen) {
            case ProtectedScreen s -> "The player has to answer the approval prompt that is open. Wait for that.";
            case InBedChatScreen s -> "The player is in bed. Use close_screen to get up, or wait until morning.";
            case ChatScreen s -> "The chat is open, so the player may be typing. Use send_chat or run_command for messages and commands.";
            case PauseScreen s -> "The pause menu is open. Use close_screen to continue.";
            case OptionsScreen s -> settings;
            case OptionsSubScreen s -> settings;
            case PackSelectionScreen s -> settings;
            case ShareToLanScreen s -> "Opening the world to others is the player's decision.";
            case RealmsScreen s -> "Realms belong to the player's account, so they are up to the player.";
            case ConfirmLinkScreen s -> "The game asks whether to open a link outside of it. Only the player may decide that.";
            case AbstractCommandBlockEditScreen s -> "Command blocks can run any command, so only the player may edit them.";
            case StructureBlockEditScreen s -> "Only the player may edit structure blocks.";
            case JigsawBlockEditScreen s -> "Only the player may edit jigsaw blocks.";
            case SocialInteractionsScreen s -> "Blocking and reporting people is up to the player.";
            case AbstractReportScreen<?> s -> "Reporting people is up to the player.";
            case ChatSelectionScreen s -> "Reporting people is up to the player.";
            default -> null;
        };
    }

    /** Many screens stop the time in singleplayer, so commands and chat would do nothing until they close. */
    public static void requireRunning(Minecraft mc) throws ToolException {
        if (mc.isPaused() && mc.screen != null)
            throw new ToolException("The game is paused while " + (mc.screen instanceof PauseScreen ? "the pause menu" : name(mc.screen)) + " is open. Call close_screen first.");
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
