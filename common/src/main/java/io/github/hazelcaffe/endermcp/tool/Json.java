package io.github.hazelcaffe.endermcp.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.BlockPos;

import java.util.Collection;

/** Short helpers for compact results. */
public final class Json {
    /** Longest piece of game text that is passed on. */
    public static final int MAX_TEXT = 300;

    private Json() {}

    /** Builds an object from key, value pairs. Null values are left out. */
    public static JsonObject obj(Object... pairs) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) put(o, (String) pairs[i], pairs[i + 1]);
        return o;
    }

    public static void put(JsonObject o, String key, Object value) {
        if (value != null) o.add(key, of(value));
    }

    public static JsonElement of(Object value) {
        return switch (value) {
            case JsonElement e -> e;
            case Boolean b -> new JsonPrimitive(b);
            case Double d -> new JsonPrimitive(round(d));
            case Float f -> new JsonPrimitive(round(f));
            case Number n -> new JsonPrimitive(n);
            case BlockPos p -> pos(p);
            case Collection<?> c -> {
                JsonArray a = new JsonArray();
                for (Object x : c) a.add(of(x));
                yield a;
            }
            default -> new JsonPrimitive(value.toString());
        };
    }

    public static JsonArray pos(BlockPos p) {
        JsonArray a = new JsonArray(3);
        a.add(p.getX());
        a.add(p.getY());
        a.add(p.getZ());
        return a;
    }

    private static Number round(double d) {
        if (!Double.isFinite(d)) return 0;
        double r = Math.round(d * 100) / 100.0;
        return r == Math.rint(r) && Math.abs(r) < 1e15 ? (Number) (long) r : (Number) r;
    }

    /**
     * Cleans text that a player or server could have written. Put it only in fields whose name ends in
     * {@code _untrusted}, so the AI can tell it apart from what this mod says.
     */
    public static String untrusted(String text) {
        StringBuilder sb = new StringBuilder(Math.min(text.length(), MAX_TEXT));
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00A7' && i + 1 < text.length()) { i++; continue; }
            int type = Character.getType(c);
            if (type == Character.FORMAT || (Character.isISOControl(c) && c != '\n')) continue;
            if (sb.length() >= MAX_TEXT) return sb.append("...(cut)").toString();
            sb.append(c);
        }
        return sb.toString();
    }
}
