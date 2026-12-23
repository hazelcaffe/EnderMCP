package io.github.hazelcaffe.endermcp.mcp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The HTTP side: one endpoint on 127.0.0.1. Every check that can reject a request happens here, before any JSON is
 * parsed: path, Host, Origin, token, method, content type and size.
 */
public final class McpHttpServer implements AutoCloseable {
    public static final String PATH = "/mcp";
    static final int MAX_BODY = 1024 * 1024;
    private static final int MAX_DISCARDED = 8 * MAX_BODY;
    private static final int MAX_CONCURRENT = 32;

    private final HttpServer http;
    private final ExecutorService executor;
    private final Semaphore slots = new Semaphore(MAX_CONCURRENT);
    private final McpProtocol protocol;
    private final Predicate<String> tokenCheck;
    private final Set<String> allowedOrigins;
    private final Consumer<Throwable> onError;

    /**
     * @param tokenCheck     receives the presented bearer token (or null) and must compare it in constant time
     * @param allowedOrigins extra browser origins, on top of this server's own
     * @param onError        told about unexpected failures, never with headers or bodies
     */
    public McpHttpServer(int port, McpProtocol protocol, Predicate<String> tokenCheck, Set<String> allowedOrigins,
                         Consumer<Throwable> onError) throws IOException {
        this.protocol = protocol;
        this.tokenCheck = tokenCheck;
        this.allowedOrigins = Set.copyOf(allowedOrigins);
        this.onError = onError;
        // The JDK server otherwise waits about 40 ms before sending small replies.
        if (System.getProperty("sun.net.httpserver.nodelay") == null) System.setProperty("sun.net.httpserver.nodelay", "true");
        // Literal bytes, so the name service can't be involved and the address can't be anything but loopback.
        InetAddress loopback = InetAddress.getByAddress("127.0.0.1", new byte[]{127, 0, 0, 1});
        http = HttpServer.create(new InetSocketAddress(loopback, port), 16);
        executor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("endermcp-http-", 0).factory());
        http.setExecutor(executor);
        http.createContext("/", this::serve);
    }

    public void start() {
        http.start();
    }

    public int port() {
        return http.getAddress().getPort();
    }

    @Override
    public void close() {
        http.stop(0);
        executor.shutdownNow();
    }

    private void serve(HttpExchange exchange) {
        boolean slot = slots.tryAcquire();
        try (exchange) {
            if (slot) handle(exchange);
            else refuse(exchange, 503, "Too many requests at once. Try again in a moment.");
        } catch (IOException e) {
            // The client went away. Nothing to do.
        } catch (RuntimeException | Error e) {
            onError.accept(e);
        } finally {
            if (slot) slots.release();
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().equals(PATH)) {
            refuse(exchange, 404, "Not found. The MCP endpoint is " + PATH + ".");
            return;
        }
        // Host and Origin stop web pages from reaching this server, including through DNS rebinding.
        if (!isOwnHost(header(exchange, "Host"))) {
            refuse(exchange, 403, "Forbidden: unexpected Host header.");
            return;
        }
        List<String> origins = exchange.getRequestHeaders().get("Origin");
        if (origins != null && !(origins.size() == 1 && isAllowedOrigin(origins.get(0)))) {
            refuse(exchange, 403, "Forbidden: this Origin is not allowed.");
            return;
        }
        if (!tokenCheck.test(bearerToken(exchange))) {
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer realm=\"EnderMCP\"");
            refuse(exchange, 401, "Unauthorized: send the header \"Authorization: Bearer <token>\". "
                    + "The token is in config/endermcp/token.txt in the Minecraft folder.");
            return;
        }
        if (!exchange.getRequestMethod().equals("POST")) {
            exchange.getResponseHeaders().set("Allow", "POST");
            refuse(exchange, 405, "Use POST.");
            return;
        }
        String contentType = header(exchange, "Content-Type");
        if (contentType == null || !contentType.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
            refuse(exchange, 415, "Content-Type must be application/json.");
            return;
        }
        if (!acceptsJson(header(exchange, "Accept"))) {
            refuse(exchange, 406, "Accept must include application/json.");
            return;
        }
        byte[] body = readBody(exchange);
        if (body == null) {
            refuse(exchange, 413, "Request body is larger than " + MAX_BODY / 1024 + " KiB.");
            return;
        }
        McpProtocol.Response response = protocol.handle(new String(body, StandardCharsets.UTF_8), name -> header(exchange, name));
        send(exchange, response.status(), response.body());
    }

    /** Returns null if the body is over the limit, whatever Content-Length claims. */
    private static byte[] readBody(HttpExchange exchange) throws IOException {
        String length = header(exchange, "Content-Length");
        boolean tooLarge = false;
        if (length != null) {
            try {
                tooLarge = Long.parseLong(length.strip()) > MAX_BODY;
            } catch (NumberFormatException e) {
                tooLarge = true;
            }
        }
        try (InputStream in = exchange.getRequestBody()) {
            byte[] data = tooLarge ? new byte[0] : in.readNBytes(MAX_BODY + 1);
            if (!tooLarge && data.length <= MAX_BODY) return data;
            // A client that is still sending when the connection closes may never see the answer, so read a bit more and drop it.
            byte[] dropped = new byte[8192];
            for (long rest = MAX_DISCARDED; rest > 0; ) {
                int n = in.read(dropped);
                if (n < 0) break;
                rest -= n;
            }
            return null;
        }
    }

    private boolean isOwnHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("127.0.0.1:" + port()) || h.equals("localhost:" + port());
    }

    private boolean isAllowedOrigin(String origin) {
        return origin.equals("http://127.0.0.1:" + port()) || origin.equals("http://localhost:" + port())
                || allowedOrigins.contains(origin);
    }

    private static boolean acceptsJson(String accept) {
        if (accept == null) return true;
        for (String part : accept.split(",")) {
            String type = part.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
            if (type.equals("application/json") || type.equals("application/*") || type.equals("*/*")) return true;
        }
        return false;
    }

    private static String bearerToken(HttpExchange exchange) {
        List<String> values = exchange.getRequestHeaders().get("Authorization");
        if (values == null || values.size() != 1) return null;
        String value = values.get(0);
        return value.regionMatches(true, 0, "Bearer ", 0, 7) ? value.substring(7).strip() : null;
    }

    private static String header(HttpExchange exchange, String name) {
        return exchange.getRequestHeaders().getFirst(name);
    }

    /** Refuses before JSON-RPC is involved, with an error that has no id, as the specification allows. */
    private static void refuse(HttpExchange exchange, int status, String message) throws IOException {
        send(exchange, status, McpProtocol.error(null, new RpcException(RpcException.INVALID_REQUEST, status, message)));
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
