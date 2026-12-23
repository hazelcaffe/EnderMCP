package io.github.hazelcaffe.endermcp.platform;

import java.nio.file.Path;
import java.util.List;

/** The few things that only the mod loader can answer. Each loader module has one implementation. */
public interface Platform {
    /** Lower-case loader name: {@code fabric}, {@code quilt}, {@code neoforge} or {@code forge}. */
    String loaderName();

    String loaderVersion();

    Path configDir();

    boolean isModLoaded(String modId);

    List<ModInfo> mods();

    record ModInfo(String id, String name, String version) {}
}
