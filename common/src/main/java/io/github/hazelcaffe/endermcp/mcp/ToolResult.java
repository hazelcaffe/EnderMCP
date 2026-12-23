package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Base64;

/** What a tool sends back: text, an optional image, and whether it failed. */
public final class ToolResult {
    private final JsonArray content = new JsonArray();
    private final boolean error;

    private ToolResult(boolean error) {
        this.error = error;
    }

    public static ToolResult text(String text) {
        return new ToolResult(false).addText(text);
    }

    public static ToolResult json(JsonElement json) {
        return text(StrictJson.write(json));
    }

    public static ToolResult error(String message) {
        return new ToolResult(true).addText(message);
    }

    public ToolResult addText(String text) {
        JsonObject block = new JsonObject();
        block.addProperty("type", "text");
        block.addProperty("text", text);
        content.add(block);
        return this;
    }

    public ToolResult addImage(byte[] data, String mimeType) {
        JsonObject block = new JsonObject();
        block.addProperty("type", "image");
        block.addProperty("data", Base64.getEncoder().encodeToString(data));
        block.addProperty("mimeType", mimeType);
        content.add(block);
        return this;
    }

    public boolean isError() { return error; }

    /** The first text block, for logs and tests. */
    public String firstText() {
        for (JsonElement e : content)
            if (e.getAsJsonObject().has("text")) return e.getAsJsonObject().get("text").getAsString();
        return "";
    }

    JsonObject toJson() {
        JsonObject result = new JsonObject();
        result.add("content", content);
        result.addProperty("isError", error);
        return result;
    }
}
