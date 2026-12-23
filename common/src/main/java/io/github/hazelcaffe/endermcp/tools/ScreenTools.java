package io.github.hazelcaffe.endermcp.tools;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.game.ScreenReader;
import io.github.hazelcaffe.endermcp.game.ScreenReader.Found;
import io.github.hazelcaffe.endermcp.game.ScreenView;
import io.github.hazelcaffe.endermcp.game.Screens;
import io.github.hazelcaffe.endermcp.game.TextCapture;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;
import io.github.hazelcaffe.endermcp.mixin.AbstractContainerScreenAccessor;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import io.github.hazelcaffe.endermcp.task.MoveItemsTask;
import io.github.hazelcaffe.endermcp.tool.Args;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.Tool;
import io.github.hazelcaffe.endermcp.tool.Tool.Access;
import io.github.hazelcaffe.endermcp.tool.ToolContext;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Tools that read and use whatever screen is open. */
final class ScreenTools {
    private static final java.util.Set<String> VANILLA_CATEGORIES = java.util.Set.of(KeyMapping.CATEGORY_MOVEMENT, KeyMapping.CATEGORY_MISC, KeyMapping.CATEGORY_MULTIPLAYER, KeyMapping.CATEGORY_GAMEPLAY, KeyMapping.CATEGORY_INVENTORY, KeyMapping.CATEGORY_INTERFACE, KeyMapping.CATEGORY_CREATIVE);
    /** How long to wait after an input, so the result shows its effect. */
    private static final long SETTLE_MS = 200;
    private static final String SAME_SCREEN = "The screen_id from read_screen. If given, nothing happens when another screen is open by now.";

    private ScreenTools() {}

    static void register(ToolRegistry tools) {
        tools.add(new Tool("read_screen", "Read screen",
                "Read the open screen: slots with items, buttons, text fields, lists, tooltips and all visible text. Works for containers and most screens of any mod. "
                        + "x and y are positions for click_at, the same as in a screenshot. If a screen shows things as pictures only, use screenshot. Give slot to read the full tooltip of an item.",
                Schema.object().prop("slot", Schema.integer("Only the tooltip and details of the item in this slot.").range(0, 10_000)),
                Access.SEE, ScreenTools::read));

        tools.add(new Tool("click_slot", "Click slot",
                "Click an inventory slot of the open container screen, as with the mouse. To move items, move_items is easier.",
                Schema.object()
                        .require("slot", Schema.integer("Slot number from read_screen.").range(0, 10_000))
                        .prop("action", Schema.string("left takes or puts a whole stack, right takes half or puts one, shift moves the stack to the other side, double collects all of the kind on the cursor, swap exchanges with a hotbar slot, drop_one and drop_stack throw on the ground, middle copies in creative mode.")
                                .oneOf("left", "right", "shift", "double", "swap", "drop_one", "drop_stack", "middle").defaults("left"))
                        .prop("hotbar", Schema.integer("Hotbar slot 0 to 8 for swap.").range(0, 8).defaults(0))
                        .prop("screen_id", Schema.string(SAME_SCREEN).length(1, 20)),
                Access.ACT, ScreenTools::clickSlot));

        tools.add(new Tool("move_items", "Move items",
                "Move items between the player's inventory and the open container, by item or by slot. Moves exactly the number asked for and reports how many went." + TaskTools.TASK_NOTE,
                Schema.object()
                        .prop("item", Schema.string("Item ID or #tag to move. Leave out if from_slot is given.").length(1, 200))
                        .prop("from_slot", Schema.integer("Take from this slot only.").range(0, 10_000))
                        .prop("count", Schema.integer("How many to move. Leave out for all.").range(1, 100_000))
                        .prop("to", Schema.string("Where to. Not needed with to_slot.").oneOf("container", "player"))
                        .prop("to_slot", Schema.integer("Put them into this slot, such as the fuel slot of a machine.").range(0, 10_000)),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> moveItems(mc, args, ctx.mod()))));

        tools.add(new Tool("click_button", "Click button",
                "Click a button, text field, checkbox or list entry of the open screen.",
                Schema.object()
                        .prop("id", Schema.string("Widget ID from read_screen, such as w3.").length(1, 20))
                        .prop("text", Schema.string("The label instead of an ID. Must fit exactly one widget.").length(1, 200))
                        .prop("button", mouseButton()),
                Access.ACT, ScreenTools::clickButton));

        tools.add(new Tool("type_text", "Type text",
                "Type into a text field of the open screen, or into screens such as signs and books that take text directly.",
                Schema.object()
                        .require("text", Schema.string("What to type. A line break presses Enter.").length(0, 2000))
                        .prop("field", Schema.string("Widget ID of the text field. Leave out to use the focused one, or the only one.").length(1, 20))
                        .prop("clear", Schema.bool("Remove what is in the field first.").defaults(true))
                        .prop("enter", Schema.bool("Press Enter afterwards.").defaults(false)),
                Access.ACT, ScreenTools::typeText));

        tools.add(new Tool("press_key", "Press key",
                "Press a key. In a screen it goes to the screen. In the world it works like the player's keyboard, for example key.inventory to open the inventory, or the key of another mod. Chat, commands and EnderMCP's own keys can't be pressed.",
                Schema.object()
                        .require("key", Schema.string("A key name such as e, enter, escape, tab, up, page.down, f5, left.shift, or a key binding ID such as key.inventory or key.jei.showRecipe.").length(1, 200))
                        .prop("modifiers", Schema.array(Schema.string("Held together with the key.").oneOf("shift", "ctrl", "alt"), "Modifier keys.").items(1, 3))
                        .prop("hold_seconds", Schema.number("How long to hold it in the world.").range(0, 10).defaults(0)),
                Access.ACT, ScreenTools::pressKey));

        tools.add(new Tool("click_at", "Click at",
                "Use the mouse at a pixel of the last screenshot, for screens whose parts read_screen can't list. Take a screenshot first, and a new one whenever the screen changed.",
                Schema.object()
                        .require("x", Schema.integer("Pixels from the left edge of the screenshot.").range(0, 20_000))
                        .require("y", Schema.integer("Pixels from the top edge of the screenshot.").range(0, 20_000))
                        .prop("action", Schema.string("hover only moves the pointer there, so that the next screenshot shows the tooltip. drag goes to to_x and to_y.").oneOf("click", "double_click", "hover", "scroll", "drag").defaults("click"))
                        .prop("button", mouseButton())
                        .prop("scroll", Schema.integer("Notches of the mouse wheel for scroll. Negative is down.").range(-50, 50).defaults(-3))
                        .prop("to_x", Schema.integer("Where a drag ends.").range(0, 20_000))
                        .prop("to_y", Schema.integer("Where a drag ends.").range(0, 20_000))
                        .prop("modifiers", Schema.array(Schema.string("Held while clicking.").oneOf("shift", "ctrl", "alt"), "Modifier keys.").items(1, 3)),
                Access.ACT, ScreenTools::clickAt));

        tools.add(new Tool("close_screen", "Close screen", "Close the open screen, or the pause menu. Gets the player out of bed.",
                Schema.object(), Access.ACT, ScreenTools::close));

        tools.add(new Tool("send_chat", "Send chat",
                "Say something in the game's chat. Everyone on the server can read it, so only do this when the user wants it. Not for commands: use run_command.",
                Schema.object().require("message", Schema.string("The message, one line.").length(1, 256)),
                Access.ACT, ScreenTools::chat));
    }

    private static Schema mouseButton() { return Schema.string("Mouse button.").oneOf("left", "right", "middle").defaults("left"); }

    private static int button(Args args) {
        return switch (args.str("button", "left")) {
            case "right" -> 1;
            case "middle" -> 2;
            default -> 0;
        };
    }

    // ---- reading ----

    private static ToolResult read(Args args, ToolContext ctx) throws ToolException {
        if (args.has("slot")) return ToolResult.json(ctx.onClient(mc -> {
            Slot s = slot(container(mc), args.integer("slot"));
            if (!s.hasItem()) return Json.obj("slot", s.index, "empty", true);
            JsonObject o = Json.obj("slot", s.index);
            Describe.stack(s.getItem()).entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
            o.add("tooltip_untrusted", ScreenReader.tooltip(mc, s.getItem()));
            return o;
        }));
        CompletableFuture<List<TextCapture.Piece>> text = ctx.onClient(mc -> mc.screen == null ? null : ctx.mod().text().next());
        if (text == null) return ToolResult.json(Json.obj("screen", "none", "note", "No screen is open. Use interact_block to open a container, or press_key key.inventory for the inventory."));
        List<TextCapture.Piece> pieces = null;
        try {
            pieces = text.get(3, TimeUnit.SECONDS);
        } catch (TimeoutException | ExecutionException e) {
            // The game isn't drawing. Slots and widgets can still be read.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolException("The request was interrupted.");
        }
        List<TextCapture.Piece> drawn = pieces;
        return ToolResult.json(ctx.onClient(mc -> {
            if (mc.screen == null) throw new ToolException("The screen was closed just now.");
            ctx.mod().seen(mc);
            ScreenView view = ScreenView.of(mc, ctx.mod().config().screenshotMaxSize);
            JsonObject o = ScreenReader.read(mc, mc.screen, view, drawn == null ? List.of() : drawn);
            Adapters.read(mc.screen, view, o);
            if (drawn == null) Json.put(o, "note", "The game isn't drawing right now, so the text is missing.");
            return o;
        }));
    }

    // ---- helpers ----

    /** The open screen, if the AI may use it. */
    private static Screen usable(Minecraft mc, EnderMcp mod) throws ToolException {
        mod.playerControl().requireIdle();
        if (mc.screen == null) throw new ToolException("No screen is open. Use interact_block to open a container, or press_key key.inventory for the inventory.");
        String problem = Screens.inputProblem(mc.screen);
        if (problem != null) throw new ToolException(problem);
        return mc.screen;
    }

    private static AbstractContainerScreen<?> container(Minecraft mc) throws ToolException {
        if (mc.screen instanceof AbstractContainerScreen<?> c) return c;
        throw new ToolException("No container is open. Open one with interact_block, or the player's own inventory with press_key key.inventory.");
    }

    private static Slot slot(AbstractContainerScreen<?> screen, int index) throws ToolException {
        AbstractContainerMenu menu = screen.getMenu();
        if (index >= menu.slots.size()) throw new ToolException("This screen has slots 0 to " + (menu.slots.size() - 1) + ".");
        Slot s = menu.getSlot(index);
        if (!s.isActive()) throw new ToolException("Slot " + index + " can't be used right now.");
        return s;
    }

    @FunctionalInterface
    private interface Input { void run(Minecraft mc, Screen screen) throws Exception; }

    /** Makes one input in the open screen with all protections on, and tells what is open afterwards. */
    private static JsonObject input(ToolContext ctx, Input input) throws ToolException {
        String blocked = ctx.onClient(mc -> {
            Screen screen = usable(mc, ctx.mod());
            return AiScope.run(() -> input.run(mc, screen));
        });
        return after(ctx, blocked);
    }

    private static JsonObject after(ToolContext ctx, String blocked) throws ToolException {
        if (blocked != null) throw new ToolException("EnderMCP blocked " + blocked + ".");
        try {
            Thread.sleep(SETTLE_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ctx.onClient(ScreenTools::summary);
    }

    private static JsonObject summary(Minecraft mc) {
        JsonObject o = Json.obj("open_screen", mc.screen == null ? "none" : Screens.name(mc.screen), "screen_id", mc.screen == null ? null : Screens.id(mc.screen));
        if (mc.screen instanceof AbstractContainerScreen<?> c && !c.getMenu().getCarried().isEmpty()) o.add("cursor", Describe.stack(c.getMenu().getCarried()));
        return o;
    }

    private static int modifiers(Args args) {
        int m = 0;
        for (String s : args.strings("modifiers")) m |= switch (s) {
            case "shift" -> GLFW.GLFW_MOD_SHIFT;
            case "ctrl" -> GLFW.GLFW_MOD_CONTROL;
            default -> GLFW.GLFW_MOD_ALT;
        };
        return m;
    }

    // ---- slots ----

    private static ToolResult clickSlot(Args args, ToolContext ctx) throws ToolException {
        int index = args.integer("slot");
        JsonObject o = input(ctx, (mc, screen) -> {
            AbstractContainerScreen<?> c = container(mc);
            if (args.has("screen_id") && !args.str("screen_id").equals(Screens.id(screen))) throw new ToolException("Another screen is open now. Call read_screen again.");
            Slot s = slot(c, index);
            int button = 0;
            ClickType type = ClickType.PICKUP;
            switch (args.str("action", "left")) {
                case "right" -> button = 1;
                case "shift" -> type = ClickType.QUICK_MOVE;
                case "double" -> type = ClickType.PICKUP_ALL;
                case "swap" -> { type = ClickType.SWAP; button = args.integer("hotbar", 0); }
                case "drop_one" -> type = ClickType.THROW;
                case "drop_stack" -> { type = ClickType.THROW; button = 1; }
                case "middle" -> { type = ClickType.CLONE; button = 2; }
                default -> { }
            }
            if (type == ClickType.THROW && !c.getMenu().getCarried().isEmpty()) throw new ToolException("The cursor holds an item. Put it down first.");
            ((AbstractContainerScreenAccessor) c).endermcp$clickSlot(s, s.index, button, type);
        });
        ctx.onClient(mc -> {
            if (mc.screen instanceof AbstractContainerScreen<?> c && index < c.getMenu().slots.size()) {
                Slot s = c.getMenu().getSlot(index);
                o.add("slot_now", s.hasItem() ? Describe.stack(s.getItem()) : Json.of("empty"));
            }
            return null;
        });
        return ToolResult.json(o);
    }

    private static MoveItemsTask moveItems(Minecraft mc, Args args, EnderMcp mod) throws ToolException {
        Screen screen = usable(mc, mod);
        AbstractContainerScreen<?> c = container(mc);
        AbstractContainerMenu menu = c.getMenu();
        if (args.has("item") == args.has("from_slot")) throw new ToolException("Give either item or from_slot.");
        Slot from = args.has("from_slot") ? slot(c, args.integer("from_slot")) : null, to = args.has("to_slot") ? slot(c, args.integer("to_slot")) : null;
        if (from != null && !from.hasItem()) throw new ToolException("Slot " + from.index + " is empty.");
        boolean toPlayer;
        if (to != null) toPlayer = io.github.hazelcaffe.endermcp.act.Clicks.isPlayerSlot(to);
        else if (args.has("to")) toPlayer = args.str("to").equals("player");
        else if (from != null) toPlayer = !io.github.hazelcaffe.endermcp.act.Clicks.isPlayerSlot(from);
        else throw new ToolException("Say where to: to or to_slot.");
        String what = from != null ? Describe.id(from.getItem().getItem()) : args.str("item");
        var match = Ids.items(List.of(what));
        return new MoveItemsTask(mod, menu, match.label(), match, from == null ? null : from.index, to == null ? null : to.index, toPlayer, args.integer("count", Integer.MAX_VALUE));
    }

    // ---- widgets ----

    private static Found widget(Screen screen, Args args) throws ToolException {
        if (args.has("id") == args.has("text")) throw new ToolException("Give either id or text.");
        Found f;
        if (args.has("id")) f = ScreenReader.find(screen, args.str("id"));
        else {
            List<Found> fits = new ArrayList<>();
            for (Found w : ScreenReader.widgets(screen)) if (w.label().strip().equalsIgnoreCase(args.str("text").strip())) fits.add(w);
            if (fits.size() > 1) throw new ToolException(fits.size() + " widgets have this label. Use the id from read_screen.");
            f = fits.isEmpty() ? null : fits.getFirst();
        }
        if (f == null) throw new ToolException("There is no such widget on this screen. Call read_screen to see what is there now.");
        if (!f.onScreen()) throw new ToolException("It is scrolled out of view. Scroll the list with click_at first.");
        if (!f.enabled()) throw new ToolException("This " + f.type() + " is disabled right now.");
        return f;
    }

    private static ToolResult clickButton(Args args, ToolContext ctx) throws ToolException {
        return ToolResult.json(input(ctx, (mc, screen) -> {
            Found f = widget(screen, args);
            ctx.mod().input().click(mc, f.centerX(), f.centerY(), button(args), 0, 1);
        }));
    }

    private static ToolResult typeText(Args args, ToolContext ctx) throws ToolException {
        String text = args.str("text").replace("\r\n", "\n");
        for (int i = 0; i < text.length(); i++)
            if (text.charAt(i) != '\n' && (Character.isISOControl(text.charAt(i)) || text.charAt(i) == '\u00A7')) throw new ToolException("The text has characters that can't be typed.");
        JsonObject o = input(ctx, (mc, screen) -> {
            Found field = null;
            if (args.has("field")) {
                field = ScreenReader.find(screen, args.str("field"));
                if (field == null) throw new ToolException("There is no such field on this screen. Call read_screen again.");
                if (!field.enabled() || !field.onScreen()) throw new ToolException("This field can't be used right now.");
            } else {
                List<Found> fields = ScreenReader.widgets(screen).stream().filter(w -> w.widget() instanceof EditBox && w.enabled() && w.onScreen()).toList();
                boolean focused = fields.stream().anyMatch(w -> w.widget().isFocused());
                if (!focused && fields.size() == 1) field = fields.getFirst();
                else if (!focused && fields.size() > 1) throw new ToolException("There are several text fields. Say which one with field.");
            }
            if (field != null && !field.widget().isFocused()) ctx.mod().input().click(mc, field.centerX(), field.centerY(), 0, 0, 1);
            if (args.bool("clear", true) && mc.screen == screen && screen.getFocused() != null) {
                ctx.mod().input().key(mc, GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                if (mc.screen == screen) ctx.mod().input().key(mc, GLFW.GLFW_KEY_BACKSPACE, 0);
            }
            text.codePoints().forEach(c -> {
                // The screen may close or change in the middle, as after Enter. Don't type into another one.
                if (mc.screen != screen) return;
                if (c == '\n') ctx.mod().input().key(mc, GLFW.GLFW_KEY_ENTER, 0);
                else ctx.mod().input().type(mc, c);
            });
            if (args.bool("enter", false) && mc.screen == screen) ctx.mod().input().key(mc, GLFW.GLFW_KEY_ENTER, 0);
        });
        ctx.onClient(mc -> {
            if (mc.screen != null) for (Found w : ScreenReader.widgets(mc.screen)) if (w.widget() instanceof EditBox box && box.isFocused()) Json.put(o, "field_now_untrusted", Json.untrusted(box.getValue()));
            return null;
        });
        return ToolResult.json(o);
    }

    // ---- keys ----

    private static int key(Minecraft mc, String name) throws ToolException {
        String n = name.trim();
        for (KeyMapping k : mc.options.keyMappings) {
            if (!k.getName().equalsIgnoreCase(n)) continue;
            InputConstants.Key bound = InputConstants.getKey(k.saveString());
            if (k.isUnbound()) throw new ToolException("The player has no key for " + k.getName() + ". Ask them to set one in the controls menu.");
            if (bound.getType() != InputConstants.Type.KEYSYM) throw new ToolException(k.getName() + " is on a mouse button. Use use_item, attack or another tool instead.");
            return bound.getValue();
        }
        String low = n.toLowerCase(Locale.ROOT).replace(' ', '.').replace('_', '.');
        String plain = switch (low) {
            case "esc" -> "escape";
            case "return" -> "enter";
            case "shift", "sneak" -> "left.shift";
            case "ctrl", "control" -> "left.control";
            case "alt" -> "left.alt";
            case "pageup" -> "page.up";
            case "pagedown" -> "page.down";
            case "del" -> "delete";
            case "spacebar" -> "space";
            default -> low;
        };
        try {
            InputConstants.Key k = InputConstants.getKey(plain.startsWith("key.keyboard.") ? plain : "key.keyboard." + plain);
            if (k.getValue() > 0) return k.getValue();
        } catch (IllegalArgumentException e) {
            // Not a key name either.
        }
        List<String> similar = new ArrayList<>();
        for (KeyMapping k : mc.options.keyMappings) if (similar.size() < 8 && k.getName().toLowerCase(Locale.ROOT).contains(low)) similar.add(k.getName());
        throw new ToolException("There is no key or key binding '" + name + "'." + (similar.isEmpty() ? " Keys are named like e, enter, f5 or left.shift." : " Similar key bindings: " + String.join(", ", similar) + "."));
    }

    private static ToolResult pressKey(Args args, ToolContext ctx) throws ToolException {
        int mods = modifiers(args);
        String blocked = ctx.onClient(mc -> {
            ctx.mod().playerControl().requireIdle();
            int key = key(mc, args.str("key"));
            int scan = GLFW.glfwGetKeyScancode(key);
            for (KeyMapping k : new KeyMapping[]{ctx.mod().panicKey(), ctx.mod().resumeKey()}) if (k.matches(key, scan)) throw new ToolException("This key belongs to EnderMCP's safety controls. Only the player may press it.");
            if (key == GLFW.GLFW_KEY_B && (mods & GLFW.GLFW_MOD_CONTROL) != 0) throw new ToolException("Ctrl+B turns the narrator on, which is the player's setting.");
            if (mc.options.keyFullscreen.matches(key, scan)) throw new ToolException("This key changes the window, which is up to the player.");
            if (mc.screen != null) {
                usable(mc, ctx.mod());
                return AiScope.run(() -> ctx.mod().input().key(mc, key, mods));
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) throw new ToolException("No screen is open that Escape could close.");
            for (KeyMapping k : new KeyMapping[]{mc.options.keyChat, mc.options.keyCommand}) if (k.matches(key, scan)) throw new ToolException("This key opens the chat. Use send_chat or run_command.");
            for (var reserved : Adapters.reservedKeys().entrySet()) if (isKey(mc, reserved.getKey(), key)) throw new ToolException(reserved.getValue() + " Only the player may press it.");
            return AiScope.run(() -> ctx.mod().input().hold(mc, key, mods, Math.max(2, (int) (args.number("hold_seconds", 0) * 20))));
        });
        JsonObject o = after(ctx, blocked);
        // Key bindings are handled a tick later, so this is only known now.
        String late = ctx.onClient(mc -> AiScope.takeBlockedLate());
        if (late != null) throw new ToolException("EnderMCP blocked " + late + ".");
        String shared = ctx.onClient(mc -> mc.screen == null ? sharedWith(mc, args.str("key")) : null);
        if (shared != null) Json.put(o, "note", "The player also uses this key for " + shared + ". If nothing happened, only that got it. Then ask the player to change one of the two in the controls menu.");
        // Some mods, such as Curios, only listen to their keys while the player is looking at the game.
        else if (ctx.onClient(mc -> mc.screen == null && !mc.isWindowActive() && isOfMod(mc, args.str("key"))))
            Json.put(o, "note", "The game window is in the background, and a few mods ignore their keys then. If nothing happened, look for a button in the inventory screen, or ask the player to press the key.");
        return ToolResult.json(o);
    }

    private static boolean isKey(Minecraft mc, String name, int key) {
        try {
            return key(mc, name) == key;
        } catch (ToolException e) {
            // The player has no key for it.
            return false;
        }
    }

    /** Another binding on the same key. Without NeoForge or Forge, Minecraft gives a key to only one of them. */
    private static String sharedWith(Minecraft mc, String name) {
        for (KeyMapping k : mc.options.keyMappings) {
            if (!k.getName().equalsIgnoreCase(name.trim())) continue;
            for (KeyMapping other : mc.options.keyMappings) if (other != k && k.same(other)) return other.getName();
        }
        return null;
    }

    private static boolean isOfMod(Minecraft mc, String key) {
        for (KeyMapping k : mc.options.keyMappings)
            if (k.getName().equalsIgnoreCase(key.trim())) return !VANILLA_CATEGORIES.contains(k.getCategory());
        return false;
    }

    // ---- pointer ----

    private static ToolResult clickAt(Args args, ToolContext ctx) throws ToolException {
        String action = args.str("action", "click");
        if (action.equals("drag") && !(args.has("to_x") && args.has("to_y"))) throw new ToolException("A drag needs to_x and to_y.");
        return ToolResult.json(input(ctx, (mc, screen) -> {
            if (!ctx.mod().isAsSeen(mc)) throw new ToolException("The screen or the window size changed since the last screenshot. Take a new one, then click.");
            ScreenView view = ScreenView.of(mc, ctx.mod().config().screenshotMaxSize);
            double x = gui(view, args.integer("x"), args.integer("y"), true), y = gui(view, args.integer("x"), args.integer("y"), false);
            int mods = modifiers(args);
            var in = ctx.mod().input();
            switch (action) {
                case "hover" -> in.point(mc, x, y);
                case "scroll" -> in.scroll(mc, x, y, args.integer("scroll", -3), mods);
                case "drag" -> in.drag(mc, x, y, gui(view, args.integer("to_x"), args.integer("to_y"), true), gui(view, args.integer("to_x"), args.integer("to_y"), false), button(args), mods);
                case "double_click" -> in.click(mc, x, y, button(args), mods, 2);
                default -> in.click(mc, x, y, button(args), mods, 1);
            }
        }));
    }

    private static double gui(ScreenView view, int x, int y, boolean horizontal) throws ToolException {
        if (!view.contains(x, y)) throw new ToolException("(" + x + ", " + y + ") is outside the screenshot, which is " + view.width() + "x" + view.height() + ".");
        return view.toGui(horizontal ? x : y);
    }

    private static ToolResult close(Args args, ToolContext ctx) throws ToolException {
        String blocked = ctx.onClient(mc -> {
            Screen s = mc.screen;
            if (s == null) return null;
            ctx.mod().playerControl().requireIdle();
            if (s instanceof PauseScreen) {
                mc.setScreen(null);
                return null;
            }
            if (s instanceof DeathScreen) throw new ToolException("The player is dead. Use click_button on the Respawn button.");
            if (s instanceof ChatScreen && !(s instanceof InBedChatScreen)) throw new ToolException("The player has the chat open and may be typing. Wait, or ask them to close it.");
            String problem = s instanceof InBedChatScreen ? null : Screens.inputProblem(s);
            if (problem != null) throw new ToolException(problem);
            return AiScope.run(s::onClose);
        });
        return ToolResult.json(after(ctx, blocked));
    }

    // ---- chat ----

    private static ToolResult chat(Args args, ToolContext ctx) throws ToolException {
        String message = org.apache.commons.lang3.StringUtils.normalizeSpace(args.str("message"));
        if (message.isEmpty()) throw new ToolException("The message is empty.");
        // Mods such as Baritone read commands from chat messages with their own first character.
        if (message.startsWith("/") || message.startsWith("#") || message.matches("[.!$%&;,+*^~\\\\-][A-Za-z].*"))
            throw new ToolException("Messages that look like commands aren't sent as chat. Use run_command for Minecraft commands.");
        for (int i = 0; i < message.length(); i++)
            if (Character.isISOControl(message.charAt(i)) || message.charAt(i) == '\u00A7') throw new ToolException("The message has characters that Minecraft doesn't allow in chat.");
        ctx.onClient(mc -> {
            Screens.requireRunning(mc);
            mc.player.connection.sendChat(message);
            return null;
        });
        return ToolResult.json(Json.obj("sent", message));
    }
}
