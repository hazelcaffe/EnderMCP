package io.github.hazelcaffe.endermcp.api;

import net.minecraft.client.Minecraft;

import java.util.List;

/** One call of a tool, with arguments that fit its parameters. Asking for one that wasn't given returns the fallback. */
public interface ToolCall {
    Minecraft minecraft();

    boolean has(String name);

    String string(String name, String fallback);

    int integer(String name, int fallback);

    double number(String name, double fallback);

    boolean bool(String name, boolean fallback);

    List<String> strings(String name);
}
