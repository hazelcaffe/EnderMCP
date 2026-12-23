package io.github.hazelcaffe.endermcp.mcp;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class McpHttpServerTest {
    private static final String PING = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";
    private final HttpClient client = HttpClient.newHttpClient();
    private McpHttpServer server;

    @BeforeEach void start() throws IOException {
        McpProtocol protocol = new McpProtocol("t", "1", "", new FakeTools());
        server = new McpHttpServer(0, protocol, "secret"::equals, Set.of("https://allowed.example"), e -> fail(e));
        server.start();
    }

    @AfterEach void stop() { server.close(); }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path));
    }

    private HttpRequest.Builder good() {
        return request("/mcp").header("Authorization", "Bearer secret").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(PING));
    }

    private HttpResponse<String> send(HttpRequest.Builder b) throws Exception {
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test void answersAuthorizedRequests() throws Exception {
        var r = send(good());
        assertEquals(200, r.statusCode());
        assertEquals("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}", r.body());
        assertEquals("application/json", r.headers().firstValue("content-type").orElse(""));
    }

    @Test void rejectsMissingAndWrongTokens() throws Exception {
        for (String auth : new String[]{null, "Bearer wrong", "Bearer", "Bearer ", "Basic secret", "secret"}) {
            var b = request("/mcp").header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(PING));
            if (auth != null) b.header("Authorization", auth);
            var r = send(b);
            assertEquals(401, r.statusCode(), "Authorization: " + auth);
            assertTrue(r.headers().firstValue("www-authenticate").orElse("").startsWith("Bearer"));
            assertFalse(r.body().contains("secret"));
        }
        var twice = good().header("Authorization", "Bearer secret");
        assertEquals(401, send(twice).statusCode(), "two Authorization headers are ambiguous");
    }

    @Test void tokenInUrlDoesNotWork() throws Exception {
        assertEquals(401, send(request("/mcp?token=secret&access_token=secret").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(PING))).statusCode());
    }

    @Test void validatesOrigin() throws Exception {
        for (String bad : new String[]{"https://evil.example", "null", "http://localhost", "http://127.0.0.1:1", "http://allowed.example"})
            assertEquals(403, send(good().header("Origin", bad)).statusCode(), bad);
        assertEquals(403, send(good().header("Origin", "https://allowed.example").header("Origin", "https://evil.example")).statusCode());
        assertEquals(200, send(good().header("Origin", "https://allowed.example")).statusCode());
        assertEquals(200, send(good().header("Origin", "http://127.0.0.1:" + server.port())).statusCode());
    }

    @Test void validatesHostAgainstDnsRebinding() throws Exception {
        // HttpClient won't let us forge Host, so speak HTTP directly.
        for (String host : new String[]{"evil.example", "evil.example:" + server.port(), "127.0.0.1", "127.0.0.1.evil.example:" + server.port()})
            assertTrue(raw("POST /mcp HTTP/1.1\r\nHost: " + host + "\r\nAuthorization: Bearer secret\r\nContent-Type: application/json\r\nContent-Length: "
                    + PING.length() + "\r\nConnection: close\r\n\r\n" + PING).startsWith("HTTP/1.1 403"), host);
        assertTrue(raw("POST /mcp HTTP/1.1\r\nHost: localhost:" + server.port() + "\r\nAuthorization: Bearer secret\r\nContent-Type: application/json\r\nContent-Length: "
                + PING.length() + "\r\nConnection: close\r\n\r\n" + PING).startsWith("HTTP/1.1 200"));
    }

    private String raw(String request) throws IOException {
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.setSoTimeout(5000);
            s.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            s.getOutputStream().flush();
            return new String(s.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    // Repeated, because the answer once got lost when the server closed the connection too early.
    @org.junit.jupiter.api.RepeatedTest(20) void capsRequestSize() throws Exception {
        byte[] big = new byte[McpHttpServer.MAX_BODY + 1];
        java.util.Arrays.fill(big, (byte) ' ');
        var declared = request("/mcp").header("Authorization", "Bearer secret").header("Content-Type", "application/json");
        assertEquals(413, send(declared.POST(HttpRequest.BodyPublishers.ofByteArray(big))).statusCode());
        var chunked = request("/mcp").header("Authorization", "Bearer secret").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(big)));
        assertEquals(413, send(chunked).statusCode(), "a body without Content-Length is capped too");
    }

    @Test void onlyPostToTheEndpoint() throws Exception {
        var get = send(request("/mcp").header("Authorization", "Bearer secret").GET());
        assertEquals(405, get.statusCode());
        assertEquals("POST", get.headers().firstValue("allow").orElse(""));
        assertEquals(405, send(request("/mcp").header("Authorization", "Bearer secret").DELETE()).statusCode());
        assertEquals(404, send(request("/").header("Authorization", "Bearer secret").GET()).statusCode());
        assertEquals(404, send(request("/mcp/../secret").header("Authorization", "Bearer secret").GET()).statusCode());
    }

    @Test void requiresJsonContentType() throws Exception {
        var b = request("/mcp").header("Authorization", "Bearer secret").header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(PING));
        assertEquals(415, send(b).statusCode());
        assertEquals(406, send(good().header("Accept", "text/html")).statusCode());
        assertEquals(200, send(good().header("Accept", "application/json, text/event-stream")).statusCode());
    }

    @Test void listensOnLoopbackOnly() throws Exception {
        for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!nic.isUp()) continue;
            for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                if (address.isLoopbackAddress()) continue;
                assertThrows(IOException.class, () -> {
                    try (Socket s = new Socket()) {
                        s.connect(new java.net.InetSocketAddress(address, server.port()), 300);
                    }
                }, "reachable on " + address);
            }
        }
    }
}
