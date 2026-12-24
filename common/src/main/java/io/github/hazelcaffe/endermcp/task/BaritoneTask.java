package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Baritone;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.regex.Pattern;

/** Runs one Baritone command until Baritone is done with it. */
public final class BaritoneTask extends Task {
    /** Baritone takes a moment to start, and pauses for a moment between two paths. */
    private static final int IDLE_TICKS = 20;
    private static final int KEPT_MESSAGES = 25;
    private static final Pattern TROUBLE = Pattern.compile(
            "\\b(can'?t|cannot|unable|fail(ed|s)?|no path|not? (found|known|valid|loaded)|missing|error|invalid|unknown|doesn'?t|don'?t|couldn'?t|expected|too (many|few))\\b", Pattern.CASE_INSENSITIVE);

    private final String command;
    private final Map<String, Object> settings;
    private final int maxTicks;
    private final Baritone baritone;
    private final Map<Item, Integer> before;
    private final Deque<String> says = new ArrayDeque<>();
    private boolean started;
    private boolean worked;
    private boolean paused;
    private boolean listening = true;
    private int idle;
    private int ticks;

    /** @param maxTicks when to stop commands that would go on for ever, or 0 */
    public BaritoneTask(EnderMcp mod, Minecraft mc, String command, Map<String, Object> settings, int maxTicks) throws ToolException {
        super(mod);
        this.command = command;
        this.settings = settings;
        this.maxTicks = maxTicks;
        this.before = Items.totals(mc.player.getInventory());
        try {
            this.baritone = new Baritone();
            // Not every version of Baritone has every setting. Say so before anything starts.
            for (String name : settings.keySet()) {
                try {
                    baritone.setting(name);
                } catch (NoSuchFieldException e) {
                    throw new ToolException("This version of Baritone has no setting " + name + ". Run the command without it.");
                }
            }
            // It would go on mining until nothing is left.
            if (command.matches("(?i)mine\\s+\\d+\\s.*") && !baritone.knowsDrops())
                throw new ToolException("This Baritone can't tell what blocks drop here, so it would not stop at that number. Run mine without the number and give seconds, or use the tool mine.");
        } catch (ReflectiveOperationException | LinkageError e) {
            throw problem(e);
        }
    }

    @Override public String label() { return "Baritone: " + command; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        try {
            if (!started) {
                started = true;
                for (var e : settings.entrySet()) baritone.setting(e.getKey()).change(e.getValue());
                baritone.<Component>listen(c -> hear(c.getString()));
                if (!baritone.execute(command)) throw new ToolException("Baritone has no such command: " + command);
                return null;
            }
            if (paused) {
                paused = false;
                quietly("resume");
            }
            ticks++;
            if (baritone.isBuildPaused()) throw new ToolException("Baritone stopped building. " + lastWords("It doesn't say why"));
            if (baritone.isBusy()) {
                worked = true;
                idle = 0;
            } else idle++;
            if (maxTicks > 0 && ticks >= maxTicks) return "stopped after " + maxTicks / 20 + " s, as asked";
            if (idle < IDLE_TICKS) return null;
            String last = says.peekLast();
            // This is also what Baritone says once everything ripe is harvested.
            if ("Farm failed".equals(last)) {
                if (CollectTask.gained(before, mc).size() == 0) throw new ToolException("Baritone finds nothing there that it can harvest, plant or pick up");
                return "Baritone finds nothing more to harvest, plant or pick up";
            }
            if (last != null && TROUBLE.matcher(last).find()) throw new ToolException("Baritone says: " + last);
            return worked ? "Baritone finished" : last != null ? "Baritone answered" : "Baritone had nothing to do";
        } catch (ReflectiveOperationException | LinkageError e) {
            throw problem(e);
        }
    }

    private String lastWords(String otherwise) { return says.isEmpty() ? otherwise : "It says: " + String.join(" | ", says); }

    private void hear(String line) {
        if (!listening) return;
        String text = line.replaceFirst("^\\[[^\\]]{1,20}]\\s*", "").strip();
        if (text.isEmpty()) return;
        says.addLast(text.length() > 300 ? text.substring(0, 300) + "..." : text);
        if (says.size() > KEPT_MESSAGES) says.removeFirst();
    }

    private void quietly(String command) {
        listening = false;
        try {
            baritone.execute(command);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            EnderMcp.LOG.error("Baritone did not accept '{}'", command, e);
        } finally {
            listening = true;
        }
    }

    private static ToolException problem(Throwable e) {
        Throwable cause = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
        EnderMcp.LOG.error("Baritone failed", cause);
        String instead = " Use EnderMCP's own tools instead, such as goto and mine";
        if (cause instanceof ClassNotFoundException || cause instanceof NoSuchMethodException || cause instanceof NoSuchFieldException || cause instanceof LinkageError)
            return new ToolException("This version of Baritone does not fit EnderMCP: it lacks " + cause.getMessage() + "." + instead);
        return new ToolException("Baritone failed (" + cause.getClass().getSimpleName() + (cause.getMessage() == null ? "" : ": " + cause.getMessage())
                + "). Its version may not fit." + instead);
    }

    @Override
    public void waiting(Minecraft mc) {
        if (!started || paused) return;
        paused = true;
        quietly("pause");
    }

    @Override
    public void end(Minecraft mc) {
        if (paused) quietly("resume");
        baritone.stop();
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("position", mc.player.blockPosition());
        try {
            Json.put(o, "doing", baritone.activeProcess());
            Json.put(o, "goal", baritone.goalText());
            Json.put(o, "eta_seconds", baritone.eta());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // Only nice to have.
        }
        JsonObject gained = CollectTask.gained(before, mc);
        if (gained.size() > 0) o.add("gained", gained);
        JsonArray lines = new JsonArray();
        says.forEach(s -> lines.add(Json.untrusted(s)));
        if (!lines.isEmpty()) o.add("baritone_says_untrusted", lines);
        return o;
    }
}
