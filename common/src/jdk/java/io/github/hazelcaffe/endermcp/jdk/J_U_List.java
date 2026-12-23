package io.github.hazelcaffe.endermcp.jdk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

/** List before Java 9, 10 and 21. See DowngradeJar in buildSrc for the names. */
public final class J_U_List {
    private J_U_List() {}

    public static <E> List<E> of() { return Collections.emptyList(); }
    public static <E> List<E> of(E e1) { return fixed(e1); }
    public static <E> List<E> of(E e1, E e2) { return fixed(e1, e2); }
    public static <E> List<E> of(E e1, E e2, E e3) { return fixed(e1, e2, e3); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4) { return fixed(e1, e2, e3, e4); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4, E e5) { return fixed(e1, e2, e3, e4, e5); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4, E e5, E e6) { return fixed(e1, e2, e3, e4, e5, e6); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7) { return fixed(e1, e2, e3, e4, e5, e6, e7); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7, E e8) { return fixed(e1, e2, e3, e4, e5, e6, e7, e8); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7, E e8, E e9) { return fixed(e1, e2, e3, e4, e5, e6, e7, e8, e9); }
    public static <E> List<E> of(E e1, E e2, E e3, E e4, E e5, E e6, E e7, E e8, E e9, E e10) { return fixed(e1, e2, e3, e4, e5, e6, e7, e8, e9, e10); }
    @SafeVarargs
    public static <E> List<E> of(E... all) { return fixed(all.clone()); }
    public static <E> List<E> copyOf(Collection<? extends E> all) {
        List<E> copy = new ArrayList<>(all);
        copy.forEach(Objects::requireNonNull);
        return Collections.unmodifiableList(copy);
    }

    public static <E> E getFirst(List<E> list) { return list.get(notEmpty(list) - list.size()); }
    public static <E> E getLast(List<E> list) { return list.get(notEmpty(list) - 1); }
    public static <E> E removeFirst(List<E> list) { return list.remove(notEmpty(list) - list.size()); }
    public static <E> E removeLast(List<E> list) { return list.remove(notEmpty(list) - 1); }
    public static <E> void addFirst(List<E> list, E e) { list.add(0, e); }
    public static <E> void addLast(List<E> list, E e) { list.add(e); }
    public static <E> List<E> reversed(List<E> list) {
        List<E> copy = new ArrayList<>(list);
        Collections.reverse(copy);
        return copy;
    }

    @SafeVarargs
    private static <E> List<E> fixed(E... all) {
        for (E e : all) Objects.requireNonNull(e);
        return Collections.unmodifiableList(Arrays.asList(all));
    }
    private static int notEmpty(List<?> list) {
        if (list.isEmpty()) throw new NoSuchElementException();
        return list.size();
    }
}
