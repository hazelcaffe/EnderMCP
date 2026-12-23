package io.github.hazelcaffe.endermcp.jdk;

import java.util.Arrays;
import java.util.stream.Stream;

/** String before Java 11. See DowngradeJar in buildSrc for the names. */
public final class J_L_String {
    private J_L_String() {}

    public static boolean isBlank(String s) { return s.codePoints().allMatch(Character::isWhitespace); }
    public static Stream<String> lines(String s) {
        if (s.isEmpty()) return Stream.empty();
        String[] all = s.split("\\r\\n|\\r|\\n", -1);
        // A line break at the end doesn't start another line.
        return Arrays.stream(all, 0, all[all.length - 1].isEmpty() ? all.length - 1 : all.length);
    }
    public static String strip(String s) { return stripLeading(stripTrailing(s)); }
    public static String stripLeading(String s) {
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.codePointAt(i))) i += Character.charCount(s.codePointAt(i));
        return s.substring(i);
    }
    public static String stripTrailing(String s) {
        int i = s.length();
        while (i > 0 && Character.isWhitespace(s.codePointBefore(i))) i -= Character.charCount(s.codePointBefore(i));
        return s.substring(0, i);
    }
    public static String repeat(String s, int count) {
        if (count < 0) throw new IllegalArgumentException("count is negative: " + count);
        StringBuilder b = new StringBuilder(s.length() * count);
        for (int i = 0; i < count; i++) b.append(s);
        return b.toString();
    }
}
