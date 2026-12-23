package io.github.hazelcaffe.mcmcp.adapter.ae2;

import io.github.hazelcaffe.mcmcp.McMcp;

/** Reads what an AE2 screen shows, but keeps in a private field. */
final class Hidden {
    private Hidden() {}

    static <T> T read(Class<?> owner, String field, Object from, Class<T> type) {
        try {
            var f = owner.getDeclaredField(field);
            f.setAccessible(true);
            return type.cast(f.get(from));
        } catch (ReflectiveOperationException | RuntimeException e) {
            McMcp.LOG.warn("Could not read {} of {}", field, owner.getSimpleName(), e);
            return null;
        }
    }
}
