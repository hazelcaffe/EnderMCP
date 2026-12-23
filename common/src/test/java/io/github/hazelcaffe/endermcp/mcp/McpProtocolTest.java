package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class McpProtocolTest {
    private final FakeTools tools = new FakeTools();
    private final McpProtocol protocol = new McpProtocol("endermcp", "1.2.3", "Be careful.", tools);

    private McpProtocol.Response send(String body, Map<String, String> headers) {
        Map<String, String> h = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        h.putAll(headers);
        return protocol.handle(body, h::get);
    }

    private static JsonObject json(McpProtocol.Response r) {
        return JsonParser.parseString(r.body()).getAsJsonObject();
    }

    private static int errorCode(McpProtocol.Response r) {
        return json(r).getAsJsonObject("error").get("code").getAsInt();
    }

    private static final String META = "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\","
            + "\"io.modelcontextprotocol/clientCapabilities\":{},\"io.modelcontextprotocol/clientInfo\":{\"name\":\"T\u00A7est\",\"version\":\"1\"}}";

    private static Map<String, String> modernHeaders(String method, String name) {
        Map<String, String> h = new HashMap<>(Map.of("mcp-protocol-version", "2026-07-28", "mcp-method", method));
        if (name != null) h.put("mcp-name", name);
        return h;
    }

    private static String request(String method, String params) {
        return "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"" + method + "\",\"params\":{" + params + "}}";
    }

    // ---- legacy ----

    @ParameterizedTest
    @ValueSource(strings = {"2025-11-25", "2025-06-18"})
    void initializeEchoesSupportedLegacyVersions(String version) {
        var r = send(request("initialize", "\"protocolVersion\":\"" + version + "\",\"capabilities\":{},\"clientInfo\":{\"name\":\"C\",\"version\":\"1\"}"), Map.of());
        assertEquals(200, r.status());
        JsonObject result = json(r).getAsJsonObject("result");
        assertEquals(version, result.get("protocolVersion").getAsString());
        assertEquals("Be careful.", result.get("instructions").getAsString());
        assertTrue(result.getAsJsonObject("capabilities").has("tools"));
        assertEquals("1.2.3", result.getAsJsonObject("serverInfo").get("version").getAsString());
        assertEquals("C", tools.lastClient);
    }

    @Test void initializeOffersNewestLegacyVersionForUnknownOnes() {
        var r = send(request("initialize", "\"protocolVersion\":\"2024-11-05\""), Map.of());
        assertEquals("2025-11-25", json(r).getAsJsonObject("result").get("protocolVersion").getAsString());
    }

    @Test void legacyListAndCall() {
        var headers = Map.of("MCP-Protocol-Version", "2025-11-25");
        JsonObject list = json(send(request("tools/list", ""), headers)).getAsJsonObject("result");
        assertEquals(2, list.getAsJsonArray("tools").size());
        assertFalse(list.has("resultType"), "legacy results must not gain modern fields");
        JsonObject call = json(send(request("tools/call", "\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}"), headers)).getAsJsonObject("result");
        assertFalse(call.get("isError").getAsBoolean());
    }

    @Test void legacyUnknownMethod() {
        var r = send(request("resources/list", ""), Map.of("MCP-Protocol-Version", "2025-11-25"));
        assertEquals(-32601, errorCode(r));
        assertEquals(7, json(r).get("id").getAsInt());
    }

    @Test void notificationsAreAcceptedWithoutBody() {
        var r = send("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", Map.of("MCP-Protocol-Version", "2025-11-25"));
        assertEquals(202, r.status());
        assertNull(r.body());
    }

    // ---- modern ----

    @Test void discoverListsVersionsAndIdentity() {
        JsonObject result = json(send(request("server/discover", META), modernHeaders("server/discover", null))).getAsJsonObject("result");
        assertEquals("complete", result.get("resultType").getAsString());
        assertEquals("2026-07-28", result.getAsJsonArray("supportedVersions").get(0).getAsString());
        assertTrue(result.has("ttlMs") && result.has("cacheScope"));
        assertTrue(result.getAsJsonObject("_meta").has("io.modelcontextprotocol/serverInfo"));
        assertEquals("Test", tools.lastClient, "formatting codes must be stripped from client names");
    }

    @Test void modernCall() {
        var r = send(request("tools/call", "\"name\":\"echo\",\"arguments\":{\"text\":\"x\"}," + META), modernHeaders("tools/call", "echo"));
        assertEquals(200, r.status());
        assertEquals("complete", json(r).getAsJsonObject("result").get("resultType").getAsString());
    }

    @Test void modernCallAcceptsBase64Name() {
        var r = send(request("tools/call", "\"name\":\"echo\"," + META), modernHeaders("tools/call", "=?base64?ZWNobw==?="));
        assertEquals(200, r.status());
    }

    @Test void headerMismatchesAreRejected() {
        String call = request("tools/call", "\"name\":\"echo\"," + META);
        assertEquals(-32020, errorCode(send(call, modernHeaders("tools/call", "boom"))));
        assertEquals(-32020, errorCode(send(call, modernHeaders("tools/call", null))));
        assertEquals(-32020, errorCode(send(call, modernHeaders("tools/list", "echo"))));
        assertEquals(-32020, errorCode(send(call, Map.of("mcp-method", "tools/call", "mcp-name", "echo"))));
        var wrongVersion = modernHeaders("tools/call", "echo");
        wrongVersion.put("mcp-protocol-version", "2025-11-25");
        var r = send(call, wrongVersion);
        assertEquals(-32020, errorCode(r));
        assertEquals(400, r.status());
        assertEquals(0, tools.calls, "a rejected request must not run the tool");
    }

    @Test void unsupportedVersionListsSupportedOnes() {
        String body = request("tools/list", META.replace("2026-07-28", "1900-01-01"));
        var headers = modernHeaders("tools/list", null);
        headers.put("mcp-protocol-version", "1900-01-01");
        var r = send(body, headers);
        assertEquals(400, r.status());
        assertEquals(-32022, errorCode(r));
        JsonObject data = json(r).getAsJsonObject("error").getAsJsonObject("data");
        assertEquals("1900-01-01", data.get("requested").getAsString());
        assertEquals(3, data.getAsJsonArray("supported").size());
    }

    @Test void missingMetaIsInvalidParams() {
        var r = send(request("tools/list", ""), modernHeaders("tools/list", null));
        assertEquals(-32602, errorCode(r));
        assertEquals(400, r.status());
        var noCaps = send(request("tools/list", "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\"}"), modernHeaders("tools/list", null));
        assertEquals(-32602, errorCode(noCaps));
    }

    @Test void modernUnknownMethodIs404() {
        var r = send(request("prompts/list", META), modernHeaders("prompts/list", null));
        assertEquals(404, r.status());
        assertEquals(-32601, errorCode(r));
    }

    // ---- errors ----

    @Test void unknownToolIsAProtocolErrorButFailingToolIsNot() {
        assertEquals(-32602, errorCode(send(request("tools/call", "\"name\":\"nope\""), Map.of())));
        JsonObject failed = json(send(request("tools/call", "\"name\":\"boom\""), Map.of())).getAsJsonObject("result");
        assertTrue(failed.get("isError").getAsBoolean());
    }

    @Test void malformedInput() {
        assertEquals(-32700, errorCode(send("{nope", Map.of())));
        assertEquals(-32700, errorCode(send("", Map.of())));
        assertEquals(-32700, errorCode(send("{\"jsonrpc\":\"2.0\"} trailing", Map.of())));
        assertEquals(-32700, errorCode(send("{'jsonrpc':'2.0','id':1,'method':'ping'}", Map.of())), "lenient JSON must be refused");
        assertEquals(-32600, errorCode(send("[]", Map.of())));
        assertEquals(-32600, errorCode(send("3", Map.of())));
        assertEquals(-32600, errorCode(send("{\"id\":1,\"method\":\"ping\"}", Map.of())));
        assertEquals(-32600, errorCode(send("{\"jsonrpc\":\"2.0\",\"id\":null,\"method\":\"ping\"}", Map.of())));
        assertEquals(-32600, errorCode(send("{\"jsonrpc\":\"2.0\",\"id\":1}", Map.of())));
        assertEquals(-32600, errorCode(send("{\"jsonrpc\":\"2.0\",\"method\":\"tools/call\"}", Map.of())), "a call without an id must not run");
        assertEquals(-32602, errorCode(send("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\",\"params\":[]}", Map.of())));
    }

    @Test void deepNestingIsRefusedInsteadOfOverflowing() {
        assertEquals(-32700, errorCode(send("[".repeat(500_000), Map.of())));
        assertEquals(-32700, errorCode(send("{\"a\":".repeat(100_000), Map.of())));
    }
}
