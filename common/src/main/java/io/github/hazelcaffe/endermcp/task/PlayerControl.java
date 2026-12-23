package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.safety.AiScope;
import io.github.hazelcaffe.endermcp.task.TaskRecord.Status;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.LinkedHashMap;
import java.util.Map;

/** Runs the one task that may steer the player, and cleans up after it. Client thread only. */
public final class PlayerControl {
    private static final int KEPT = 50;
    private static final int MAX_WAIT_TICKS = 60 * 20;
    private static final float LOW_HEALTH = 6;

    /** What the runner needs to know about the game. Separate, so its rules can be tested without one. */
    public interface Body {
        /** Remembers the player and the world that a new task starts with. */
        void begin(Minecraft mc);

        boolean isDead(Minecraft mc);

        /** Why the running task can't go on at all, or null. */
        String lost(Minecraft mc);

        float health(Minecraft mc);

        /** The name of an open screen that the task doesn't use, or null. */
        String blockedBy(Minecraft mc, Task task);

        /** Closes a pause menu that only opened because the window lost focus. */
        boolean closeAutoPause(Minecraft mc);

        void beginTick(Minecraft mc);

        /** Lets go of every key and button. */
        void release(Minecraft mc);
    }

    private final Body body;
    private final Map<String, TaskRecord> records = new LinkedHashMap<>();
    private TaskRecord current;
    private float health;
    private int waited;
    private int nextId = 1;

    public PlayerControl(Body body) { this.body = body; }

    public TaskRecord start(Minecraft mc, Task task) throws ToolException {
        requireIdle();
        if (body.isDead(mc)) throw new ToolException("The player is dead. Use click_button on the Respawn button first.");
        TaskRecord r = new TaskRecord("t" + nextId++, task);
        records.put(r.id, r);
        if (records.size() > KEPT) records.remove(records.keySet().iterator().next());
        body.begin(mc);
        current = r;
        health = body.health(mc);
        waited = 0;
        return r;
    }

    public boolean isBusy() { return current != null; }

    /** For tools that act at once. They would fight with a running task. */
    public void requireIdle() throws ToolException {
        if (current != null) throw new ToolException("Task " + current.id + " (" + current.label + ") is still running, and only one can control the player. "
                + "Wait for it with task_status, or stop it with cancel_task.");
    }

    /** Called once per client tick, after queued requests. */
    public void tick(Minecraft mc) {
        body.beginTick(mc);
        if (current == null) return;
        String lost = body.lost(mc);
        if (lost != null) {
            end(mc, Status.FAILED, "stopped: " + lost);
            return;
        }
        float now = body.health(mc);
        if (now < health && now <= LOW_HEALTH && !current.task.expectsDamage()) {
            end(mc, Status.FAILED, "stopped: the player was hurt and has only " + now + " health. Get safe and eat first");
            return;
        }
        health = now;
        try {
            if (isWaiting(mc)) return;
            String[] done = {null};
            // A block or item of some mod might send a command when used. That isn't what the AI was allowed to do.
            String blocked = AiScope.run(() -> done[0] = current.task.tick(mc));
            if (blocked != null) end(mc, Status.FAILED, "stopped: EnderMCP blocked " + blocked);
            else if (done[0] != null) end(mc, Status.DONE, done[0]);
        } catch (ToolException e) {
            end(mc, Status.FAILED, "stopped: " + e.getMessage());
        } catch (Exception | LinkageError | StackOverflowError e) {
            EnderMcp.LOG.error("Task {} failed", current.label, e);
            end(mc, Status.FAILED, "stopped: internal error in EnderMCP (" + e.getClass().getSimpleName() + "), details are in the game log");
        }
    }

    /** Whether a screen that isn't the task's own is in the way. The player may have opened the chat for a moment. */
    private boolean isWaiting(Minecraft mc) {
        String screen = body.blockedBy(mc, current.task);
        if (screen == null) {
            current.waiting = null;
            waited = 0;
            return false;
        }
        current.task.waiting(mc);
        if (body.closeAutoPause(mc)) return true;
        current.waiting = "waiting: " + screen + " is open";
        if (++waited > MAX_WAIT_TICKS) end(mc, Status.FAILED, "stopped: " + screen + " stayed open for a minute. Close it and try again");
        return true;
    }

    private void end(Minecraft mc, Status status, String reason) {
        TaskRecord r = current;
        current = null;
        r.status = status;
        r.reason = reason;
        r.waiting = null;
        r.endedMs = System.currentTimeMillis();
        // Each part has to happen, whatever goes wrong in the others.
        guarded(r, () -> r.finalProgress = progress(mc, r));
        guarded(r, () -> r.task.end(mc));
        guarded(r, () -> body.release(mc));
        r.ended().complete(null);
    }

    /** Ends the running task and lets go of every key right now, not on the next tick. */
    public void stop(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (current != null) end(mc, Status.CANCELLED, reason);
        body.release(mc);
    }

    private static void guarded(TaskRecord r, Runnable part) {
        try {
            part.run();
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            EnderMcp.LOG.error("Task {} failed while ending", r.label, e);
        }
    }

    /** Null after the player has left the world. */
    private JsonObject progress(Minecraft mc, TaskRecord r) { return mc != null && mc.player == null ? null : r.task.progress(mc); }

    public TaskRecord find(String id) throws ToolException {
        TaskRecord r = records.get(id);
        if (r == null) throw new ToolException("There is no task '" + id + "'." + (current == null ? " Nothing is running." : " The running one is " + current.id + "."));
        return r;
    }

    public TaskRecord current() { return current; }

    /** The latest task, running or not, or null. */
    public TaskRecord latest() {
        TaskRecord last = null;
        for (TaskRecord r : records.values()) last = r;
        return last;
    }

    public JsonObject describe(Minecraft mc, TaskRecord r) {
        boolean running = r.status == Status.RUNNING;
        JsonObject o = Json.obj("task_id", r.id, "task", r.label, "status", r.status.name().toLowerCase(java.util.Locale.ROOT), "reason", running ? r.waiting : r.reason);
        JsonObject progress = running ? progress(mc, r) : r.finalProgress;
        if (progress != null) progress.entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
        Json.put(o, "seconds", ((running ? System.currentTimeMillis() : r.endedMs) - r.startedMs) / 1000.0);
        return o;
    }

    /** For a tool result: the task, and once it has ended also whether the player can safely stay there. */
    public JsonObject report(Minecraft mc, TaskRecord r) {
        JsonObject o = describe(mc, r);
        if (r.status != Status.RUNNING) Json.put(o, "danger", danger(mc));
        return o;
    }

    /** Tells the AI when the player won't survive just standing there. Null if all is well. */
    public static String danger(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || p.isDeadOrDying()) return null;
        if (p.isInLava()) return "The player is in lava. Get out at once with goto";
        if (p.isUnderWater() && p.getAirSupply() < p.getMaxAirSupply()) return "The player is under water and has air for " + Math.max(0, p.getAirSupply() / 20) + " s. Get out with goto to a place on land";
        return p.isOnFire() ? "The player is burning. Go into water or away from the fire" : null;
    }

    public String label() { return current == null ? null : current.label; }
}
