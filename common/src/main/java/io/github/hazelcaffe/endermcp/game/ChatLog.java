package io.github.hazelcaffe.endermcp.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The latest chat and system messages. Written on the client thread, read from anywhere. */
public final class ChatLog {
    private static final int CAPACITY = 200;

    public enum Kind { PLAYER, SYSTEM }

    public record Entry(long id, long timeMs, Kind kind, String sender, String text) {}

    private final Deque<Entry> entries = new ArrayDeque<>();
    private long nextId = 1;

    public synchronized void add(Kind kind, String sender, String text) {
        entries.addLast(new Entry(nextId++, System.currentTimeMillis(), kind, sender, text));
        if (entries.size() > CAPACITY) entries.removeFirst();
    }

    public synchronized long lastId() { return nextId - 1; }

    public synchronized List<Entry> after(long id, int limit) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (e.id > id) out.add(e);
        return out.size() <= limit ? out : new ArrayList<>(out.subList(out.size() - limit, out.size()));
    }

    /** Forgets everything, so one world's chat isn't shown in the next. Ids keep counting. */
    public synchronized void clear() { entries.clear(); }
}
