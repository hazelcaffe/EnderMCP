package io.github.hazelcaffe.mcmcp.adapter.cobblemon;

import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.server.BattleChallengePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.mcmcp.McMcp;
import io.github.hazelcaffe.mcmcp.act.Aim;
import io.github.hazelcaffe.mcmcp.act.Approach;
import io.github.hazelcaffe.mcmcp.path.PathOptions;
import io.github.hazelcaffe.mcmcp.task.Task;
import io.github.hazelcaffe.mcmcp.tool.Json;
import io.github.hazelcaffe.mcmcp.tool.ToolException;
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

    private BattleTask(McMcp mod, String label, PokemonEntity wild, int slot, SingleActionRequest request, ShowdownActionResponse response) {
        super(mod);
        this.label = label;
        this.wild = wild;
        this.slot = slot;
        this.request = request;
        this.response = response;
        this.logBefore = request == null ? 0 : State.log().size();
    }

    static BattleTask start(McMcp mod, PokemonEntity wild, int slot) { return new BattleTask(mod, "starting a battle", wild, slot, null, null); }

    static BattleTask turn(McMcp mod, String what, SingleActionRequest request, ShowdownActionResponse response) { return new BattleTask(mod, what, null, -1, request, response); }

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
