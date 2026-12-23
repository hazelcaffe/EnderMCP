package io.github.hazelcaffe.endermcp.jdk;

/** CharSequence before Java 15. See DowngradeJar in buildSrc for the names. */
public final class J_L_CharSequence {
    private J_L_CharSequence() {}

    public static boolean isEmpty(CharSequence text) { return text.length() == 0; }
}
