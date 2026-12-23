package io.github.hazelcaffe.endermcp.forge;

import io.github.hazelcaffe.endermcp.platform.Platform;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.List;

final class ForgePlatform implements Platform {
    @Override public String loaderName() { return "forge"; }

    @Override public String loaderVersion() {
        return ModList.get().getModContainerById("forge")
                .map(c -> c.getModInfo().getVersion().toString()).orElse("unknown");
    }

    @Override public Path configDir() { return FMLPaths.CONFIGDIR.get(); }

    @Override public boolean isModLoaded(String modId) { return ModList.get().isLoaded(modId); }

    @Override public List<ModInfo> mods() {
        return ModList.get().getMods().stream()
                .map(m -> new ModInfo(m.getModId(), m.getDisplayName(), m.getVersion().toString())).toList();
    }
}
