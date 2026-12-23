package io.github.hazelcaffe.endermcp.adapter.create;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What Create and its add-ons explain about their machines: the texts of the ponder scenes and the item tooltips. */
final class Manual {
    private static final Pattern PONDER = Pattern.compile("([a-z0-9_-]+)\\.ponder\\.(.+)\\.(header|text_(\\d+))");
    private static final Pattern TOOLTIP = Pattern.compile("(?:block|item)\\.([a-z0-9_-]+)\\.([a-z0-9_]+)\\.tooltip(?:\\.(summary|condition\\d+|behaviour\\d+))?");

    private static final class Page {
        final String id;
        final String kind;
        String title = "";
        final Map<Integer, String> lines = new TreeMap<>();

        Page(String id, String kind) {
            this.id = id;
            this.kind = kind;
        }

        String text() { return String.join(" ", lines.values()); }
    }

    private Manual() {}

    static JsonElement search(ToolCall call) throws Exception {
        String[] words = call.string("search", "").toLowerCase(Locale.ROOT).replace("create:", "").replaceAll("[^\\p{L}\\p{N}]+", " ").strip().split(" ");
        if (words[0].isEmpty()) throw new AdapterException("Say what to look for, such as mechanical press.");
        record Hit(Page page, int score) {}
        List<Hit> hits = new ArrayList<>();
        // Some add-ons ship the same texts twice, under an old and a new mod ID.
        Set<String> seen = new HashSet<>();
        for (Page p : pages(call.minecraft()).values()) {
            String name = p.id.replaceAll("[_.:/-]", " ") + " " + p.title.toLowerCase(Locale.ROOT), text = p.text().toLowerCase(Locale.ROOT);
            int score = 0;
            boolean all = true;
            for (String w : words) {
                boolean inName = name.contains(w), inText = text.contains(w);
                score += (inName ? 10 : 0) + (inText ? 2 : 0);
                all &= inName || inText;
            }
            if (score > 0 && seen.add(p.title + p.text())) hits.add(new Hit(p, score + (all ? 50 : 0) - p.id.length() / 12));
        }
        hits.sort(Comparator.comparingInt(Hit::score).reversed().thenComparing(h -> h.page.id));
        int limit = call.integer("limit", 6);
        JsonArray list = new JsonArray();
        for (Hit h : hits.subList(0, Math.min(limit, hits.size())))
            list.add(Json.obj("about", h.page.id, "kind", h.page.kind, "title", h.page.title.isEmpty() ? null : h.page.title, "text", new ArrayList<>(h.page.lines.values())));
        if (list.isEmpty()) throw new AdapterException("Nothing found. Try fewer or other words, such as the name of the machine.");
        return Json.obj("pages", list, "found", hits.size());
    }

    private static Map<String, Page> pages(Minecraft mc) throws IOException {
        Map<String, Page> pages = new TreeMap<>();
        for (var e : mc.getResourceManager().listResourceStacks("lang", p -> p.getPath().equals("lang/en_us.json")).entrySet()) {
            for (var resource : e.getValue()) {
                try (var in = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
                    JsonElement json = JsonParser.parseReader(in);
                    if (json.isJsonObject()) read(json.getAsJsonObject(), pages);
                } catch (com.google.gson.JsonParseException x) {
                    // A broken language file of some other mod.
                }
            }
        }
        return pages;
    }

    private static void read(JsonObject lang, Map<String, Page> pages) {
        for (var e : lang.entrySet()) {
            if (!e.getValue().isJsonPrimitive()) continue;
            String text = e.getValue().getAsString();
            Matcher m = PONDER.matcher(e.getKey());
            if (m.matches()) {
                Page p = pages.computeIfAbsent("ponder " + m.group(1) + ":" + m.group(2), k -> new Page(m.group(1) + ":" + m.group(2), "scene"));
                if (m.group(4) == null) p.title = text;
                else p.lines.put(Integer.parseInt(m.group(4)), text);
                continue;
            }
            Matcher t = TOOLTIP.matcher(e.getKey());
            if (!t.matches()) continue;
            Page p = pages.computeIfAbsent("tooltip " + t.group(1) + ":" + t.group(2), k -> new Page(t.group(1) + ":" + t.group(2), "tooltip"));
            String part = t.group(3) == null ? "summary" : t.group(3);
            int n = part.equals("summary") ? 0 : 2 * Integer.parseInt(part.replaceAll("\\D", "")) - (part.startsWith("condition") ? 1 : 0);
            p.lines.put(n, part.startsWith("condition") ? text + ":" : text.replace("_", ""));
        }
    }
}
