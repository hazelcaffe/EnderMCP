package io.github.hazelcaffe.endermcp.jdk;

/** Math before Java 21. See DowngradeJar in buildSrc for the names. */
public final class J_L_Math {
    private J_L_Math() {}

    public static int clamp(long value, int min, int max) { return (int) Math.min(max, Math.max(value, min)); }
    public static long clamp(long value, long min, long max) { return Math.min(max, Math.max(value, min)); }
    public static double clamp(double value, double min, double max) { return Math.min(max, Math.max(value, min)); }
    public static float clamp(float value, float min, float max) { return Math.min(max, Math.max(value, min)); }
}
