package io.github.hazelcaffe.endermcp.safety;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerAllowlistTest {
    @Test void matchesHostAndPortExactly() {
        ServerAllowlist list = new ServerAllowlist(Arrays.asList("Play.Example.com", "10.0.0.5:25570", "[::1]:25565", null, " "));
        assertTrue(list.allows("play.example.com"));
        assertTrue(list.allows("play.example.com:25565"));
        assertTrue(list.allows("PLAY.example.com."));
        assertTrue(list.allows("10.0.0.5:25570"));
        assertTrue(list.allows("::1"));
        assertFalse(list.allows("10.0.0.5"));
        assertFalse(list.allows("play.example.com:25566"));
        assertFalse(list.allows("evil.play.example.com"));
        assertFalse(list.allows("play.example.com.evil.net"));
        assertFalse(list.allows("example.com"));
        assertFalse(list.allows(null));
        assertFalse(list.allows(""));
        assertFalse(list.allows("play.example.com:abc"));
    }

    @Test void emptyListAllowsNothing() {
        assertFalse(new ServerAllowlist(List.of()).allows("localhost"));
        assertFalse(new ServerAllowlist(List.of("*")).allows("play.example.com"));
    }
}
