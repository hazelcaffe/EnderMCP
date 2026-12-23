package io.github.hazelcaffe.endermcp.game;

import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.tool.ToolException;

import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The only way from an HTTP thread to the game. Work is queued and runs at the start of the next client tick; the HTTP
 * thread waits for the result with a timeout. The client thread never waits for anything here.
 */
public final class ClientThread {
    private enum State { WAITING, RUNNING, ABANDONED }

    private static final class Job<T> {
        final Callable<T> work;
        final CompletableFuture<T> result = new CompletableFuture<>();
        final AtomicReference<State> state = new AtomicReference<>(State.WAITING);

        Job(Callable<T> work) { this.work = work; }

        void run() {
            // An abandoned job must never run later: the AI has already been told that it didn't happen.
            if (!state.compareAndSet(State.WAITING, State.RUNNING)) return;
            try {
                result.complete(work.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        }
    }

    private final Queue<Job<?>> queue = new ConcurrentLinkedQueue<>();
    private volatile boolean closed;

    /** Runs work on the client thread and returns its result. Must not be called from the client thread. */
    public <T> T call(long timeoutMs, Callable<T> work) throws ToolException {
        Job<T> job = new Job<>(work);
        queue.add(job);
        if (closed) drainClosed();
        try {
            return job.result.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            if (job.state.compareAndSet(State.WAITING, State.ABANDONED)) {
                queue.remove(job);
                throw new ToolException("The game did not respond within " + timeoutMs / 1000.0
                        + " s, and nothing was done. It may be loading or frozen. Try again in a few seconds.");
            }
            // It started just as time ran out. Give it a moment, because its effect is real.
            try {
                return job.result.get(2, TimeUnit.SECONDS);
            } catch (TimeoutException | InterruptedException again) {
                throw new ToolException("The game is taking too long. The action has started and may still finish. Check get_status.");
            } catch (ExecutionException failed) {
                throw unwrap(failed);
            }
        } catch (InterruptedException e) {
            job.state.compareAndSet(State.WAITING, State.ABANDONED);
            Thread.currentThread().interrupt();
            throw new ToolException("The request was interrupted.");
        } catch (ExecutionException e) {
            throw unwrap(e);
        }
    }

    private static ToolException unwrap(ExecutionException e) {
        if (e.getCause() instanceof ToolException t) return t;
        EnderMcp.LOG.error("A tool failed on the client thread", e.getCause());
        return new ToolException("Internal error in EnderMCP (" + e.getCause().getClass().getSimpleName()
                + "). Details are in the game log. Try a different approach.");
    }

    /** Called at the start of every client tick. Only runs what was queued before it started. */
    public void runQueued() {
        for (int n = queue.size(); n > 0; n--) {
            Job<?> job = queue.poll();
            if (job == null) return;
            job.run();
        }
    }

    /** Fails everything that is waiting, when the game shuts down. */
    public void close() {
        closed = true;
        drainClosed();
    }

    private void drainClosed() {
        for (Job<?> job; (job = queue.poll()) != null; ) {
            if (job.state.compareAndSet(State.WAITING, State.ABANDONED))
                job.result.completeExceptionally(new ToolException("Minecraft is closing."));
        }
    }
}
