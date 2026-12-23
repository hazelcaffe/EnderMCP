package io.github.hazelcaffe.endermcp.jdk;

/** HexFormat before Java 17. See DowngradeJar in buildSrc for the names. */
public final class J_U_HexFormat {
    public static J_U_HexFormat of() { return new J_U_HexFormat(); }

    public String formatHex(byte[] bytes) {
        StringBuilder b = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) b.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return b.toString();
    }
}
