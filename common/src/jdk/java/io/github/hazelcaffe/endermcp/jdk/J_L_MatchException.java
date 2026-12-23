package io.github.hazelcaffe.endermcp.jdk;

/** A switch without a matching case, before Java 21. See DowngradeJar in buildSrc for the names. */
public final class J_L_MatchException extends RuntimeException {
    public J_L_MatchException(String message, Throwable cause) { super(message, cause); }
}
