package io.github.hazelcaffe.endermcp.jdk;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Set before Java 9 and 10. See DowngradeJar in buildSrc for the names. */
public final class J_U_Set {
    private J_U_Set() {}

    public static <E> Set<E> of() { return Collections.emptySet(); }
    public static <E> Set<E> of(E e1) { return fixed(Arrays.asList(e1)); }
    public static <E> Set<E> of(E e1, E e2) { return fixed(Arrays.asList(e1, e2)); }
    public static <E> Set<E> of(E e1, E e2, E e3) { return fixed(Arrays.asList(e1, e2, e3)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4) { return fixed(Arrays.asList(e1, e2, e3, e4)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4, E e5) { return fixed(Arrays.asList(e1, e2, e3, e4, e5)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4, E e5, E e6) { return fixed(Arrays.asList(e1, e2, e3, e4, e5, e6)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7) { return fixed(Arrays.asList(e1, e2, e3, e4, e5, e6, e7)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7, E e8) { return fixed(Arrays.asList(e1, e2, e3, e4, e5, e6, e7, e8)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7, E e8, E e9) { return fixed(Arrays.asList(e1, e2, e3, e4, e5, e6, e7, e8, e9)); }
    public static <E> Set<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7, E e8, E e9, E e10) { return fixed(Arrays.asList(e1, e2, e3, e4, e5, e6, e7, e8, e9, e10)); }
    @SafeVarargs
    public static <E> Set<E> of(E... all) { return fixed(Arrays.asList(all)); }
    public static <E> Set<E> copyOf(Collection<? extends E> all) {
        Set<E> copy = new LinkedHashSet<>(all);
        copy.forEach(Objects::requireNonNull);
        return Collections.unmodifiableSet(copy);
    }

    private static <E> Set<E> fixed(List<E> all) {
        Set<E> set = copyOf(all);
        if (set.size() != all.size()) throw new IllegalArgumentException("duplicate element");
        return set;
    }
}
