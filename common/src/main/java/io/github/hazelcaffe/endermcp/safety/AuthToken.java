package io.github.hazelcaffe.endermcp.safety;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/** The random secret a client must present. It lives in one file and is never logged or shown. */
public final class AuthToken {
    static final int MIN_LENGTH = 32;
    private final byte[] digest;

    private AuthToken(String token) {
        this.digest = sha256(token);
    }

    /** Reads the token, or creates one with 256 random bits if the file is missing, empty or too short to be safe. */
    public static AuthToken loadOrCreate(Path file) throws IOException {
        if (Files.isRegularFile(file)) {
            String existing = Files.readString(file, StandardCharsets.UTF_8).strip();
            if (existing.startsWith("\uFEFF")) existing = existing.substring(1);
            if (existing.length() >= MIN_LENGTH) return new AuthToken(existing);
        }
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        String token = HexFormat.of().formatHex(random);
        Files.createDirectories(file.getParent());
        boolean posix = Files.getFileStore(file.getParent()).supportsFileAttributeView("posix");
        if (posix) {
            Files.deleteIfExists(file);
            Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        Files.writeString(file, token, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        return new AuthToken(token);
    }

    /** Compares digests of equal length in constant time, so timing reveals neither content nor length. */
    public boolean matches(String presented) {
        return MessageDigest.isEqual(digest, sha256(presented == null ? "" : presented));
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "AuthToken[hidden]";
    }
}
