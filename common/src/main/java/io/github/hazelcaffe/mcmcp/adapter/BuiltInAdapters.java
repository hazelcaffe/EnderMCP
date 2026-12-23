package io.github.hazelcaffe.mcmcp.adapter;

import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.act.Baritone;
import io.github.hazelcaffe.mcmcp.adapter.baritone.BaritoneAdapter;
import io.github.hazelcaffe.mcmcp.adapter.jei.JeiAdapter;
import io.github.hazelcaffe.mcmcp.api.McMcpAdapter;
import io.github.hazelcaffe.mcmcp.platform.Platform;

import java.util.Map;

/** The adapters that come with mc-mcp. Each one is only touched when its mod is there. */
public final class BuiltInAdapters {
    private BuiltInAdapters() {}

    /**
     * Adapters in compat/, by mod ID. They are compiled against the mod itself, so a jar only has the ones whose mod
     * exists for its loader and Minecraft version.
     */
    private static final Map<String, String> COMPAT = Map.of("ae2", "ae2.Ae2Adapter", "create", "create.CreateAdapter", "litematica", "litematica.LitematicaAdapter",
            "cobblemon", "cobblemon.CobblemonAdapter", "xaerominimap", "xaerominimap.XaeroAdapter", "axiom", "axiom.AxiomAdapter");

    public static void add(Platform platform) {
        COMPAT.forEach((mod, name) -> {
            if (!platform.isModLoaded(mod)) return;
            Class<?> type;
            try {
                type = Class.forName(BuiltInAdapters.class.getPackageName() + "." + name);
            } catch (ClassNotFoundException e) {
                McMcp.LOG.info("This build of mc-mcp has no special tools for {}", mod);
                return;
            }
            Adapters.addBuiltIn(mod, () -> {
                try {
                    return (McMcpAdapter) type.getDeclaredConstructor().newInstance();
                } catch (ReflectiveOperationException e) {
                    throw new LinkageError("Could not create " + name, e);
                }
            });
        });
        if (platform.isModLoaded("veinminer")) Adapters.addBuiltIn("veinminer", () -> new HintAdapter("veinminer", platform.isModLoaded("veinminer_client")
                ? "With VeinMiner's key on (press_key key.veinminer_client.toggle, if the player has bound it), breaking one ore with a pickaxe takes the whole vein. mine and break_block count and collect it all."
                : "Breaking one ore with a pickaxe takes the whole connected vein, up to 100 ores of any kind. Use mine or break_block: they count and collect it all. Servers can require sneaking (mine with sneak)."));
        if (platform.isModLoaded("estrogen")) Adapters.addBuiltIn("estrogen", () -> new HintAdapter("estrogen", "Eat pills by name. Patches, thigh highs: "
                + (platform.isModLoaded("curios") ? "Curios slots (button in the inventory). " : "Trinkets slots (inventory). ") + "Dash: press_key key.estrogen.dash. "
                // The recipe of the cauldron tells nothing, and the machine of the Create module replaces it.
                + (platform.isModLoaded("createestrogen") ? "" : "Liquid Estrogen: a sticky piston moves a cauldron of Filtrated Horse Urine back and forth.")));
        if (platform.isModLoaded("jei")) Adapters.addBuiltIn("jei", () -> new JeiAdapter());
        if (Baritone.isUsable()) Adapters.addBuiltIn("baritone", () -> new BaritoneAdapter());
        // On NeoForge and Forge, Baritone spells its mod ID like this.
        else if (platform.isModLoaded("baritone") || platform.isModLoaded("baritoe"))
            McMcp.LOG.warn("This build of Baritone can't be used by other mods. Install its \"api\" build, whose file name starts with baritone-api");
    }
}
