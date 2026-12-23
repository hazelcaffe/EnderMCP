package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The rules every task follows, whatever it does. */
class PlayerControlTest {
    /** A game that does what the test says. */
    private static final class FakeBody implements PlayerControl.Body {
        String lost, screen;
        boolean dead, autoPause;
        float health = 20;
        int released, begun;

        @Override public void begin(Minecraft mc) { begun++; }
        @Override public boolean isDead(Minecraft mc) { return dead; }
        @Override public String lost(Minecraft mc) { return lost; }
        @Override public float health(Minecraft mc) { return health; }
        @Override public String blockedBy(Minecraft mc, Task task) { return screen; }
        @Override public boolean closeAutoPause(Minecraft mc) {
            boolean was = autoPause;
            if (was) screen = null;
            autoPause = false;
            return was;
        }
        @Override public void beginTick(Minecraft mc) {}
        @Override public void release(Minecraft mc) { released++; }
    }

    private interface Work { String tick(int n) throws ToolException; }

    private static final class FakeTask extends Task {
        final Work work;
        int ticks, ended, waited;
        boolean damageIsFine, failsToEnd;

        FakeTask(Work work) {
            super(null);
            this.work = work;
        }

        @Override public String label() { return "testing"; }
        @Override public String tick(Minecraft mc) throws ToolException { return work.tick(++ticks); }
        @Override public JsonObject progress(Minecraft mc) { return Json.obj("ticks", ticks); }
        @Override public void waiting(Minecraft mc) { waited++; }
        @Override public boolean expectsDamage() { return damageIsFine; }
        @Override public void end(Minecraft mc) {
            ended++;
            if (failsToEnd) throw new IllegalStateException("test");
        }
    }

    private final FakeBody body = new FakeBody();
    private final PlayerControl control = new PlayerControl(body);

    private JsonObject describe(TaskRecord r) { return control.describe(null, r); }

    private void assertEnded(TaskRecord r, FakeTask task, String status, String reason) {
        JsonObject o = describe(r);
        assertEquals(status, o.get("status").getAsString());
        assertEquals(reason, o.get("reason").getAsString());
        assertFalse(control.isBusy());
        assertTrue(r.ended().isDone());
        assertEquals(1, task.ended, "cleans up exactly once");
        assertTrue(body.released > 0, "keys are let go");
        int ticks = task.ticks;
        control.tick(null);
        assertEquals(ticks, task.ticks, "never runs again");
    }

    private static final Work FOREVER = n -> null;

    @Test void runsUntilTheTaskSaysItIsDone() throws ToolException {
        FakeTask task = new FakeTask(n -> n == 3 ? "mined 3/3" : null);
        TaskRecord r = control.start(null, task);
        control.tick(null);
        control.tick(null);
        assertEquals("running", describe(r).get("status").getAsString());
        assertEquals(2, describe(r).get("ticks").getAsInt());
        assertFalse(r.ended().isDone());
        control.tick(null);
        assertEnded(r, task, "done", "mined 3/3");
        assertEquals(3, describe(r).get("ticks").getAsInt(), "the final progress is kept");
    }

    @Test void aFailureKeepsItsReason() throws ToolException {
        FakeTask task = new FakeTask(n -> { throw new ToolException("inventory full, mined 21/32"); });
        TaskRecord r = control.start(null, task);
        control.tick(null);
        assertEnded(r, task, "failed", "stopped: inventory full, mined 21/32");
    }

    @Test void aBugInATaskEndsItButNotTheGame() throws ToolException {
        for (Work bug : new Work[]{n -> { throw new NullPointerException(); }, n -> { throw new NoSuchMethodError(); }, n -> { throw new StackOverflowError(); }}) {
            FakeTask task = new FakeTask(bug);
            TaskRecord r = control.start(null, task);
            assertDoesNotThrow(() -> control.tick(null));
            assertTrue(describe(r).get("reason").getAsString().startsWith("stopped: internal error"));
            assertEquals(1, task.ended);
        }
    }

    @Test void keysAreReleasedEvenIfCleaningUpFails() throws ToolException {
        FakeTask task = new FakeTask(n -> "done");
        task.failsToEnd = true;
        TaskRecord r = control.start(null, task);
        assertDoesNotThrow(() -> control.tick(null));
        assertEnded(r, task, "done", "done");
    }

    @Test void onlyOneTaskAtATime() throws ToolException {
        FakeTask first = new FakeTask(FOREVER), second = new FakeTask(FOREVER);
        TaskRecord r = control.start(null, first);
        ToolException e = assertThrows(ToolException.class, () -> control.start(null, second));
        assertTrue(e.getMessage().contains(r.id()) && e.getMessage().contains("cancel_task"), e.getMessage());
        assertSame(r, control.current());
        assertEquals(1, body.begun);
    }

    @Test void cancellingStopsAtOnce() throws ToolException {
        FakeTask task = new FakeTask(FOREVER);
        TaskRecord r = control.start(null, task);
        control.tick(null);
        control.stop("cancelled by the AI");
        assertEnded(r, task, "cancelled", "cancelled by the AI");
        int released = body.released;
        control.stop("again");
        assertEquals(1, task.ended);
        assertTrue(body.released > released, "stopping lets go of keys even when nothing runs");
    }

    @Test void endsWhenThePlayerDiesOrLeaves() throws ToolException {
        FakeTask task = new FakeTask(FOREVER);
        TaskRecord r = control.start(null, task);
        control.tick(null);
        body.lost = "the player died at 1, 2, 3";
        control.tick(null);
        assertEnded(r, task, "failed", "stopped: the player died at 1, 2, 3");
        assertEquals(1, task.ticks);
    }

    @Test void theDeadCannotStart() {
        body.dead = true;
        assertThrows(ToolException.class, () -> control.start(null, new FakeTask(FOREVER)));
        assertFalse(control.isBusy());
    }

    @Test void stopsWhenHurtAndLowOnHealth() throws ToolException {
        FakeTask task = new FakeTask(FOREVER);
        TaskRecord r = control.start(null, task);
        body.health = 12;
        control.tick(null);
        assertTrue(control.isBusy(), "one hit is no reason to stop");
        body.health = 5;
        control.tick(null);
        assertTrue(describe(r).get("reason").getAsString().contains("only 5.0 health"));
    }

    @Test void lowHealthAloneIsNoReasonToStop() throws ToolException {
        body.health = 4;
        control.start(null, new FakeTask(FOREVER));
        control.tick(null);
        body.health = 5;
        control.tick(null);
        assertTrue(control.isBusy());
    }

    @Test void fightingGoesOnWhenHurt() throws ToolException {
        FakeTask task = new FakeTask(FOREVER);
        task.damageIsFine = true;
        control.start(null, task);
        body.health = 3;
        control.tick(null);
        assertTrue(control.isBusy());
    }

    @Test void waitsWhileThePlayerUsesAScreen() throws ToolException {
        FakeTask task = new FakeTask(FOREVER);
        TaskRecord r = control.start(null, task);
        body.screen = "minecraft:chat";
        for (int i = 0; i < 1200; i++) control.tick(null);
        assertEquals(0, task.ticks);
        assertEquals(1200, task.waited, "told to stand still");
        assertEquals("waiting: minecraft:chat is open", describe(r).get("reason").getAsString());
        body.screen = null;
        control.tick(null);
        assertEquals(1, task.ticks);
        assertNull(describe(r).get("reason"));
        // The minute starts again with the next screen.
        body.screen = "minecraft:chat";
        for (int i = 0; i < 1200; i++) control.tick(null);
        assertTrue(control.isBusy());
        control.tick(null);
        assertEnded(r, task, "failed", "stopped: minecraft:chat stayed open for a minute. Close it and try again");
    }

    @Test void aPauseMenuFromLosingFocusIsClosed() throws ToolException {
        FakeTask task = new FakeTask(FOREVER);
        control.start(null, task);
        body.screen = "minecraft:pause_menu";
        body.autoPause = true;
        control.tick(null);
        control.tick(null);
        assertEquals(1, task.ticks);
    }

    @Test void remembersTheLatestTasksOnly() throws ToolException {
        TaskRecord first = null, last = null;
        for (int i = 0; i < 60; i++) {
            last = control.start(null, new FakeTask(n -> "ok"));
            if (first == null) first = last;
            control.tick(null);
        }
        String oldId = first.id();
        assertThrows(ToolException.class, () -> control.find(oldId));
        assertSame(last, control.find(last.id()));
        assertSame(last, control.latest());
    }
}
