package io.github.hazelcaffe.endermcp.jdk;

/** JvmDowngrader sends every property here because Java 18 added some. See DowngradeJar in buildSrc for the names. */
public final class J_L_System {
    private J_L_System() {}

    public static String getProperty(String key) { return System.getProperty(key); }
    public static String getProperty(String key, String otherwise) { return System.getProperty(key, otherwise); }
}
