package io.github.hazelcaffle.mcmcp.adapter;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.api.AdapterException;
import io.github.hazelcaffle.mcmcp.api.AdapterRegistrar;
import io.github.hazelcaffle.mcmcp.api.McMcpAdapter;
import io.github.hazelcaffle.mcmcp.api.Param;
import io.github.hazelcaffle.mcmcp.api.ScreenReader;
import io.github.hazelcaffle.mcmcp.api.ToolBuilder;
import io.github.hazelcaffle.mcmcp.api.ToolCall;
import io.github.hazelcaffle.mcmcp.api.ToolHandler;
import io.github.hazelcaffle.mcmcp.game.ScreenView;
import io.github.hazelcaffle.mcmcp.mcp.Schema;
import io.github.hazelcaffle.mcmcp.mcp.ToolResult;
import io.github.hazelcaffle.mcmcp.safety.AiScope;
import io.github.hazelcaffle.mcmcp.tool.Args;
import io.github.hazelcaffle.mcmcp.tool.Tool;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import io.github.hazelcaffle.mcmcp.tool.ToolRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Runs the code of other mods' adapters so that nothing they do wrong can break the game or the other tools. */
public final class Adapters {
    /** A slow handler freezes the game, so its author should hear about it. */
    private static final long SLOW_NANOS = 100_000_000;
    private static final int MAX_RESULT = 100_000;

    private record Reader(String modId, ScreenReader reader) {}

    private static final List<McMcpAdapter> WAITING = new ArrayList<>();
    private static final List<Reader> READERS = new ArrayList<>();
    private static final Set<String> COMPLAINED = new HashSet<>();
    private static boolean closed;

    private Adapters() {}

    public static synchronized void add(McMcpAdapter adapter) {
        if (closed) throw new IllegalStateException("Too late: mc-mcp has started. Register adapters while mods are being initialised.");
        WAITING.add(java.util.Objects.requireNonNull(adapter));
    }

    /** Adds one of this mod's own adapters. An old version of the other mod may lack what it needs. */
    public static void addBuiltIn(String modId, java.util.function.Supplier<McMcpAdapter> adapter) {
        try {
            add(adapter.get());
        } catch (LinkageError e) {
            McMcp.LOG.error("The adapter for {} doesn't fit the installed version", modId, e);
        }
    }

    /** Registers what all adapters offer. Called once, just before the server starts. */
    public static synchronized void load(ToolRegistry tools) {
        closed = true;
        Set<String> seen = new HashSet<>();
        for (McMcpAdapter adapter : WAITING) {
            String name = adapter.getClass().getName();
            try {
                String id = adapter.modId();
                if (id == null || !id.matches("[a-z][a-z0-9_-]{1,63}")) throw new IllegalArgumentException("bad mod ID: " + id);
                if (!seen.add(id)) throw new IllegalArgumentException("there is already an adapter for " + id);
                Collector c = new Collector(id);
                adapter.register(c);
                c.finish();
                for (Tool t : c.tools) if (tools.has(t.name())) throw new IllegalStateException("there is already a tool called " + t.name());
                for (Tool t : c.tools) tools.add(t);
                READERS.addAll(c.readers);
                McMcp.LOG.info("Adapter for {} added {} tools and {} screen readers", id, c.tools.size(), c.readers.size());
            } catch (Throwable t) {
                if (isFatal(t)) throw t;
                McMcp.LOG.error("The adapter {} is not used, because it failed to register", name, t);
            }
        }
        WAITING.clear();
    }

    /** Running out of memory isn't the adapter's fault alone and can't be handled here. */
    private static boolean isFatal(Throwable t) { return t instanceof VirtualMachineError && !(t instanceof StackOverflowError); }

    /** Adds what the readers know about a screen. */
    public static void read(Screen screen, ScreenView view, JsonObject into) {
        for (Reader r : READERS) {
            try {
                if (!r.reader.canRead(screen)) continue;
                JsonObject o = r.reader.read(screen, new ScreenReader.Positions() {
                    @Override public int x(double guiX) { return view.toImage(guiX); }

                    @Override public int y(double guiY) { return view.toImage(guiY); }
                });
                if (o != null && o.toString().length() <= MAX_RESULT) into.add(r.modId, o);
                else if (o != null) into.addProperty(r.modId, "The result of this screen reader was too large.");
            } catch (Throwable t) {
                if (isFatal(t)) throw t;
                complain(r.modId + " screen reader", t);
                into.addProperty(r.modId, "The screen reader of this mod failed. The rest of this result is complete.");
            }
        }
    }

    /** The whole stack trace the first time, one line after that. */
    private static synchronized void complain(String what, Throwable t) {
        if (COMPLAINED.add(what)) McMcp.LOG.error("The adapter code of {} failed", what, t);
        else McMcp.LOG.error("The adapter code of {} failed again: {}", what, t.toString());
    }

    private static final class Collector implements AdapterRegistrar {
        private final String modId;
        private final List<Tool> tools = new ArrayList<>();
        private final List<Reader> readers = new ArrayList<>();
        private int open;

        Collector(String modId) { this.modId = modId; }

        @Override public ToolBuilder tool(String name) {
            open++;
            return new Builder(this, modId.replace('-', '_') + "_" + name);
        }

        @Override public void screenReader(ScreenReader reader) { readers.add(new Reader(modId, java.util.Objects.requireNonNull(reader))); }

        void finish() { if (open > 0) throw new IllegalStateException(open + " tools have no handler"); }
    }

    private static final class Builder implements ToolBuilder {
        private final Collector owner;
        private final String name;
        private final Schema schema = Schema.object();
        private String description;
        private boolean readOnly;

        Builder(Collector owner, String name) {
            if (!name.matches("[a-z0-9_]{1,64}")) throw new IllegalArgumentException("Bad tool name: " + name);
            this.owner = owner;
            this.name = name;
        }

        @Override public ToolBuilder description(String description) {
            this.description = description;
            return this;
        }

        @Override public ToolBuilder param(Param param) {
            param.addTo(schema);
            return this;
        }

        @Override public ToolBuilder readOnly() {
            readOnly = true;
            return this;
        }

        @Override public void handler(ToolHandler handler) {
            if (description == null || description.isBlank()) throw new IllegalStateException(name + " needs a description");
            java.util.Objects.requireNonNull(handler);
            if (owner.tools.stream().anyMatch(t -> t.name().equals(name))) throw new IllegalStateException("there are two tools called " + name);
            owner.open--;
            owner.tools.add(new Tool(name, name.replace('_', ' '), description + " (Added by the mod " + owner.modId + ".)", schema,
                    readOnly ? Tool.Access.SEE : Tool.Access.ACT, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> {
                if (!readOnly) ctx.mod().playerControl().requireIdle();
                return run(name, handler, new Call(mc, args));
            }))));
        }
    }

    private static JsonElement run(String name, ToolHandler handler, Call call) throws ToolException {
        long start = System.nanoTime();
        JsonElement[] result = {null};
        String blocked;
        try {
            blocked = AiScope.run(() -> result[0] = handler.run(call));
        } catch (AdapterException e) {
            throw new ToolException(e.getMessage() == null ? "The tool failed without saying why." : e.getMessage());
        } catch (Throwable t) {
            if (isFatal(t)) throw (Error) t;
            complain(name, t);
            throw new ToolException("The mod behind " + name + " failed (" + t.getClass().getSimpleName() + "). This isn't something you did wrong. Use other tools instead.");
        }
        long took = System.nanoTime() - start;
        if (took > SLOW_NANOS) McMcp.LOG.warn("The adapter tool {} held up the game for {} ms", name, took / 1_000_000);
        if (blocked != null) throw new ToolException("mc-mcp blocked " + blocked + ".");
        if (result[0] == null) throw new ToolException(name + " returned nothing. It may still have worked.");
        if (result[0].toString().length() > MAX_RESULT) throw new ToolException("The result of " + name + " was too large. Ask for less.");
        return result[0];
    }

    private record Call(Minecraft minecraft, Args args) implements ToolCall {
        @Override public boolean has(String name) { return args.has(name); }

        @Override public String string(String name, String fallback) { return args.str(name, fallback); }

        @Override public int integer(String name, int fallback) { return args.integer(name, fallback); }

        @Override public double number(String name, double fallback) { return args.number(name, fallback); }

        @Override public boolean bool(String name, boolean fallback) { return args.bool(name, fallback); }

        @Override public List<String> strings(String name) { return args.strings(name); }
    }
}
