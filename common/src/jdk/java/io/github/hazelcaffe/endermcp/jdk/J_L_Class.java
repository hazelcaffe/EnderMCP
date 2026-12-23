package io.github.hazelcaffe.endermcp.jdk;

/** Class before Java 9. See DowngradeJar in buildSrc for the names. */
public final class J_L_Class {
    private J_L_Class() {}

    public static String getPackageName(Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        String name = type.getName();
        return type.isPrimitive() ? "java.lang" : name.substring(0, Math.max(0, name.lastIndexOf('.')));
    }
}
