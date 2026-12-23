package io.github.hazelcaffe.endermcp.fabric;

import io.github.hazelcaffe.endermcp.platform.Platform;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.List;

/** Also used on Quilt, whose loader provides the Fabric Loader API. */
final class FabricPlatform implements Platform {
    private final FabricLoader loader = FabricLoader.getInstance();
    private final boolean quilt = loader.isModLoaded("quilt_loader");

    @Override public String loaderName() { return quilt ? "quilt" : "fabric"; }

    @Override public String loaderVersion() {
        return loader.getModContainer(quilt ? "quilt_loader" : "fabricloader")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    }

    @Override public Path configDir() { return loader.getConfigDir(); }

    @Override public boolean isModLoaded(String modId) { return loader.isModLoaded(modId); }

    @Override public List<ModInfo> mods() {
        return loader.getAllMods().stream().map(c -> c.getMetadata())
                .map(m -> new ModInfo(m.getId(), m.getName(), m.getVersion().getFriendlyString())).toList();
    }
}
