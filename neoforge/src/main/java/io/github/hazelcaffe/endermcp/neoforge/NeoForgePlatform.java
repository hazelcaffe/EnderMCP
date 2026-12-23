package io.github.hazelcaffe.endermcp.neoforge;

import io.github.hazelcaffe.endermcp.platform.Platform;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.List;

final class NeoForgePlatform implements Platform {
    @Override public String loaderName() { return "neoforge"; }

    @Override public String loaderVersion() {
        return ModList.get().getModContainerById("neoforge")
                .map(c -> c.getModInfo().getVersion().toString()).orElse("unknown");
    }

    @Override public Path configDir() { return FMLPaths.CONFIGDIR.get(); }

    @Override public boolean isModLoaded(String modId) { return ModList.get().isLoaded(modId); }

    @Override public List<ModInfo> mods() {
        return ModList.get().getMods().stream()
                .map(m -> new ModInfo(m.getModId(), m.getDisplayName(), m.getVersion().toString())).toList();
    }
}
