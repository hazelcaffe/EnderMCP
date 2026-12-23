package io.github.hazelcaffe.mcmcp.forge;

import io.github.hazelcaffe.mcmcp.McMcp;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(McMcp.MOD_ID)
public final class McMcpForge {
    //#if MC < 1.20.5
    //$$ /** Older builds of Forge only look for a constructor without arguments. */
    //$$ public McMcpForge() { this(FMLJavaModLoadingContext.get()); }
    //$$
    //#endif
    public McMcpForge(FMLJavaModLoadingContext context) {
        // Harmless if someone installs the jar on a dedicated server: it simply does nothing there.
        if (FMLEnvironment.dist.isClient()) ForgeClient.init(context);
    }
}
