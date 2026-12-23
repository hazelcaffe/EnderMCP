package io.github.hazelcaffle.mcmcp.api;

/** An error meant for the AI. Say what went wrong and what to try next. */
public class AdapterException extends Exception {
    public AdapterException(String message) { super(message); }
}
