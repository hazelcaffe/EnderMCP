package io.github.hazelcaffe.endermcp.adapter.cobblemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.FleeAttemptActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.server.BattleChallengePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Navigator;
import io.github.hazelcaffe.endermcp.path.Goal;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Starts a battle, or takes one turn in it, and waits until the player has to choose again. */
final class BattleTask extends Task {
    private static final int START_TICKS = 100;
    private static final int TURN_TICKS = 20 * 90;

    private final String label;
    private final PokemonEntity wild;
    private final int slot;
    private final SingleActionRequest request;
    private final ShowdownActionResponse response;
    private final int logBefore;
    private Approach approach;
    private int waited = -1;
    private boolean sawBattle;
    /** The wild Pokémon to run from. */
    private final PokemonEntity foe;
    private Navigator away;

    private BattleTask(EnderMcp mod, String label, PokemonEntity wild, int slot, SingleActionRequest request, ShowdownActionResponse response, PokemonEntity foe) {
        super(mod);
        this.foe = foe;
        this.label = label;
        this.wild = wild;
        this.slot = slot;
        this.request = request;
        this.response = response;
        this.logBefore = request == null ? 0 : State.log().size();
    }

    static BattleTask start(EnderMcp mod, PokemonEntity wild, int slot) { return new BattleTask(mod, "starting a battle", wild, slot, null, null, null); }

    static BattleTask turn(EnderMcp mod, String what, SingleActionRequest request, ShowdownActionResponse response) { return new BattleTask(mod, what, null, -1, request, response, null); }

    /** The battle with a wild Pokémon ends once the player has walked away far enough. */
    static BattleTask run(EnderMcp mod, PokemonEntity foe, SingleActionRequest request) { return new BattleTask(mod, "running from a battle", null, -1, request, new FleeAttemptActionResponse(), foe); }

    @Override public String label() { return label; }

    @Override public boolean usesScreen(Screen screen) { return screen instanceof BattleGUI; }

    /** Pokémon fight, not the player. */
    @Override public boolean expectsDamage() { return true; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        ClientBattle battle = State.battle();
        if (waited < 0) return begin(mc, battle);
        mod.controls().take();
        waited++;
        if (foe != null && battle != null) return walkAway(mc, battle);
        if (battle != null) {
            sawBattle = true;
            if (waited > 5 && battle.getMustChoose()) return request == null ? "the battle has begun" : "the turn is over. Choose again";
        } else if (sawBattle || request != null) {
            return "the battle is over";
        } else if (waited > START_TICKS) {
            throw new ToolException("no battle started. The Pokémon may be busy or too far away, or your own can't fight");
        }
        if (waited > TURN_TICKS) throw new ToolException("the battle does not go on. Others may still be choosing");
        return null;
    }

    private String begin(Minecraft mc, ClientBattle battle) throws ToolException {
        if (request != null) {
            if (battle == null) throw new ToolException("the battle is over already");
            request.setResponse(response);
            battle.checkForFinishedChoosing();
            waited = 0;
            // In double battles the next own Pokémon has its turn right away.
            if (battle.getMustChoose()) return "chosen. Now choose for the next Pokémon";
            return null;
        }
        if (!wild.canBattle(mc.player)) throw new ToolException("this Pokémon can't be fought now");
        if (approach == null) approach = Approach.entity(mod, wild, "the Pokémon", PathOptions.WALK);
        Vec3 point = approach.tick(mc);
        if (point == null) return null;
        mod.controls().take();
        // The server checks whom the player looks at.
        if (!Aim.steadyAt(mc.player, point, 4)) return null;
        Pokemon own = State.party().get(slot);
        if (own == null || own.isFainted()) throw new ToolException("the own Pokémon in this slot can't fight");
        CobblemonClient.INSTANCE.getStorage().setSelectedSlot(slot);
        // The same message that the key for sending out a Pokémon sends when the player looks at a wild one.
        CobblemonNetwork.sendToServer(new BattleChallengePacket(wild.getId(), own.getUuid(), BattleFormat.Companion.getGEN_9_SINGLES()));
        waited = 0;
        return null;
    }

    private String walkAway(Minecraft mc, ClientBattle battle) throws ToolException {
        battle.setMinimised(true);
        if (mc.screen instanceof BattleGUI) mc.setScreen(null);
        if (waited > TURN_TICKS) throw new ToolException("could not get away far enough. Walk away with goto, or fight on");
        if (away != null && !away.tick(mc)) return null;
        double distance = Cobblemon.INSTANCE.getConfig().getDefaultFleeDistance() + 4;
        if (away != null && foe.distanceTo(mc.player) >= distance) return null;
        // It may follow, so look again from here.
        Vec3 from = foe.position();
        away = new Navigator(mod, new Goal() {
            private double left(int x, int y, int z) { return distance - from.distanceTo(new Vec3(x + 0.5, y, z + 0.5)); }

            @Override public boolean isReached(int x, int y, int z) { return left(x, y, z) <= 0; }

            @Override public double estimate(int x, int y, int z) { return Math.max(0, left(x, y, z)) * 3.6; }
        }, PathOptions.WALK);
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = new JsonObject();
        ClientBattle battle = State.battle();
        List<String> log = State.log();
        if (log.size() > logBefore) Json.put(o, "log", List.copyOf(log.subList(Math.max(logBefore, log.size() - 40), log.size())));
        if (battle != null) o.add("battle", State.battle(mc, battle));
        return o;
    }
}
