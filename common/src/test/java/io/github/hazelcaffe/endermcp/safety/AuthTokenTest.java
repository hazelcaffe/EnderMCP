package io.github.hazelcaffe.endermcp.safety;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AuthTokenTest {
    @TempDir Path dir;

    @Test void createsOnceAndReuses() throws Exception {
        Path file = dir.resolve("endermcp/token.txt");
        AuthToken first = AuthToken.loadOrCreate(file);
        String token = Files.readString(file);
        assertTrue(token.matches("[0-9a-f]{64}"));
        assertTrue(first.matches(token));
        assertTrue(AuthToken.loadOrCreate(file).matches(token));
        assertEquals(token, Files.readString(file));
    }

    @Test void rejectsEverythingElse() throws Exception {
        Path file = dir.resolve("token.txt");
        AuthToken auth = AuthToken.loadOrCreate(file);
        String token = Files.readString(file);
        assertFalse(auth.matches(null));
        assertFalse(auth.matches(""));
        assertFalse(auth.matches(token.substring(1)));
        assertFalse(auth.matches(token + "0"));
        assertFalse(auth.matches(token.toUpperCase()) && !token.equals(token.toUpperCase()));
        assertFalse(auth.toString().contains(token));
    }

    @Test void replacesTokensThatAreTooShort() throws Exception {
        Path file = dir.resolve("token.txt");
        for (String weak : new String[]{"", "   \n", "1234"}) {
            Files.writeString(file, weak);
            AuthToken auth = AuthToken.loadOrCreate(file);
            assertFalse(auth.matches(weak.strip()));
            assertEquals(64, Files.readString(file).length());
        }
    }

    @Test void acceptsAHandWrittenTokenWithLineEndings() throws Exception {
        Path file = dir.resolve("token.txt");
        String mine = "my-own-long-token-with-more-than-32-characters";
        Files.writeString(file, mine + "\r\n");
        assertTrue(AuthToken.loadOrCreate(file).matches(mine));
    }
}
