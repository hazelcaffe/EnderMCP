package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;

import java.util.concurrent.CompletableFuture;

/** One started task and how it went. Changed only on the client thread. */
public final class TaskRecord {
    public enum Status { RUNNING, DONE, FAILED, CANCELLED }

    final String id;
    final Task task;
    final String label;
    final long startedMs = System.currentTimeMillis();
    Status status = Status.RUNNING;
    String reason;
    String waiting;
    long endedMs;
    JsonObject finalProgress;
    private final CompletableFuture<Void> ended = new CompletableFuture<>();

    TaskRecord(String id, Task task) {
        this.id = id;
        this.task = task;
        this.label = task.label();
    }

    public String id() { return id; }

    /** Completes when the task has ended, for whatever reason. Safe to wait for on any thread but the client's. */
    public CompletableFuture<Void> ended() { return ended; }
}
