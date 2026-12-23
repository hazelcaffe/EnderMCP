package io.github.hazelcaffe.endermcp.adapter.jei;

import io.github.hazelcaffe.endermcp.EnderMcp;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

/** Found and loaded by JEI itself, never by this mod. Keeps hold of JEI's running parts for the adapter. */
@JeiPlugin
public final class EnderMcpJeiPlugin implements IModPlugin {
    private static volatile IJeiRuntime runtime;

    static IJeiRuntime runtime() { return runtime; }

    @Override public ResourceLocation getPluginUid() { return ResourceLocation.fromNamespaceAndPath(EnderMcp.MOD_ID, "adapter"); }

    @Override public void onRuntimeAvailable(IJeiRuntime available) { runtime = available; }

    @Override public void onRuntimeUnavailable() { runtime = null; }
}
