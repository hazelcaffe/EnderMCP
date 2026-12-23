package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Builds the small part of JSON Schema 2020-12 that the tools use, and checks arguments against it. The same object
 * is sent to the client and used for checking, so what is documented is exactly what is enforced.
 */
public final class Schema {
    private final JsonObject json = new JsonObject();

    private Schema(String type) {
        json.addProperty("type", type);
    }

    // ---- building ----

    /** An object that rejects unknown properties. */
    public static Schema object() {
        Schema s = new Schema("object");
        s.json.add("properties", new JsonObject());
        s.json.addProperty("additionalProperties", false);
        return s;
    }

    public static Schema string(String description) { return new Schema("string").describe(description); }

    public static Schema integer(String description) { return new Schema("integer").describe(description); }

    public static Schema number(String description) { return new Schema("number").describe(description); }

    public static Schema bool(String description) { return new Schema("boolean").describe(description); }

    public static Schema array(Schema items, String description) {
        Schema s = new Schema("array").describe(description);
        s.json.add("items", items.json);
        return s;
    }

    /** Adds an optional property. */
    public Schema prop(String name, Schema schema) {
        json.getAsJsonObject("properties").add(name, schema.json);
        return this;
    }

    /** Adds a required property. */
    public Schema require(String name, Schema schema) {
        if (!json.has("required")) json.add("required", new JsonArray());
        json.getAsJsonArray("required").add(name);
        return prop(name, schema);
    }

    public Schema describe(String description) {
        json.addProperty("description", description);
        return this;
    }

    public Schema oneOf(String... values) {
        JsonArray array = new JsonArray();
        for (String v : values) array.add(v);
        json.add("enum", array);
        return this;
    }

    public Schema range(Number min, Number max) {
        json.addProperty("minimum", min);
        json.addProperty("maximum", max);
        return this;
    }

    public Schema length(int min, int max) {
        json.addProperty("minLength", min);
        json.addProperty("maxLength", max);
        return this;
    }

    public Schema items(int min, int max) {
        json.addProperty("minItems", min);
        json.addProperty("maxItems", max);
        return this;
    }

    /** Documents the default. It does not fill it in: tools read missing values themselves. */
    public Schema defaults(Object value) {
        if (value instanceof Boolean b) json.addProperty("default", b);
        else if (value instanceof Number n) json.addProperty("default", n);
        else json.addProperty("default", String.valueOf(value));
        return this;
    }

    public JsonObject toJson() {
        return json.deepCopy();
    }

    // ---- checking ----

    /** Returns readable problems, or an empty list if the value is valid. */
    public static List<String> check(JsonObject schema, JsonElement value) {
        List<String> problems = new ArrayList<>();
        check(schema, value, "", problems);
        return problems;
    }

    private static void check(JsonObject schema, JsonElement value, String path, List<String> out) {
        String at = path.isEmpty() ? "arguments" : path;
        String type = schema.has("type") ? schema.get("type").getAsString() : null;
        if (type != null && !hasType(type, value)) {
            out.add(at + " must be " + article(type) + ", got " + describeValue(value));
            return;
        }
        if (schema.has("enum") && !schema.getAsJsonArray("enum").contains(value)) {
            out.add(at + " must be one of " + schema.get("enum") + ", got " + describeValue(value));
        }
        if ("integer".equals(type) || "number".equals(type)) {
            BigDecimal n = value.getAsBigDecimal();
            if (schema.has("minimum") && n.compareTo(schema.get("minimum").getAsBigDecimal()) < 0)
                out.add(at + " must be at least " + schema.get("minimum") + ", got " + describeValue(value));
            if (schema.has("maximum") && n.compareTo(schema.get("maximum").getAsBigDecimal()) > 0)
                out.add(at + " must be at most " + schema.get("maximum") + ", got " + describeValue(value));
        }
        if ("string".equals(type)) {
            int len = value.getAsString().length();
            if (schema.has("minLength") && len < schema.get("minLength").getAsInt())
                out.add(at + " must have at least " + schema.get("minLength") + " characters");
            if (schema.has("maxLength") && len > schema.get("maxLength").getAsInt())
                out.add(at + " must have at most " + schema.get("maxLength") + " characters, got " + len);
        }
        if ("array".equals(type)) {
            JsonArray array = value.getAsJsonArray();
            if (schema.has("minItems") && array.size() < schema.get("minItems").getAsInt())
                out.add(at + " must have at least " + schema.get("minItems") + " entries");
            if (schema.has("maxItems") && array.size() > schema.get("maxItems").getAsInt()) {
                out.add(at + " must have at most " + schema.get("maxItems") + " entries, got " + array.size());
                return;
            }
            if (schema.has("items")) {
                for (int i = 0; i < array.size(); i++)
                    check(schema.getAsJsonObject("items"), array.get(i), at + "[" + i + "]", out);
            }
        }
        if ("object".equals(type)) checkObject(schema, value.getAsJsonObject(), path, out);
    }

    private static void checkObject(JsonObject schema, JsonObject value, String path, List<String> out) {
        String prefix = path.isEmpty() ? "" : path + ".";
        JsonObject props = schema.has("properties") ? schema.getAsJsonObject("properties") : new JsonObject();
        if (schema.has("required")) {
            for (JsonElement name : schema.getAsJsonArray("required"))
                if (!value.has(name.getAsString())) out.add("missing required argument '" + prefix + name.getAsString() + "'");
        }
        boolean closed = schema.has("additionalProperties") && schema.get("additionalProperties").isJsonPrimitive()
                && !schema.get("additionalProperties").getAsBoolean();
        for (Map.Entry<String, JsonElement> e : value.entrySet()) {
            if (props.has(e.getKey())) check(props.getAsJsonObject(e.getKey()), e.getValue(), prefix + e.getKey(), out);
            else if (closed) out.add("unknown argument '" + prefix + clip(e.getKey()) + "'. Allowed: "
                    + (props.size() == 0 ? "none" : String.join(", ", props.keySet())));
        }
    }

    private static boolean hasType(String type, JsonElement v) {
        JsonPrimitive p = v.isJsonPrimitive() ? v.getAsJsonPrimitive() : null;
        return switch (type) {
            case "object" -> v.isJsonObject();
            case "array" -> v.isJsonArray();
            case "string" -> p != null && p.isString();
            case "boolean" -> p != null && p.isBoolean();
            case "number" -> p != null && p.isNumber() && isSane(p);
            case "integer" -> p != null && p.isNumber() && isSane(p) && isWhole(p.getAsBigDecimal());
            default -> false;
        };
    }

    /** Rejects numbers such as 1e999999999, which would be very slow to expand. */
    private static boolean isSane(JsonPrimitive p) {
        try {
            BigDecimal n = p.getAsBigDecimal();
            return Math.abs((long) n.scale()) <= 400 && n.precision() <= 400;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** JSON Schema counts 5.0 as an integer. */
    private static boolean isWhole(BigDecimal n) {
        return n.signum() == 0 || n.stripTrailingZeros().scale() <= 0;
    }

    private static String article(String type) {
        return switch (type) {
            case "object", "array", "integer" -> "an " + type;
            default -> "a " + type;
        };
    }

    private static String describeValue(JsonElement v) {
        return clip(v.toString());
    }

    private static String clip(String s) {
        return s.length() <= 60 ? s : s.substring(0, 57) + "...";
    }
}
