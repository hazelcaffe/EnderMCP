package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchemaTest {
    private static final JsonObject SCHEMA = Schema.object()
            .require("block", Schema.string("Block").length(1, 20))
            .prop("count", Schema.integer("Count").range(1, 64))
            .prop("mode", Schema.string("Mode").oneOf("a", "b"))
            .prop("deep", Schema.object().require("x", Schema.number("X")))
            .prop("list", Schema.array(Schema.integer("N"), "Numbers").items(1, 3))
            .prop("flag", Schema.bool("Flag")).toJson();

    private static List<String> check(String json) {
        return Schema.check(SCHEMA, JsonParser.parseString(json));
    }

    @Test void acceptsValidArguments() {
        assertEquals(List.of(), check("{\"block\":\"minecraft:stone\",\"count\":5.0,\"mode\":\"a\",\"deep\":{\"x\":1.5},\"list\":[1,2],\"flag\":true}"));
    }

    @Test void reportsEveryProblemReadably() {
        List<String> p = check("{\"count\":65,\"mode\":\"c\",\"typo\":1,\"deep\":{},\"list\":[1,\"2\"],\"flag\":\"true\"}");
        assertTrue(p.contains("missing required argument 'block'"), p.toString());
        assertTrue(p.contains("count must be at most 64, got 65"), p.toString());
        assertTrue(p.stream().anyMatch(s -> s.startsWith("mode must be one of")), p.toString());
        assertTrue(p.stream().anyMatch(s -> s.startsWith("unknown argument 'typo'. Allowed: block")), p.toString());
        assertTrue(p.contains("missing required argument 'deep.x'"), p.toString());
        assertTrue(p.contains("list[1] must be an integer, got \"2\""), p.toString());
        assertTrue(p.contains("flag must be a boolean, got \"true\""), p.toString());
    }

    @Test void refusesNumbersThatAreNotWholeOrAreAbsurd() {
        assertFalse(check("{\"block\":\"a\",\"count\":1.5}").isEmpty());
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), () ->
                assertFalse(check("{\"block\":\"a\",\"count\":1e999999999}").isEmpty()));
    }

    @Test void nullIsNotAValue() {
        assertFalse(check("{\"block\":null}").isEmpty());
    }
}
