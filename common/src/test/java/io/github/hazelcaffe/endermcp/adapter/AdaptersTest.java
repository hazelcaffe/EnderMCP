package io.github.hazelcaffe.endermcp.adapter;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.EnderMcpApi;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.mcp.ToolBackend.ToolDefinition;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** One test only, because the list of adapters is fixed once per game. */
class AdaptersTest {
    private static EnderMcpAdapter adapter(String id, Consumer<AdapterRegistrar> register) {
        return new EnderMcpAdapter() {
            @Override public String modId() { return id; }

            @Override public void register(AdapterRegistrar registrar) { register.accept(registrar); }
        };
    }

    @Test void goodAdaptersWorkAndBadOnesAreLeftOut() {
        EnderMcpApi.registerAdapter(adapter("my-mod", r -> r.tool("scan").description("Scans.").param(Param.integer("size", "Size.", 1, 9).required()).readOnly().handler(c -> new JsonObject())));
        EnderMcpApi.registerAdapter(adapter("worker", r -> {
            r.hint("Use worker_dig to dig.");
            r.tool("dig").description("Digs.").task(c -> { throw new AdapterException("no"); });
        }));
        EnderMcpApi.registerAdapter(adapter("lazy", r -> r.tool("x").description("x").readOnly().task(c -> null)));
        EnderMcpApi.registerAdapter(adapter("chatty", r -> r.hint("x".repeat(201))));
        EnderMcpApi.registerAdapter(adapter("crash", r -> {
            r.hint("never seen");
            r.tool("one").description("x").handler(c -> null);
            throw new NoClassDefFoundError("test");
        }));
        EnderMcpApi.registerAdapter(adapter("forgot", r -> r.tool("no_handler").description("x")));
        EnderMcpApi.registerAdapter(adapter("nodoc", r -> r.tool("x").handler(c -> null)));
        EnderMcpApi.registerAdapter(adapter("badname", r -> r.tool("Not OK").description("x").handler(c -> null)));
        EnderMcpApi.registerAdapter(adapter("Bad Id", r -> r.tool("x").description("x").handler(c -> null)));
        EnderMcpApi.registerAdapter(adapter(null, r -> {}));
        EnderMcpApi.registerAdapter(adapter("twice", r -> {
            r.tool("same").description("x").handler(c -> null);
            r.tool("same").description("x").handler(c -> null);
        }));

        ToolRegistry tools = new ToolRegistry(null);
        assertDoesNotThrow(() -> Adapters.load(tools));
        tools.freeze();
        List<ToolDefinition> list = tools.definitions();
        assertEquals(List.of("my_mod_scan", "worker_dig"), list.stream().map(ToolDefinition::name).toList());
        assertTrue(list.getFirst().readOnly());
        assertFalse(list.get(1).readOnly());
        assertTrue(list.get(1).description().contains("task_id"));
        assertEquals(Map.of("worker", "Use worker_dig to dig."), Adapters.hints());
        assertEquals(List.of("size"), list.getFirst().inputSchema().getAsJsonArray("required").asList().stream().map(e -> e.getAsString()).toList());

        assertThrows(IllegalStateException.class, () -> EnderMcpApi.registerAdapter(adapter("late", r -> {})));
    }
}
