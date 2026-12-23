package io.github.hazelcaffe.endermcp.adapter;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.AdapterTask;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ScreenReader;
import io.github.hazelcaffe.endermcp.api.TaskHandler;
import io.github.hazelcaffe.endermcp.api.ToolBuilder;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.api.ToolHandler;
import io.github.hazelcaffe.endermcp.game.ScreenView;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Args;
import io.github.hazelcaffe.endermcp.tool.Tool;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import io.github.hazelcaffe.endermcp.tools.TaskTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Runs the code of other mods' adapters so that nothing they do wrong can break the game or the other tools. */
public final class Adapters {
    /** A slow handler freezes the game, so its author should hear about it. */
    private static final long SLOW_NANOS = 100_000_000;
    private static final int MAX_RESULT = 100_000;
    private static final int MAX_HINT = 200;

    private record Reader(String modId, ScreenReader reader) {}

    private static final List<EnderMcpAdapter> WAITING = new ArrayList<>();
    private static final List<Reader> READERS = new ArrayList<>();
    private static final Set<String> COMPLAINED = new HashSet<>();
    private static final Map<String, String> HINTS = new LinkedHashMap<>();
    private static final Map<String, String> RESERVED_KEYS = new LinkedHashMap<>();
    private static boolean closed;

    private Adapters() {}

    public static synchronized void add(EnderMcpAdapter adapter) {
        if (closed) throw new IllegalStateException("Too late: EnderMCP has started. Register adapters while mods are being initialised.");
        WAITING.add(java.util.Objects.requireNonNull(adapter));
    }

    /** Adds one of this mod's own adapters. An old version of the other mod may lack what it needs. */
    public static void addBuiltIn(String modId, java.util.function.Supplier<EnderMcpAdapter> adapter) {
        try {
            add(adapter.get());
        } catch (LinkageError e) {
            EnderMcp.LOG.error("The adapter for {} doesn't fit the installed version", modId, e);
        }
    }

    /** Registers what all adapters offer. Called once, just before the server starts. */
    public static synchronized void load(ToolRegistry tools) {
        closed = true;
        Set<String> seen = new HashSet<>();
        for (EnderMcpAdapter adapter : WAITING) {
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
                if (c.hint != null) HINTS.put(id, c.hint);
                RESERVED_KEYS.putAll(c.keys);
                EnderMcp.LOG.info("Adapter for {} added {} tools and {} screen readers", id, c.tools.size(), c.readers.size());
            } catch (Throwable t) {
                if (isFatal(t)) throw t;
                EnderMcp.LOG.error("The adapter {} is not used, because it failed to register", name, t);
            }
        }
        WAITING.clear();
    }

    /** What the adapters want the AI to know, by mod ID. */
    public static synchronized Map<String, String> hints() { return new LinkedHashMap<>(HINTS); }

    /** Keys that only the player may press, with the reason. */
    public static synchronized Map<String, String> reservedKeys() { return new LinkedHashMap<>(RESERVED_KEYS); }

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
        if (COMPLAINED.add(what)) EnderMcp.LOG.error("The adapter code of {} failed", what, t);
        else EnderMcp.LOG.error("The adapter code of {} failed again: {}", what, t.toString());
    }

    private static final class Collector implements AdapterRegistrar {
        private final String modId;
        private final List<Tool> tools = new ArrayList<>();
        private final List<Reader> readers = new ArrayList<>();
        private int open;
        private final Map<String, String> keys = new LinkedHashMap<>();
        private String hint;

        Collector(String modId) { this.modId = modId; }

        @Override public ToolBuilder tool(String name) {
            open++;
            return new Builder(this, modId.replace('-', '_') + "_" + name);
        }

        @Override public void screenReader(ScreenReader reader) { readers.add(new Reader(modId, java.util.Objects.requireNonNull(reader))); }

        @Override public void reserveKey(String key, String reason) { keys.put(java.util.Objects.requireNonNull(key), java.util.Objects.requireNonNull(reason)); }

        @Override public void hint(String hint) {
            if (hint.isBlank() || hint.length() > MAX_HINT) throw new IllegalArgumentException("a hint needs 1 to " + MAX_HINT + " characters");
            this.hint = hint.strip().replace('\n', ' ');
        }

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
            java.util.Objects.requireNonNull(handler);
            add(readOnly ? Tool.Access.SEE : Tool.Access.ACT, "", (args, ctx) -> ToolResult.json(ctx.onClient(mc -> {
                if (!readOnly) ctx.mod().playerControl().requireIdle();
                return run(name, handler, new Call(mc, args));
            })));
        }

        @Override public void task(TaskHandler handler) {
            java.util.Objects.requireNonNull(handler);
            if (readOnly) throw new IllegalStateException(name + " is a task, so it can't be read-only");
            add(Tool.Access.ACT, TaskTools.TASK_NOTE, (args, ctx) -> TaskTools.run(ctx, mc -> {
                AdapterTask[] task = {null};
                run(name, call -> {
                    task[0] = java.util.Objects.requireNonNull(handler.start(call), "no task");
                    return JsonNull.INSTANCE;
                }, new Call(mc, args));
                return task[0] instanceof BuiltInTask b ? b.task() : new Wrapped(ctx.mod(), name, task[0]);
            }));
        }

        private void add(Tool.Access access, String note, Tool.Handler handler) {
            if (description == null || description.isBlank()) throw new IllegalStateException(name + " needs a description");
            if (owner.tools.stream().anyMatch(t -> t.name().equals(name))) throw new IllegalStateException("there are two tools called " + name);
            owner.open--;
            owner.tools.add(new Tool(name, name.replace('_', ' '), description + note + " (Added by the mod " + owner.modId + ".)", schema, access, handler));
        }
    }

    /** Lets this mod's own adapters use its tasks, which can walk and click. */
    public record BuiltInTask(Task task) implements AdapterTask {
        @Override public String label() { return task.label(); }

        @Override public String tick(Minecraft minecraft) { throw new IllegalStateException(); }
    }

    /** Runs another mod's task so that its mistakes end only the task. */
    private static final class Wrapped extends Task {
        private final String tool;
        private final String label;
        private final AdapterTask task;

        Wrapped(EnderMcp mod, String tool, AdapterTask task) throws ToolException {
            super(mod);
            this.tool = tool;
            this.task = task;
            String text = guard(task::label);
            this.label = text == null ? tool : text;
        }

        private interface Part<T> {
            T get() throws Exception;
        }

        private <T> T guard(Part<T> part) throws ToolException {
            try {
                return part.get();
            } catch (AdapterException e) {
                throw new ToolException(e.getMessage() == null ? "The task failed without saying why" : e.getMessage());
            } catch (Throwable t) {
                if (isFatal(t)) throw (Error) t;
                complain(tool, t);
                throw new ToolException("the mod behind " + tool + " failed (" + t.getClass().getSimpleName() + "). This isn't something you did wrong. Use other tools instead");
            }
        }

        @Override public String label() { return label; }

        @Override public String tick(Minecraft mc) throws ToolException { return guard(() -> task.tick(mc)); }

        @Override public JsonObject progress(Minecraft mc) {
            try {
                JsonObject o = guard(() -> task.progress(mc));
                return o != null && o.toString().length() <= MAX_RESULT ? o : new JsonObject();
            } catch (ToolException e) {
                return new JsonObject();
            }
        }

        @Override public boolean usesScreen(Screen screen) {
            try {
                return guard(() -> task.usesScreen(screen));
            } catch (ToolException e) {
                return false;
            }
        }

        @Override public void waiting(Minecraft mc) { quietly(() -> task.waiting(mc)); }

        @Override public void end(Minecraft mc) { quietly(() -> task.end(mc)); }

        private void quietly(Runnable part) {
            try {
                guard(() -> {
                    part.run();
                    return null;
                });
            } catch (ToolException e) {
                // Logged already.
            }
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
        } catch (ToolException e) {
            // From this mod's own adapters.
            throw e;
        } catch (Throwable t) {
            if (isFatal(t)) throw (Error) t;
            complain(name, t);
            throw new ToolException("The mod behind " + name + " failed (" + t.getClass().getSimpleName() + "). This isn't something you did wrong. Use other tools instead.");
        }
        long took = System.nanoTime() - start;
        if (took > SLOW_NANOS) EnderMcp.LOG.warn("The adapter tool {} held up the game for {} ms", name, took / 1_000_000);
        if (blocked != null) throw new ToolException("EnderMCP blocked " + blocked + ".");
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
