package io.github.hazelcaffe.endermcp.tool;

/** A tool can't do what was asked. The message goes to the AI: say what went wrong and what to try next. */
public final class ToolException extends Exception {
    public ToolException(String message) {
        super(message, null, false, false);
    }
}
