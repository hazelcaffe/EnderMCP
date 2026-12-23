package io.github.hazelcaffe.endermcp.jdk;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;

/** Files before Java 11. See DowngradeJar in buildSrc for the names. */
public final class J_N_F_Files {
    private J_N_F_Files() {}

    public static String readString(Path file) throws IOException { return readString(file, StandardCharsets.UTF_8); }
    public static String readString(Path file, Charset charset) throws IOException {
        return charset.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString();
    }
    public static Path writeString(Path file, CharSequence text, OpenOption... options) throws IOException { return writeString(file, text, StandardCharsets.UTF_8, options); }
    public static Path writeString(Path file, CharSequence text, Charset charset, OpenOption... options) throws IOException {
        return Files.write(file, text.toString().getBytes(charset), options);
    }
}
