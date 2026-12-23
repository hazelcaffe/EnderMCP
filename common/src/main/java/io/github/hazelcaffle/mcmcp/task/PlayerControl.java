package io.github.hazelcaffle.mcmcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.game.Screens;
import io.github.hazelcaffle.mcmcp.task.TaskRecord.Status;
import io.github.hazelcaffle.mcmcp.tool.Json;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.Map;

/** Runs the one task that may steer the player, and cleans up after it. Client thread only. */
public final class PlayerControl {
    private static final int KEPT = 50;
    private static final int MAX_WAIT_TICKS = 60 * 20;
    private static final float LOW_HEALTH = 6;

    private final McMcp mod;
    private final Map<String, TaskRecord> records = new LinkedHashMap<>();
    private TaskRecord current;
    private Level level;
    private LocalPlayer player;
    private float health;
    private int waited;
    private int nextId = 1;

    public PlayerControl(McMcp mod) { this.mod = mod; }

    public TaskRecord start(Minecraft mc, Task task) throws ToolException {
        requireIdle();
        if (mc.player.isDeadOrDying()) throw new ToolException("The player is dead. Use click_button on the Respawn button first.");
        TaskRecord r = new TaskRecord("t" + nextId++, task);
        records.put(r.id, r);
        if (records.size() > KEPT) records.remove(records.keySet().iterator().next());
        current = r;
        level = mc.level;
        player = mc.player;
        health = mc.player.getHealth();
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
        mod.controls().beginTick(mc);
        if (current == null) return;
        String problem = mod.gate().actionProblem(mc);
        if (problem != null) {
            end(mc, Status.FAILED, mc.level == null ? "stopped: the player left the world" : "stopped: " + problem);
            return;
        }
        LocalPlayer p = mc.player;
        if (mc.level != level) {
            end(mc, Status.FAILED, "stopped: the player is now in " + mc.level.dimension().location());
            return;
        }
        // After an instant respawn there is a new player object, and the dead one was never seen.
        if (p != player || p.isDeadOrDying()) {
            end(mc, Status.FAILED, "stopped: the player died at " + player.blockPosition().toShortString());
            return;
        }
        if (p.getHealth() < health && p.getHealth() <= LOW_HEALTH && !current.task.expectsDamage()) {
            end(mc, Status.FAILED, "stopped: the player was hurt and has only " + p.getHealth() + " health. Get safe and eat first");
            return;
        }
        health = p.getHealth();
        if (isWaiting(mc)) return;
        try {
            String done = current.task.tick(mc);
            if (done != null) end(mc, Status.DONE, done);
        } catch (ToolException e) {
            end(mc, Status.FAILED, "stopped: " + e.getMessage());
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            McMcp.LOG.error("Task {} failed", current.label, e);
            end(mc, Status.FAILED, "stopped: internal error in mc-mcp (" + e.getClass().getSimpleName() + "), details are in the game log");
        }
    }

    /** Whether a screen that isn't the task's own is in the way. The player may have opened the chat for a moment. */
    private boolean isWaiting(Minecraft mc) {
        if (mc.screen == null && !mc.isPaused() || mc.screen != null && current.task.usesScreen(mc.screen)) {
            current.waiting = null;
            waited = 0;
            return false;
        }
        if (mc.screen != null && mod.closeAutoPause(mc)) return true;
        String name = mc.screen == null ? "a menu" : Screens.name(mc.screen);
        current.waiting = "waiting: " + name + " is open";
        if (++waited > MAX_WAIT_TICKS) end(mc, Status.FAILED, "stopped: " + name + " stayed open for a minute. Close it and try again");
        return true;
    }

    private void end(Minecraft mc, Status status, String reason) {
        TaskRecord r = current;
        current = null;
        r.status = status;
        r.reason = reason;
        r.waiting = null;
        r.endedMs = System.currentTimeMillis();
        try {
            if (mc.player != null) r.finalProgress = r.task.progress(mc);
            r.task.end(mc);
        } catch (RuntimeException | LinkageError e) {
            McMcp.LOG.error("Task {} failed while ending", r.label, e);
        } finally {
            mod.controls().clear();
            r.ended().complete(null);
        }
    }

    /** Ends the running task and lets go of every key right now, not on the next tick. */
    public void stop(String reason) {
        if (current != null) end(Minecraft.getInstance(), Status.CANCELLED, reason);
        mod.controls().clear();
        mod.input().releaseAll(Minecraft.getInstance());
    }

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
        JsonObject progress = running && mc.player != null ? r.task.progress(mc) : r.finalProgress;
        if (progress != null) progress.entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
        Json.put(o, "seconds", ((running ? System.currentTimeMillis() : r.endedMs) - r.startedMs) / 1000.0);
        return o;
    }

    public String label() { return current == null ? null : current.label; }
}
