package io.github.hazelcaffe.endermcp.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Typed access to arguments that already passed the tool's schema. */
public record Args(JsonObject json) {
    public boolean has(String key) { return json.has(key); }

    public String str(String key) { return json.get(key).getAsString(); }

    public String str(String key, String fallback) { return has(key) ? str(key) : fallback; }

    public int integer(String key) { return json.get(key).getAsBigDecimal().intValue(); }

    public int integer(String key, int fallback) { return has(key) ? integer(key) : fallback; }

    public double number(String key) { return json.get(key).getAsDouble(); }

    public double number(String key, double fallback) { return has(key) ? number(key) : fallback; }

    public boolean bool(String key, boolean fallback) { return has(key) ? json.get(key).getAsBoolean() : fallback; }

    public Args object(String key) { return new Args(json.getAsJsonObject(key)); }

    public List<Args> objects(String key) {
        List<Args> out = new ArrayList<>();
        if (has(key)) for (JsonElement e : json.getAsJsonArray(key)) out.add(new Args(e.getAsJsonObject()));
        return out;
    }

    public List<String> strings(String key) {
        List<String> out = new ArrayList<>();
        if (has(key)) for (JsonElement e : json.getAsJsonArray(key)) out.add(e.getAsString());
        return out;
    }

    public List<Integer> integers(String key) {
        List<Integer> out = new ArrayList<>();
        if (has(key)) for (JsonElement e : json.getAsJsonArray(key)) out.add(e.getAsBigDecimal().intValue());
        return out;
    }

    /** Reads x, y and z. */
    public BlockPos pos() { return new BlockPos(integer("x"), integer("y"), integer("z")); }

    public boolean hasPos() { return has("x") && has("y") && has("z"); }
}
