package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;

/** JSON parsing for untrusted input: no lenient syntax, and a nesting limit so deep input can't overflow the stack. */
public final class StrictJson {
    public static final int MAX_DEPTH = 64;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    private StrictJson() {}

    public static JsonElement parse(String text) throws JsonParseException {
        checkDepth(text);
        // Not Gson.fromJson or JsonParser: both switch the reader to lenient mode.
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            JsonElement element = GSON.getAdapter(JsonElement.class).read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new JsonParseException("Text after the JSON document");
            return element;
        } catch (IOException | IllegalStateException | NumberFormatException e) {
            throw new JsonParseException(e.getMessage(), e);
        }
    }

    public static String write(JsonElement element) {
        return GSON.toJson(element);
    }

    private static void checkDepth(String text) {
        int depth = 0;
        boolean inString = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                if (++depth > MAX_DEPTH) throw new JsonParseException("Nested deeper than " + MAX_DEPTH + " levels");
            } else if (c == '}' || c == ']') {
                depth--;
            }
        }
    }
}
