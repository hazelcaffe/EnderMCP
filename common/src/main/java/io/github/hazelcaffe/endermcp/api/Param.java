package io.github.hazelcaffe.endermcp.api;

import io.github.hazelcaffe.endermcp.mcp.Schema;

/** One parameter of a tool. Optional unless {@link #required} is called. */
public final class Param {
    private final String name;
    private final Schema schema;
    private boolean required;

    private Param(String name, Schema schema) {
        if (!name.matches("[a-z][a-z0-9_]{0,39}")) throw new IllegalArgumentException("Bad parameter name: " + name);
        this.name = name;
        this.schema = schema;
    }

    public static Param string(String name, String description) { return new Param(name, Schema.string(description).length(0, 2000)); }

    /** A string that has to be one of these. */
    public static Param choice(String name, String description, String... values) { return new Param(name, Schema.string(description).oneOf(values)); }

    public static Param integer(String name, String description, int min, int max) { return new Param(name, Schema.integer(description).range(min, max)); }

    public static Param number(String name, String description, double min, double max) { return new Param(name, Schema.number(description).range(min, max)); }

    public static Param bool(String name, String description) { return new Param(name, Schema.bool(description)); }

    public static Param strings(String name, String description, int maxItems) {
        return new Param(name, Schema.array(Schema.string("One value.").length(0, 2000), description).items(0, maxItems));
    }

    public Param required() {
        required = true;
        return this;
    }

    /** For EnderMCP itself. */
    public void addTo(Object target) {
        Schema s = (Schema) target;
        if (required) s.require(name, schema);
        else s.prop(name, schema);
    }
}
