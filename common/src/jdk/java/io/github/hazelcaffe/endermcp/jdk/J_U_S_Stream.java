package io.github.hazelcaffe.endermcp.jdk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Stream before Java 16. See DowngradeJar in buildSrc for the names. */
public final class J_U_S_Stream {
    private J_U_S_Stream() {}

    public static <T> List<T> toList(Stream<T> stream) {
        List<T> all = stream.collect(Collectors.toCollection(ArrayList::new));
        return Collections.unmodifiableList(all);
    }
}
