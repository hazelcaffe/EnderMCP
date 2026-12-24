package io.github.hazelcaffe.endermcp.forge;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(EnderMcp.MOD_ID)
public final class EnderMcpForge {
    //#if MC < 1.21.2
    /** Older builds of Forge, up to 1.21's, only look for a constructor without arguments. */
    @SuppressWarnings("removal") // Not yet removed in the versions this is compiled for.
    public EnderMcpForge() { this(FMLJavaModLoadingContext.get()); }

    //#endif
    public EnderMcpForge(FMLJavaModLoadingContext context) {
        // Harmless if someone installs the jar on a dedicated server: it simply does nothing there.
        if (FMLEnvironment.dist.isClient()) ForgeClient.init(context);
    }
}
