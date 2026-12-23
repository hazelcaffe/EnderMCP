package io.github.hazelcaffe.endermcp.version;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.Vec3;

/** Questions about the world that got another name or place. */
public final class Levels {
    private Levels() {}

    // Since 1.21.2 Minecraft's own methods include the last block, before that they did not.
    public static int maxBuildHeight(LevelHeightAccessor level) { return level.getMaxY() + 1; }
    public static int maxSection(LevelHeightAccessor level) { return level.getMaxSectionY() + 1; }

    //#if MC >= 1.21.11
    //$$ public static boolean canInteract(Player p, BlockPos pos, double extra) { return p.isWithinBlockInteractionRange(pos, extra); }
    //$$ /** Whether a bed is for sleeping here. If not, using it destroys it with an explosion. */
    //$$ public static boolean bedWorks(Level level, Player p) {
    //$$     var rule = level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.BED_RULE, p.position());
    //#endif
    //#if MC >= 26.3
    //$$     return !rule.destroyOnUse();
    //$$ }
    //#elseif MC >= 1.21.11
    //$$     return !rule.explodes();
    //$$ }
    //#endif

    //#if MC >= 26.1
    //$$ public static long dayTime(Level level) { return level.getDefaultClockTime(); }
    //$$ public static <T> java.util.stream.Stream<net.minecraft.tags.TagKey<T>> tags(net.minecraft.core.TypedInstance<T> of) { return of.tags(); }
    //$$ public static <T> java.util.stream.Stream<net.minecraft.core.HolderSet.Named<T>> tags(net.minecraft.core.Registry<T> registry) { return registry.getTags(); }
    //#endif

    public static Vec3 center(BlockPos pos) { return Vec3.atCenterOf(pos); }
}
