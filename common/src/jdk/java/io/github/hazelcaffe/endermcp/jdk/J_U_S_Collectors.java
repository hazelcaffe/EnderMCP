package io.github.hazelcaffe.endermcp.jdk;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collector;
import java.util.stream.Collectors;

/** Collectors before Java 10. See DowngradeJar in buildSrc for the names. */
public final class J_U_S_Collectors {
    private J_U_S_Collectors() {}

    public static <T> Collector<T, ?, Set<T>> toUnmodifiableSet() { return Collectors.collectingAndThen(Collectors.toSet(), Collections::unmodifiableSet); }
    public static <T> Collector<T, ?, List<T>> toUnmodifiableList() { return Collectors.collectingAndThen(Collectors.toList(), Collections::unmodifiableList); }
}
