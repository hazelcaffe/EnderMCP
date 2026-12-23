package io.github.hazelcaffe.mcmcp.forge;

import io.github.hazelcaffe.mcmcp.McMcp;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(McMcp.MOD_ID)
public final class McMcpForge {
    public McMcpForge(FMLJavaModLoadingContext context) {
        // Harmless if someone installs the jar on a dedicated server: it simply does nothing there.
        if (FMLEnvironment.dist.isClient()) ForgeClient.init(context);
    }
}
