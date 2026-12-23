package io.github.hazelcaffe.endermcp.jdk;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/** Executors before Java 21. See DowngradeJar in buildSrc for the names. */
public final class J_U_C_Executors {
    private J_U_C_Executors() {}

    public static ExecutorService newThreadPerTaskExecutor(ThreadFactory factory) { return Executors.newCachedThreadPool(factory); }
}
