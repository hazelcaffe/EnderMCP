package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.game.BlockScan;
import io.github.hazelcaffe.endermcp.game.ChatLog;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.Vec3;

/** Gets into a bed and stays until the night is over. */
public final class SleepTask extends Task {
    private static final int ENTER_TICKS = 30;
    private static final int MAX_SLEEP_TICKS = 20 * 90;

    private final int radius;
    private BlockPos bed;
    private BlockScan scan;
    private Approach approach;
    private long chatBefore;
    private int sinceClick = -1;
    private final JsonArray messages = new JsonArray();
    private int slept;
    private int awake;

    public SleepTask(EnderMcp mod, Minecraft mc, BlockPos bed, int radius) throws ToolException {
        super(mod);
        this.bed = bed;
        this.radius = radius;
        if (!mc.level.dimensionType().bedWorks()) throw new ToolException("Beds explode in " + mc.level.dimension().location() + ". Sleeping works only in the Overworld.");
        if (bed != null && !(mc.level.getBlockState(bed).getBlock() instanceof BedBlock)) throw new ToolException("There is no bed at " + bed.toShortString() + ".");
    }

    @Override public String label() { return "sleeping"; }

    @Override public boolean usesScreen(Screen screen) { return screen instanceof InBedChatScreen; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        if (mc.player.isSleeping()) {
            if (++slept > MAX_SLEEP_TICKS) {
                throw new ToolException("still in bed, but the night doesn't end. On a server, other players may have to sleep too");
            }
            return null;
        }
        if (slept > 0) {
            if (mc.level.getDayTime() % 24000 < 12000) return "slept through the night";
            // The new time arrives up to a second after waking up.
            return ++awake > 30 ? "got up before the night was over" : null;
        }
        if (sinceClick >= 0) {
            if (++sinceClick <= ENTER_TICKS) return null;
            for (ChatLog.Entry e : mod.chat().after(chatBefore, 3)) if (e.kind() == ChatLog.Kind.SYSTEM) messages.add(Json.untrusted(e.text()));
            throw new ToolException("could not get into the bed" + (messages.isEmpty() ? "" : ". See game_messages_untrusted for why"));
        }
        if (bed == null) {
            if (scan == null) scan = new BlockScan(mc.level, mc.player.blockPosition(), radius, 1, s -> s.getBlock() instanceof BedBlock && !s.getValue(BedBlock.OCCUPIED), p -> true);
            if (!scan.run(BlockScan.SLICE_NANOS)) return null;
            if (scan.results().isEmpty()) throw new ToolException("there is no free bed within " + radius + " blocks. Place one with place_block");
            bed = scan.results().getFirst();
        }
        if (approach == null) {
            BlockPos target = bed;
            var p = mc.player;
            approach = Approach.spot(mod, "the bed at " + bed.toShortString(), q -> isClose(q.position(), target) ? Aim.visiblePoint(q, target, null) : null,
                    Approach.seeing(p, target, eye -> isClose(eye.subtract(0, Aim.eyeHeight(p, false), 0), target) && Aim.visiblePoint(p, eye, target, null, 4) != null), PathOptions.WALK);
        }
        Vec3 point = approach.tick(mc);
        if (point == null) return null;
        mod.controls().take();
        if (!Aim.at(mc.player, point) || !Aim.isOn(mc, bed, null)) return null;
        chatBefore = mod.chat().lastId();
        Aim.use(mc);
        sinceClick = 0;
        return null;
    }

    /** Beds need the player closer than other blocks do. */
    private static boolean isClose(Vec3 feet, BlockPos bed) {
        return Math.abs(feet.x - bed.getX() - 0.5) <= 2.2 && Math.abs(feet.z - bed.getZ() - 0.5) <= 2.2 && Math.abs(feet.y - bed.getY()) <= 1.6;
    }

    @Override public JsonObject progress(Minecraft mc) { return Json.obj("bed", bed, "in_bed", mc.player.isSleeping(), "time", mc.level.getDayTime() % 24000, "game_messages_untrusted", messages.isEmpty() ? null : messages); }
}
