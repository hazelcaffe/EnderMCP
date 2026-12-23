package io.github.hazelcaffe.endermcp.docs;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The code in docs/ADAPTERS.md has to be the code that every build compiles. */
class AdapterDocTest {
    @TestFactory
    Stream<DynamicTest> documentShowsTheRealExample() {
        Path root = Path.of("").toAbsolutePath().getParent();
        return Stream.of("WaypointsMod", "WaypointScreen", "WaypointsAdapter").map(name -> DynamicTest.dynamicTest(name, () ->
                assertTrue(read(root.resolve("docs/ADAPTERS.md")).contains("```java\n" + read(root.resolve("example/src/main/java/com/example/waypoints/" + name + ".java")).stripTrailing() + "\n```"),
                        "Copy the current " + name + ".java into docs/ADAPTERS.md")));
    }

    private static String read(Path file) throws IOException { return Files.readString(file).replace("\r\n", "\n"); }
}
