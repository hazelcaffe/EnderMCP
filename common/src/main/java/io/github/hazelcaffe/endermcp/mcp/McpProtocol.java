package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

/**
 * Turns one HTTP body into one response, following the MCP specification. It keeps no state between requests.
 *
 * <p>It serves two protocol generations on the same endpoint. "Modern" (2026-07-28) requests carry their version and
 * capabilities in {@code _meta}. "Legacy" clients (2025-11-25 and 2025-06-18) start with {@code initialize}.
 */
public final class McpProtocol {
    public static final String MODERN = "2026-07-28";
    /** Newest first: the first one is offered when a client asks for a version we don't know. */
    public static final List<String> LEGACY = List.of("2025-11-25", "2025-06-18");

    private static final String META = "io.modelcontextprotocol/";
    private static final long LIST_TTL_MS = 60_000;

    private final String serverName;
    private final String serverVersion;
    private final String instructions;
    private final ToolBackend tools;

    public McpProtocol(String serverName, String serverVersion, String instructions, ToolBackend tools) {
        this.serverName = serverName;
        this.serverVersion = serverVersion;
        this.instructions = instructions;
        this.tools = tools;
    }

    /** @param body null when there is nothing to send, as for accepted notifications */
    public record Response(int status, String body) {}

    /** @param header looks up a request header by name, ignoring case, or returns null */
    public Response handle(String body, Function<String, String> header) {
        JsonElement id = null;
        try {
            JsonElement parsed;
            try {
                parsed = StrictJson.parse(body);
            } catch (JsonParseException e) {
                throw new RpcException(RpcException.PARSE_ERROR, 400, "Invalid JSON: " + firstLine(e.getMessage()));
            }
            if (parsed.isJsonArray())
                throw invalid("Batches are not supported. Send one JSON-RPC message per request.");
            if (!parsed.isJsonObject()) throw invalid("Expected a JSON-RPC object.");
            JsonObject message = parsed.getAsJsonObject();
            if (!"2.0".equals(string(message, "jsonrpc"))) throw invalid("Missing \"jsonrpc\": \"2.0\".");

            if (message.has("id")) {
                JsonElement rawId = message.get("id");
                boolean ok = rawId.isJsonPrimitive() && (rawId.getAsJsonPrimitive().isString()
                        || rawId.getAsJsonPrimitive().isNumber());
                if (!ok) throw invalid("The request id must be a string or an integer.");
                id = rawId;
            }
            String method = string(message, "method");
            if (method == null) {
                // Older clients may post responses. This server never sends requests, so there is nothing to match.
                if (id != null && (message.has("result") || message.has("error"))) return new Response(202, null);
                throw invalid("Missing \"method\".");
            }
            if (message.has("params") && !message.get("params").isJsonObject())
                throw new RpcException(RpcException.INVALID_PARAMS, 400, "\"params\" must be an object.");
            JsonObject params = message.has("params") ? message.getAsJsonObject("params") : new JsonObject();

            if (id == null) {
                if (!method.startsWith("notifications/")) throw invalid("A request needs an \"id\".");
                return new Response(202, null);
            }
            return new Response(200, envelope(id, dispatch(method, params, header)));
        } catch (RpcException e) {
            return new Response(e.httpStatus, error(id, e));
        } catch (RuntimeException e) {
            return new Response(500, error(id, new RpcException(RpcException.INTERNAL_ERROR, 500, "Internal error")));
        }
    }

    private JsonObject dispatch(String method, JsonObject params, Function<String, String> header) throws RpcException {
        String headerVersion = header.apply("MCP-Protocol-Version");
        JsonObject meta = params.has("_meta") && params.get("_meta").isJsonObject()
                ? params.getAsJsonObject("_meta") : new JsonObject();
        boolean claimsModern = meta.has(META + "protocolVersion")
                || (headerVersion != null && !LEGACY.contains(headerVersion) && !method.equals("initialize"));
        return claimsModern ? modern(method, params, meta, header, headerVersion) : legacy(method, params);
    }

    // ---- 2026-07-28 ----

    private JsonObject modern(String method, JsonObject params, JsonObject meta, Function<String, String> header,
                              String headerVersion) throws RpcException {
        String version = string(meta, META + "protocolVersion");
        String asked = version != null ? version : headerVersion;
        if (headerVersion == null) throw mismatch("The MCP-Protocol-Version header is required.");
        if (version != null && !version.equals(headerVersion))
            throw mismatch("MCP-Protocol-Version header '" + clip(headerVersion) + "' does not match _meta '" + clip(version) + "'.");
        if (!MODERN.equals(asked)) {
            JsonObject data = new JsonObject();
            JsonArray supported = new JsonArray();
            supported.add(MODERN);
            LEGACY.forEach(supported::add);
            data.add("supported", supported);
            data.addProperty("requested", clip(asked));
            throw new RpcException(RpcException.UNSUPPORTED_PROTOCOL_VERSION, 400, "Unsupported protocol version", data);
        }
        if (version == null) throw missingMeta("protocolVersion");
        if (!meta.has(META + "clientCapabilities") || !meta.get(META + "clientCapabilities").isJsonObject())
            throw missingMeta("clientCapabilities");

        String methodHeader = header.apply("Mcp-Method");
        if (!method.equals(methodHeader))
            throw mismatch(methodHeader == null ? "The Mcp-Method header is required."
                    : "Mcp-Method header '" + clip(methodHeader) + "' does not match body method '" + clip(method) + "'.");

        String client = clientName(meta.get(META + "clientInfo"));
        tools.onClientSeen(client);
        JsonObject result = switch (method) {
            case "server/discover" -> discover();
            case "tools/list" -> cacheable(listTools(params));
            case "tools/call" -> {
                String nameHeader = decodeHeader(header.apply("Mcp-Name"));
                String name = string(params, "name");
                if (nameHeader == null) throw mismatch("The Mcp-Name header is required for tools/call.");
                if (!nameHeader.equals(name))
                    throw mismatch("Mcp-Name header '" + clip(nameHeader) + "' does not match body name '" + clip(name) + "'.");
                yield callTool(params, client);
            }
            // The specification asks for 404 here, unlike in older versions.
            default -> throw new RpcException(RpcException.METHOD_NOT_FOUND, 404, "Method not found: " + clip(method));
        };
        result.addProperty("resultType", "complete");
        JsonObject resultMeta = new JsonObject();
        resultMeta.add(META + "serverInfo", serverInfo());
        result.add("_meta", resultMeta);
        return result;
    }

    private JsonObject discover() {
        JsonObject result = new JsonObject();
        JsonArray versions = new JsonArray();
        versions.add(MODERN);
        LEGACY.forEach(versions::add);
        result.add("supportedVersions", versions);
        result.add("capabilities", capabilities());
        result.addProperty("instructions", instructions);
        return cacheable(result);
    }

    private static JsonObject cacheable(JsonObject result) {
        result.addProperty("ttlMs", LIST_TTL_MS);
        result.addProperty("cacheScope", "private");
        return result;
    }

    // ---- 2025-11-25 and 2025-06-18 ----

    private JsonObject legacy(String method, JsonObject params) throws RpcException {
        if (method.equals("initialize")) {
            String wanted = string(params, "protocolVersion");
            if (wanted == null)
                throw new RpcException(RpcException.INVALID_PARAMS, 400, "initialize needs \"protocolVersion\".");
            tools.onClientSeen(clientName(params.get("clientInfo")));
            JsonObject result = new JsonObject();
            result.addProperty("protocolVersion", LEGACY.contains(wanted) ? wanted : LEGACY.get(0));
            result.add("capabilities", capabilities());
            result.add("serverInfo", serverInfo());
            result.addProperty("instructions", instructions);
            return result;
        }
        tools.onClientSeen(null);
        return switch (method) {
            case "ping" -> new JsonObject();
            case "tools/list" -> listTools(params);
            case "tools/call" -> callTool(params, null);
            default -> throw new RpcException(RpcException.METHOD_NOT_FOUND, 200, "Method not found: " + clip(method));
        };
    }

    // ---- shared ----

    private JsonObject listTools(JsonObject params) throws RpcException {
        if (params.has("cursor"))
            throw new RpcException(RpcException.INVALID_PARAMS, 200, "Unknown cursor. All tools fit on one page.");
        JsonArray list = new JsonArray();
        for (ToolBackend.ToolDefinition def : tools.definitions()) {
            JsonObject tool = new JsonObject();
            tool.addProperty("name", def.name());
            tool.addProperty("title", def.title());
            tool.addProperty("description", def.description());
            tool.add("inputSchema", def.inputSchema());
            JsonObject annotations = new JsonObject();
            annotations.addProperty("readOnlyHint", def.readOnly());
            if (!def.readOnly()) annotations.addProperty("destructiveHint", def.destructive());
            annotations.addProperty("openWorldHint", false);
            tool.add("annotations", annotations);
            list.add(tool);
        }
        JsonObject result = new JsonObject();
        result.add("tools", list);
        return result;
    }

    private JsonObject callTool(JsonObject params, String client) throws RpcException {
        String name = string(params, "name");
        if (name == null) throw new RpcException(RpcException.INVALID_PARAMS, 400, "tools/call needs \"name\".");
        JsonElement raw = params.get("arguments");
        if (raw != null && !raw.isJsonNull() && !raw.isJsonObject())
            throw new RpcException(RpcException.INVALID_PARAMS, 400, "\"arguments\" must be an object.");
        if (tools.definitions().stream().noneMatch(d -> d.name().equals(name)))
            throw new RpcException(RpcException.INVALID_PARAMS, 200, "Unknown tool: " + clip(name));
        JsonObject arguments = raw == null || raw.isJsonNull() ? new JsonObject() : raw.getAsJsonObject();
        return tools.call(name, arguments, client).toJson();
    }

    private static JsonObject capabilities() {
        JsonObject caps = new JsonObject();
        caps.add("tools", new JsonObject());
        return caps;
    }

    private JsonObject serverInfo() {
        JsonObject info = new JsonObject();
        info.addProperty("name", serverName);
        info.addProperty("title", "Minecraft (EnderMCP)");
        info.addProperty("version", serverVersion);
        return info;
    }

    private static String envelope(JsonElement id, JsonObject result) {
        JsonObject out = new JsonObject();
        out.addProperty("jsonrpc", "2.0");
        out.add("id", id);
        out.add("result", result);
        return StrictJson.write(out);
    }

    static String error(JsonElement id, RpcException e) {
        JsonObject error = new JsonObject();
        error.addProperty("code", e.code);
        error.addProperty("message", e.getMessage());
        if (e.data != null) error.add("data", e.data);
        JsonObject out = new JsonObject();
        out.addProperty("jsonrpc", "2.0");
        if (id != null) out.add("id", id);
        out.add("error", error);
        return StrictJson.write(out);
    }

    /** Undoes the {@code =?base64?...?=} form that clients use for values a header can't carry. */
    static String decodeHeader(String value) throws RpcException {
        if (value == null || !value.startsWith("=?base64?") || !value.endsWith("?=") || value.length() < 11) return value;
        try {
            return new String(Base64.getDecoder().decode(value.substring(9, value.length() - 2)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw mismatch("A header value is not valid Base64.");
        }
    }

    /** Client names are shown in the game, so keep them short and plain. */
    static String clientName(JsonElement info) {
        if (info == null || !info.isJsonObject()) return null;
        JsonObject o = info.getAsJsonObject();
        String name = string(o, "title") != null ? string(o, "title") : string(o, "name");
        if (name == null) return null;
        String clean = name.replaceAll("[^\\p{L}\\p{N} ._()/-]", "").strip();
        return clean.isEmpty() ? null : clean.length() > 32 ? clean.substring(0, 32) : clean;
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    private static RpcException invalid(String message) {
        return new RpcException(RpcException.INVALID_REQUEST, 400, message);
    }

    private static RpcException mismatch(String message) {
        return new RpcException(RpcException.HEADER_MISMATCH, 400, "Header mismatch: " + message);
    }

    private static RpcException missingMeta(String field) {
        return new RpcException(RpcException.INVALID_PARAMS, 400, "Missing required _meta field " + META + field);
    }

    private static String clip(String s) {
        return s == null ? "null" : s.length() <= 80 ? s : s.substring(0, 77) + "...";
    }

    private static String firstLine(String s) {
        return s == null ? "malformed" : clip(s.lines().findFirst().orElse("malformed"));
    }
}
