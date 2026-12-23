package io.github.hazelcaffe.endermcp.game;

import com.google.common.collect.MapMaker;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.act.Clicks;
import io.github.hazelcaffe.endermcp.mixin.AbstractContainerScreenAccessor;
import io.github.hazelcaffe.endermcp.mixin.AbstractSelectionListAccessor;
import io.github.hazelcaffe.endermcp.mixin.TooltipAccessor;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractScrollWidget;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads any screen made of slots, widgets and text, whichever mod it comes from. */
public final class ScreenReader {
    private static final int MAX_WIDGETS = 120;
    private static final int MAX_TEXTS = 100;
    private static final int KNOWN = 600;

    /** A widget with its place on the screen, in GUI coordinates. */
    public record Found(String id, String type, String label, GuiEventListener widget, double x, double y, double width, double height, boolean enabled, boolean onScreen) {
        public double centerX() { return x + width / 2; }

        public double centerY() { return y + height / 2; }

        boolean covers(TextCapture.Piece p) { return p.x() >= x - 1 && p.x() < x + width && p.y() >= y - 1 && p.y() < y + height; }

        String signature() { return type + "|" + label + "|" + (int) x + "|" + (int) y; }
    }

    private static final Map<GuiEventListener, String> IDS = new MapMaker().weakKeys().makeMap();
    /** What each ID stood for, to find it again when a mod makes new widget objects all the time. */
    private static final Map<String, String> SIGNATURES = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > KNOWN; }
    };
    private static int nextId = 1;

    private ScreenReader() {}

    // ---- widgets ----

    public static List<Found> widgets(Screen screen) {
        List<Found> out = new ArrayList<>();
        collect(screen, screen, out, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
        return out;
    }

    private static void collect(Screen screen, ContainerEventHandler parent, List<Found> out, Set<Object> seen, int depth) {
        if (depth > 8) return;
        for (GuiEventListener child : List.copyOf(parent.children())) {
            if (child == null || !seen.add(child) || out.size() >= 500) continue;
            if (child instanceof AbstractSelectionList<?> list) {
                entries(screen, list, out, seen, depth);
                continue;
            }
            if (child instanceof AbstractWidget w) {
                if (!w.visible) continue;
                if (!(w instanceof AbstractStringWidget)) add(screen, out, w, type(w), w.getMessage().getString(), w.getX(), w.getY(), w.getWidth(), w.getHeight(), w.active, true);
            } else if (!(child instanceof ContainerEventHandler)) {
                var r = child.getRectangle();
                if (r.width() > 0 && r.height() > 0) add(screen, out, child, "widget", "", r.left(), r.top(), r.width(), r.height(), true, true);
            }
            if (child instanceof ContainerEventHandler c) collect(screen, c, out, seen, depth + 1);
        }
    }

    private static void entries(Screen screen, AbstractSelectionList<?> list, List<Found> out, Set<Object> seen, int depth) {
        AbstractSelectionListAccessor a = (AbstractSelectionListAccessor) list;
        List<? extends GuiEventListener> rows = list.children();
        for (int i = 0; i < rows.size() && out.size() < 500; i++) {
            GuiEventListener row = rows.get(i);
            if (!seen.add(row)) continue;
            double top = a.endermcp$rowTop(i), height = a.endermcp$rowHeight();
            boolean visible = top + height / 2 >= list.getY() && top + height / 2 < list.getY() + list.getHeight();
            add(screen, out, row, "list_entry", "", list.getRowLeft(), top, list.getRowWidth(), height, true, visible);
            if (visible && row instanceof ContainerEventHandler c) collect(screen, c, out, seen, depth + 1);
        }
    }

    private static void add(Screen screen, List<Found> out, GuiEventListener w, String type, String label, double x, double y, double width, double height, boolean enabled, boolean onScreen) {
        boolean inside = x + width / 2 >= 0 && y + height / 2 >= 0 && x + width / 2 < screen.width && y + height / 2 < screen.height;
        String id = IDS.computeIfAbsent(w, k -> "w" + nextId++);
        Found f = new Found(id, type, label, w, x, y, width, height, enabled, onScreen && inside);
        SIGNATURES.put(id, f.signature());
        out.add(f);
    }

    private static String type(AbstractWidget w) {
        return switch (w) {
            case EditBox b -> "text_field";
            case Checkbox c -> "checkbox";
            case AbstractSliderButton s -> "slider";
            case AbstractButton b -> "button";
            case AbstractScrollWidget s -> "scroll_area";
            default -> "widget";
        };
    }

    /** The widget with this ID, or the one that took its place, or null. */
    public static Found find(Screen screen, String id) {
        String signature = SIGNATURES.get(id);
        List<Found> all = widgets(screen);
        for (Found f : all) if (f.id.equals(id)) return f;
        Found same = null;
        for (Found f : all) {
            if (!f.signature().equals(signature)) continue;
            if (same != null) return null;
            same = f;
        }
        return same;
    }

    // ---- everything ----

    public static JsonObject read(Minecraft mc, Screen screen, ScreenView view, List<TextCapture.Piece> texts) {
        JsonObject o = Json.obj("screen", Screens.name(screen), "screen_id", Screens.id(screen), "title_untrusted", clean(screen.getTitle().getString()),
                "width", view.width(), "height", view.height());
        String problem = Screens.inputProblem(screen);
        if (problem != null) Json.put(o, "read_only", problem);
        List<Found> widgets = widgets(screen);
        List<TextCapture.Piece> left = new ArrayList<>(texts);
        if (screen instanceof AbstractContainerScreen<?> c) slots(c, view, o, left);
        if (!widgets.isEmpty()) o.add("widgets", widgets(widgets, screen, view, left));
        if (!left.isEmpty()) o.add("text_untrusted", texts(left, view, o));
        return o;
    }

    private static void slots(AbstractContainerScreen<?> screen, ScreenView view, JsonObject o, List<TextCapture.Piece> texts) {
        AbstractContainerMenu menu = screen.getMenu();
        AbstractContainerScreenAccessor a = (AbstractContainerScreenAccessor) screen;
        JsonArray container = new JsonArray(), player = new JsonArray(), equipment = new JsonArray();
        List<Integer> emptyContainer = new ArrayList<>(), emptyPlayer = new ArrayList<>(), emptyEquipment = new ArrayList<>();
        JsonArray shown = new JsonArray();
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            double x = a.endermcp$left() + s.x, y = a.endermcp$top() + s.y;
            // Some mods hide slots by moving them far away.
            if (!s.isActive() || !view.contains(view.toImage(x + 8), view.toImage(y + 8))) continue;
            // The count and other small signs on the item.
            texts.removeIf(p -> p.x() >= x - 8 && p.x() < x + 18 && p.y() >= y - 1 && p.y() < y + 18 && p.text().strip().length() <= 5 && p.text().strip().matches("[0-9.,]+[kKmMbB]?"));
            if (s.index != i) {
                // Added by the screen alone. The server doesn't know it, so click_slot can't use it.
                if (s.hasItem()) shown.add(at(Describe.stack(s.getItem()), view, x, y));
                continue;
            }
            boolean mine = Clicks.isPlayerSlot(s), worn = !mine && s.container instanceof Inventory;
            if (!s.hasItem()) {
                (mine ? emptyPlayer : worn ? emptyEquipment : emptyContainer).add(s.index);
                continue;
            }
            JsonObject slot = Json.obj("slot", s.index);
            Describe.stack(s.getItem()).entrySet().forEach(e -> slot.add(e.getKey(), e.getValue()));
            if (!mine && !worn) at(slot, view, x, y);
            (mine ? player : worn ? equipment : container).add(slot);
        }
        group(o, "container", container, emptyContainer);
        group(o, "player", player, emptyPlayer);
        group(o, "equipment", equipment, emptyEquipment);
        if (!shown.isEmpty()) o.add("shown_without_slot", shown);
        if (!menu.getCarried().isEmpty()) o.add("cursor", Describe.stack(menu.getCarried()));
        if (menu instanceof AbstractFurnaceMenu f) Json.put(o, "furnace", Json.obj("burning", f.isLit(), "progress_percent", Math.round(f.getBurnProgress() * 100)));
        if (menu instanceof MerchantMenu m) trades(m, o);
    }

    private static JsonObject at(JsonObject slot, ScreenView view, double x, double y) {
        Json.put(slot, "x", view.toImage(x + 8));
        Json.put(slot, "y", view.toImage(y + 8));
        return slot;
    }

    private static void group(JsonObject o, String name, JsonArray filled, List<Integer> empty) {
        if (filled.isEmpty() && empty.isEmpty()) return;
        o.add(name, Json.obj("slots", filled, "empty_slots", empty.isEmpty() ? null : ranges(empty)));
    }

    /** 1, 2, 3, 7 becomes "1-3,7". */
    static String ranges(List<Integer> numbers) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < numbers.size(); i++) {
            int start = numbers.get(i);
            while (i + 1 < numbers.size() && numbers.get(i + 1) == numbers.get(i) + 1) i++;
            sb.append(sb.isEmpty() ? "" : ",").append(start);
            if (numbers.get(i) != start) sb.append('-').append(numbers.get(i));
        }
        return sb.toString();
    }

    private static void trades(MerchantMenu menu, JsonObject o) {
        JsonArray list = new JsonArray();
        int i = 0;
        for (MerchantOffer offer : menu.getOffers()) {
            JsonArray costs = new JsonArray();
            costs.add(offer.getCostA().getCount() + "x " + Describe.id(offer.getCostA().getItem()));
            if (!offer.getCostB().isEmpty()) costs.add(offer.getCostB().getCount() + "x " + Describe.id(offer.getCostB().getItem()));
            JsonObject t = Json.obj("trade", ++i, "costs", costs, "gives", Describe.stack(offer.getResult()));
            if (offer.isOutOfStock()) Json.put(t, "sold_out", true);
            list.add(t);
        }
        if (list.isEmpty()) return;
        o.add("trades", list);
        Json.put(o, "trades_note", "The unlabelled buttons on the left select trades 1 to 7 from top to bottom. Scroll there for more. Then take the result from slot 2.");
    }

    private static JsonArray widgets(List<Found> widgets, Screen screen, ScreenView view, List<TextCapture.Piece> texts) {
        JsonArray list = new JsonArray();
        int hidden = 0;
        for (Found f : widgets) {
            if (!f.onScreen || list.size() >= MAX_WIDGETS) {
                hidden++;
                continue;
            }
            JsonObject w = Json.obj("id", f.id, "type", f.type);
            StringBuilder label = new StringBuilder(f.label);
            // List entries and some buttons have no label of their own, but draw one.
            for (TextCapture.Piece p : List.copyOf(texts)) {
                if (!f.covers(p)) continue;
                boolean known = f.label.contains(p.text().strip()) || f.widget instanceof EditBox;
                if (!known && f.label.isBlank()) label.append(label.isEmpty() ? "" : " | ").append(p.text().strip());
                if (known || f.label.isBlank()) texts.remove(p);
            }
            if (!label.toString().isBlank()) Json.put(w, "label_untrusted", clean(label.toString()));
            // Many mods add buttons that are only a picture. The name of their class often tells what they are.
            else if (!f.widget.getClass().getName().startsWith("net.minecraft.") && f.widget.getClass().getSimpleName().length() > 3) Json.put(w, "made_by", f.widget.getClass().getSimpleName());
            if (f.widget instanceof EditBox box) Json.put(w, "value_untrusted", clean(box.getValue()));
            if (f.widget instanceof Checkbox box) Json.put(w, "checked", box.selected());
            if (f.widget instanceof AbstractWidget a && a.getTooltip() != null) {
                Component tip = ((TooltipAccessor) a.getTooltip()).endermcp$message();
                if (tip != null && !tip.getString().equals(f.label)) Json.put(w, "tooltip_untrusted", clean(tip.getString()));
            }
            if (!f.enabled) Json.put(w, "enabled", false);
            if (f.widget.isFocused()) Json.put(w, "focused", true);
            Json.put(w, "x", view.toImage(f.centerX()));
            Json.put(w, "y", view.toImage(f.centerY()));
            list.add(w);
        }
        if (hidden > 0) list.add(Json.obj("note", hidden + " more are out of view. Scroll with click_at to see them."));
        return list;
    }

    private static JsonArray texts(List<TextCapture.Piece> texts, ScreenView view, JsonObject o) {
        JsonArray list = new JsonArray();
        Set<String> seen = new java.util.HashSet<>();
        for (TextCapture.Piece p : texts) {
            String t = clean(p.text());
            int x = view.toImage(p.x() + p.width() / 2), y = view.toImage(p.y() + 4);
            if (t.isBlank() || !view.contains(x, y) || !seen.add(t + "@" + x + "," + y)) continue;
            if (list.size() >= MAX_TEXTS) {
                Json.put(o, "text_cut", true);
                break;
            }
            list.add(Json.obj("text", t, "x", x, "y", y));
        }
        return list;
    }

    private static String clean(String s) { return Json.untrusted(s).strip(); }

    public static JsonArray tooltip(Minecraft mc, ItemStack stack) {
        JsonArray lines = new JsonArray();
        for (Component c : Screen.getTooltipFromItem(mc, stack)) if (!c.getString().isBlank()) lines.add(clean(c.getString()));
        return lines;
    }
}
