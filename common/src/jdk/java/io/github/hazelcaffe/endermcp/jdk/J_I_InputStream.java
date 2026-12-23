package io.github.hazelcaffe.endermcp.jdk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** InputStream before Java 11. See DowngradeJar in buildSrc for the names. */
public final class J_I_InputStream {
    private J_I_InputStream() {}

    public static byte[] readAllBytes(InputStream in) throws IOException { return readNBytes(in, Integer.MAX_VALUE); }
    public static byte[] readNBytes(InputStream in, int length) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        while (length > 0) {
            int n = in.read(buffer, 0, Math.min(buffer.length, length));
            if (n < 0) break;
            out.write(buffer, 0, n);
            length -= n;
        }
        return out.toByteArray();
    }
}
