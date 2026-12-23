package io.github.hazelcaffe.endermcp.adapter.cobblemon;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.tool.Json;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Reads what the client knows about the player's Pokémon and the battle. */
final class State {
    private static ClientBattle followed;
    private static final List<String> LOG = new ArrayList<>();

    private State() {}

    static ClientBattle battle() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle != null && battle != followed) {
            followed = battle;
            LOG.clear();
            // This also passes on what was said before.
            battle.getMessages().subscribe(line -> {
                LOG.add(text(line));
                return Unit.INSTANCE;
            });
        }
        return battle;
    }

    /** Everything said in the last battle, one line of the battle log each. */
    static List<String> log() { return LOG; }

    private static String text(FormattedCharSequence line) {
        StringBuilder b = new StringBuilder();
        line.accept((index, style, code) -> {
            b.appendCodePoint(code);
            return true;
        });
        return Json.untrusted(b.toString());
    }

    static List<Pokemon> party() { return CobblemonClient.INSTANCE.getStorage().getParty().getSlots(); }

    static JsonObject pokemon(Pokemon p, int slot) {
        JsonArray moves = new JsonArray();
        for (Move m : p.getMoveSet().getMoves()) moves.add(Json.obj("move", m.getName(), "type", m.getType().getName(), "power", m.getPower() > 0 ? m.getPower() : null, "pp", m.getCurrentPp() + "/" + m.getMaxPp()));
        List<String> types = new ArrayList<>();
        for (ElementalType t : p.getTypes()) types.add(t.getName());
        return Json.obj("slot", slot + 1, "species", species(p), "name_untrusted", p.getNickname() == null ? null : Json.untrusted(p.getNickname().getString()), "level", p.getLevel(),
                "health", p.getCurrentHealth() + "/" + p.getMaxHealth(), "status", p.getStatus() == null ? null : p.getStatus().getStatus().getShowdownName(), "types", types,
                "ability", p.getAbility().getName(), "nature", p.getNature().getName().getPath(), "xp_to_next_level", p.getExperienceToNextLevel(), "shiny", p.getShiny() ? true : null,
                "held", p.heldItem().isEmpty() ? null : Describe.id(p.heldItem().getItem()), "out", p.getEntity() != null ? true : null, "moves", moves);
    }

    static String species(Pokemon p) { return p.getSpecies().getResourceIdentifier().toString(); }

    static JsonObject battle(Minecraft mc, ClientBattle battle) {
        UUID me = mc.player.getUUID();
        JsonObject o = Json.obj("kind", battle.isPvW() ? "wild" : "trainer or player", "your_turn", battle.getMustChoose());
        for (ClientBattleSide side : battle.getSides()) {
            for (ClientBattleActor actor : side.getActors()) {
                JsonArray active = new JsonArray();
                for (ActiveClientBattlePokemon a : actor.getActivePokemon()) {
                    ClientBattlePokemon p = a.getBattlePokemon();
                    if (p == null) continue;
                    String health = p.isHpFlat() ? Math.round(p.getHpValue()) + "/" + Math.round(p.getMaxHp()) : Math.round(p.getHpValue() * 100) + "%";
                    active.add(Json.obj("target", a.getPNX(), "species", p.getSpecies().getResourceIdentifier(), "level", p.getLevel(), "health", health,
                            "status", p.getStatus() == null ? null : p.getStatus().getShowdownName()));
                }
                boolean mine = actor.getUuid().equals(me);
                String key = mine ? "yours" : isAlly(battle, me, side) ? "allies" : "opponents";
                if (!o.has(key)) o.add(key, new JsonArray());
                o.getAsJsonArray(key).addAll(active);
            }
        }
        SingleActionRequest r = battle.getMustChoose() ? battle.getFirstUnansweredRequest() : null;
        if (r != null) {
            if (r.getForceSwitch()) Json.put(o, "must_switch", true);
            JsonArray moves = new JsonArray();
            ShowdownMoveset set = r.getForceSwitch() ? null : r.getMoveSet();
            if (set != null) for (InBattleMove m : set.getMoves()) {
                var known = Moves.getByName(m.getId());
                moves.add(Json.obj("move", m.getId(), "type", known == null ? null : known.getElementalType().getName(), "power", known == null || known.getPower() <= 0 ? null : known.getPower(),
                        "pp", m.getPp() + "/" + m.getMaxpp(), "usable", m.canBeUsed() ? null : false));
            }
            if (set != null) o.add("moves", moves);
            if (set == null || !set.getTrapped()) {
                JsonArray bench = new JsonArray();
                List<Pokemon> party = party();
                for (int i = 0; i < party.size(); i++) {
                    Pokemon p = party.get(i);
                    if (p != null && !p.isFainted() && !isActive(battle, p.getUuid())) bench.add(Json.obj("slot", i + 1, "species", species(p), "level", p.getLevel(), "health", p.getCurrentHealth() + "/" + p.getMaxHealth()));
                }
                o.add("can_switch_to", bench);
            }
        }
        return o;
    }

    static boolean isActive(ClientBattle battle, UUID pokemon) {
        for (ClientBattleSide side : battle.getSides()) for (ActiveClientBattlePokemon a : side.getActiveClientBattlePokemon())
            if (a.getBattlePokemon() != null && a.getBattlePokemon().getUuid().equals(pokemon)) return true;
        return false;
    }

    private static boolean isAlly(ClientBattle battle, UUID me, ClientBattleSide side) { return side.getActors().stream().anyMatch(a -> a.getUuid().equals(me)); }
}
