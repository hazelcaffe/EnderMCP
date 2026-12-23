package io.github.hazelcaffe.endermcp.jdk;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;

/** Virtual threads before Java 21: ordinary daemon threads. See DowngradeJar in buildSrc for the names. */
public final class J_L_Thread {
    private J_L_Thread() {}

    public static Builder.OfVirtual ofVirtual() { return new Daemons(); }

    public interface Builder {
        interface OfVirtual extends Builder {
            OfVirtual name(String prefix, long start);
            ThreadFactory factory();
        }
    }

    private static final class Daemons implements Builder.OfVirtual {
        private String prefix = "";
        private long start;

        @Override public Builder.OfVirtual name(String prefix, long start) {
            this.prefix = prefix;
            this.start = start;
            return this;
        }
        @Override public ThreadFactory factory() {
            AtomicLong next = new AtomicLong(start);
            String name = prefix;
            return work -> {
                Thread thread = new Thread(work, name + next.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            };
        }
    }
}
