package io.github.hazelcaffe.endermcp.adapter.ae2;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The guide book that comes with AE2 and its add-ons, for looking up how things work. */
final class Guide {
    private static final String FOLDER = "ae2guide";
    private static final int PAGE_SIZE = 8000;
    private static final Pattern TITLE = Pattern.compile("(?m)^\\s*title:\\s*(.+)$");

    private record Page(String id, String title, String text, String items) {}

    private Guide() {}

    static JsonElement read(ToolCall call) throws Exception {
        if (call.has("page") == call.has("search")) throw new AdapterException("Give either search or page.");
        List<Page> pages = pages(call.minecraft());
        if (pages.isEmpty()) throw new AdapterException("The guide isn't there.");
        return call.has("page") ? page(pages, call.string("page", ""), call.integer("offset", 0)) : search(pages, call.string("search", ""));
    }

    private static List<Page> pages(Minecraft mc) throws IOException {
        List<Page> out = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Resource> e : mc.getResourceManager().listResources(FOLDER, p -> p.getPath().endsWith(".md")).entrySet()) {
            String path = e.getKey().getPath().substring(FOLDER.length() + 1);
            // Translations are in folders such as _de_de.
            if (path.startsWith("_")) continue;
            String raw;
            try (var in = e.getValue().open()) {
                raw = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "");
            }
            String head = "", text = raw;
            int end = raw.startsWith("---") ? raw.indexOf("\n---", 3) : -1;
            if (end > 0) {
                head = raw.substring(3, end);
                text = raw.substring(raw.indexOf('\n', end + 1) + 1);
            }
            Matcher title = TITLE.matcher(head);
            out.add(new Page((e.getKey().getNamespace().equals("ae2") ? "" : e.getKey().getNamespace() + ":") + path.replaceFirst("\\.md$", ""),
                    title.find() ? title.group(1).strip() : path, plain(text), head));
        }
        return out;
    }

    /** Drops what only draws pictures. */
    private static String plain(String text) {
        return text.replaceAll("(?s)<(GameScene|RecipeFor|Recipe|BlockImage|ItemImage|FloatingImage|Row|Column|ItemGrid|CategoryIndex|SubPages)\\b[^>]*/>", "")
                .replaceAll("(?s)<GameScene\\b.*?</GameScene>", "").replaceAll("(?s)<ItemLink\\s+id=\"([^\"]+)\"\\s*/>", "$1").replaceAll("</?(Row|Column|ItemGrid)\\b[^>]*>", "")
                .replaceAll("!\\[[^]]*]\\([^)]*\\)", "").replaceAll("\n{3,}", "\n\n").strip();
    }

    private static JsonObject page(List<Page> pages, String id, int offset) throws AdapterException {
        for (Page p : pages) {
            if (!p.id.equalsIgnoreCase(id.replaceFirst("\\.md$", "").replaceFirst("^ae2:", ""))) continue;
            int from = Math.min(offset, p.text.length()), to = Math.min(from + PAGE_SIZE, p.text.length());
            return Json.obj("page", p.id, "title", p.title, "text", p.text.substring(from, to), "next_offset", to < p.text.length() ? to : null);
        }
        throw new AdapterException("There is no page '" + id + "'. Search first.");
    }

    private static JsonObject search(List<Page> pages, String query) {
        String[] words = query.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}_ ]+", " ").strip().split("\\s+");
        record Hit(Page page, int score) {}
        List<Hit> hits = new ArrayList<>();
        for (Page p : pages) {
            String title = p.title.toLowerCase(Locale.ROOT), text = p.text.toLowerCase(Locale.ROOT), items = p.items.toLowerCase(Locale.ROOT);
            int score = 0, found = 0;
            for (String w : words) {
                int n = 0;
                for (int i = text.indexOf(w); i >= 0 && n < 10; i = text.indexOf(w, i + w.length())) n++;
                if (title.contains(w)) n += 25;
                if (items.contains(w)) n += 8;
                score += n;
                if (n > 0) found++;
            }
            if (found > 0) hits.add(new Hit(p, score + found * 30));
        }
        hits.sort(Comparator.comparingInt(Hit::score).reversed());
        JsonArray list = new JsonArray();
        for (Hit h : hits.subList(0, Math.min(8, hits.size()))) {
            int at = -1;
            for (String w : words) if (at < 0) at = h.page.text.toLowerCase(Locale.ROOT).indexOf(w);
            int from = Math.max(0, at - 80);
            list.add(Json.obj("page", h.page.id, "title", h.page.title, "extract", h.page.text.substring(from, Math.min(h.page.text.length(), from + 240)).replaceAll("\\s+", " ")));
        }
        return Json.obj("pages", list, "found", hits.size());
    }
}
