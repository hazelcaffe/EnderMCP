package io.github.hazelcaffe.endermcp.adapter.cobblemon;

import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.battles.ForfeitActionResponse;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.SwitchActionResponse;
import com.cobblemon.mod.common.battles.Targetable;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.net.messages.server.SendOutPokemonPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters.BuiltInTask;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.tool.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Lets the AI raise, fight and catch Pokémon. */
public final class CobblemonAdapter implements EnderMcpAdapter {
    @Override public String modId() { return "cobblemon"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("Pokémon: cobblemon_status shows party, wild Pokémon nearby and the battle; cobblemon_start_battle, cobblemon_battle_turn and cobblemon_catch play.");

        registrar.tool("status")
                .description("The player's party with levels, health and moves, wild Pokémon nearby, and the current battle with everything that can be chosen.")
                .param(Param.integer("radius", "How far to look for wild Pokémon, in blocks. Default 48.", 1, 128))
                .readOnly()
                .handler(CobblemonAdapter::status);

        registrar.tool("starter")
                .description("Choose the very first Pokémon. Without a name it lists them. The choice is final, so the player should make it.")
                .param(Param.string("pokemon", "Name of the starter to take."))
                .task(call -> new BuiltInTask(new StarterTask(EnderMcp.get(), call.has("pokemon") ? call.string("pokemon", "") : null)));

        registrar.tool("send_out")
                .description("Send a Pokémon of the party out into the world, or call it back if it is out.")
                .param(Param.integer("slot", "Party slot.", 1, 6).required())
                .handler(call -> {
                    if (State.battle() != null) throw new AdapterException("Not during a battle. Use cobblemon_battle_turn to switch.");
                    int slot = slot(call, 0);
                    CobblemonClient.INSTANCE.getStorage().setSelectedSlot(slot);
                    boolean out = State.party().get(slot).getEntity() != null;
                    CobblemonNetwork.sendToServer(new SendOutPokemonPacket(slot));
                    return Json.obj(out ? "called_back" : "sent_out", State.species(State.party().get(slot)));
                });

        registrar.tool("start_battle")
                .description("Walk to a wild Pokémon and start a battle with it. Then use cobblemon_battle_turn, or cobblemon_catch.")
                .param(Param.integer("entity_id", "The wild Pokémon, from cobblemon_status.", 0, Integer.MAX_VALUE).required())
                .param(Param.integer("slot", "Party slot of the own Pokémon that fights first. Default: the first that can.", 1, 6))
                .task(call -> {
                    if (State.battle() != null) throw new AdapterException("There is a battle already. Use cobblemon_battle_turn.");
                    return new BuiltInTask(BattleTask.start(EnderMcp.get(), wild(call), slot(call, firstAble())));
                });

        registrar.tool("battle_turn")
                .description("Take one turn in the battle and wait for what happens. run walks away from a wild Pokémon until the battle ends. Returns the battle log and what can be chosen next.")
                .param(Param.choice("action", "What to do.", "move", "switch", "run", "forfeit").required())
                .param(Param.string("move", "For move: its ID from cobblemon_status."))
                .param(Param.string("target", "For move in double battles: which Pokémon, by its target code."))
                .param(Param.integer("slot", "For switch: party slot.", 1, 6))
                .task(CobblemonAdapter::turn);

        registrar.tool("catch")
                .description("Throw Poké Balls at a wild Pokémon until it is caught. Works in and out of battle; in battle each throw is a turn. Weak, sleeping or paralysed Pokémon are easier.")
                .param(Param.integer("entity_id", "The wild Pokémon, from cobblemon_status. Default: the opponent in the battle.", 0, Integer.MAX_VALUE))
                .param(Param.string("ball", "Item ID of the ball. Default: any."))
                .param(Param.integer("max_throws", "Default 5.", 1, 64))
                .task(call -> {
                    ClientBattle battle = State.battle();
                    if (battle != null && !battle.isPvW()) throw new AdapterException("Only wild Pokémon can be caught.");
                    String name = call.string("ball", "");
                    Item ball = name.isEmpty() ? null : Ids.item(name.contains(":") ? name : "cobblemon:" + name.trim().replace(' ', '_'));
                    if (ball != null && !(ball instanceof PokeBallItem)) throw new AdapterException("This is not a Poké Ball.");
                    PokemonEntity target = call.has("entity_id") ? wild(call) : battle == null ? null : opponent(call.minecraft(), battle);
                    if (target == null) throw new AdapterException("Say which Pokémon, by its entity_id from cobblemon_status.");
                    return new BuiltInTask(new CatchTask(EnderMcp.get(), target, s -> s.getItem() instanceof PokeBallItem && (ball == null || s.is(ball)), call.integer("max_throws", 5)));
                });
    }

    private static List<PokemonEntity> pokemon(Minecraft mc) {
        List<PokemonEntity> out = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) if (e instanceof PokemonEntity p && !p.isRemoved()) out.add(p);
        out.sort(Comparator.comparingDouble(mc.player::distanceToSqr));
        return out;
    }

    private static PokemonEntity wild(ToolCall call) throws AdapterException {
        if (!(call.minecraft().level.getEntity(call.integer("entity_id", 0)) instanceof PokemonEntity p)) throw new AdapterException("There is no Pokémon with this entity_id here. cobblemon_status lists those nearby.");
        if (p.getOwnerUUID() != null) throw new AdapterException("This Pokémon belongs to someone.");
        return p;
    }

    private static PokemonEntity opponent(Minecraft mc, ClientBattle battle) {
        return pokemon(mc).stream().filter(p -> p.getOwnerUUID() == null && battle.getBattleId().equals(p.getBattleId())).findFirst().orElse(null);
    }

    private static int firstAble() {
        List<Pokemon> party = State.party();
        for (int i = 0; i < party.size(); i++) if (party.get(i) != null && !party.get(i).isFainted()) return i;
        return 0;
    }

    private static int slot(ToolCall call, int fallback) throws AdapterException {
        int slot = call.has("slot") ? call.integer("slot", 1) - 1 : fallback;
        List<Pokemon> party = State.party();
        if (party.stream().noneMatch(Objects::nonNull)) throw new AdapterException("The player has no Pokémon yet. See cobblemon_starter.");
        if (slot >= party.size() || party.get(slot) == null) throw new AdapterException("Slot " + (slot + 1) + " of the party is empty.");
        return slot;
    }

    private static JsonElement status(ToolCall call) {
        Minecraft mc = call.minecraft();
        JsonArray party = new JsonArray(), near = new JsonArray();
        List<Pokemon> slots = State.party();
        for (int i = 0; i < slots.size(); i++) if (slots.get(i) != null) party.add(State.pokemon(slots.get(i), i));
        double radius = call.integer("radius", 48);
        for (PokemonEntity p : pokemon(mc)) {
            if (p.getOwnerUUID() != null || p.distanceTo(mc.player) > radius || near.size() >= 30) continue;
            near.add(Json.obj("entity_id", p.getId(), "species", State.species(p.getPokemon()), "level", p.getPokemon().getLevel(), "distance", (double) p.distanceTo(mc.player), "position", p.blockPosition(),
                    "shiny", p.getPokemon().getShiny() ? true : null, "in_battle", p.isBattling() ? true : null));
        }
        JsonObject o = new JsonObject();
        o.add("party", party);
        if (party.isEmpty()) Json.put(o, "note", "The player has no Pokémon yet. See cobblemon_starter.");
        ClientBattle battle = State.battle();
        if (battle != null) {
            o.add("battle", State.battle(mc, battle));
            List<String> log = State.log();
            Json.put(o, "battle_log", List.copyOf(log.subList(Math.max(0, log.size() - 15), log.size())));
        }
        o.add("wild", near);
        return o;
    }

    private static BuiltInTask turn(ToolCall call) throws AdapterException {
        ClientBattle battle = State.battle();
        if (battle == null) throw new AdapterException("There is no battle. Use cobblemon_start_battle.");
        SingleActionRequest request = battle.getMustChoose() ? battle.getFirstUnansweredRequest() : null;
        if (request == null) throw new AdapterException("It is not your turn yet. Wait a moment and look at cobblemon_status.");
        String action = call.string("action", "move");
        if (request.getForceSwitch() && !action.equals("switch") && !action.equals("forfeit")) throw new AdapterException("Your Pokémon has to be replaced first. Use switch.");
        ShowdownActionResponse response = switch (action) {
            case "move" -> move(call, request);
            case "switch" -> {
                int slot = slot(call, 0);
                Pokemon p = State.party().get(slot);
                if (!call.has("slot")) throw new AdapterException("Say which slot.");
                if (p.isFainted()) throw new AdapterException("This Pokémon has fainted.");
                if (State.isActive(battle, p.getUuid())) throw new AdapterException("This Pokémon is fighting already.");
                if (request.getMoveSet() != null && request.getMoveSet().getTrapped() && !request.getForceSwitch()) throw new AdapterException("Your Pokémon is trapped and can't be switched.");
                yield new SwitchActionResponse(p.getUuid());
            }
            case "run" -> {
                if (!battle.isPvW()) throw new AdapterException("You can only run from wild Pokémon. Use forfeit to give up.");
                PokemonEntity foe = opponent(call.minecraft(), battle);
                if (foe == null) throw new AdapterException("The wild Pokémon is not here. Walk away with goto to end the battle.");
                yield null;
            }
            default -> {
                if (battle.isPvW()) throw new AdapterException("Use run to leave a wild Pokémon.");
                yield new ForfeitActionResponse();
            }
        };
        if (response == null) return new BuiltInTask(BattleTask.run(EnderMcp.get(), opponent(call.minecraft(), battle), request));
        return new BuiltInTask(BattleTask.turn(EnderMcp.get(), "a turn in the battle: " + action, request, response));
    }

    private static MoveActionResponse move(ToolCall call, SingleActionRequest request) throws AdapterException {
        String wanted = call.string("move", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        List<InBattleMove> moves = request.getMoveSet() == null ? List.of() : request.getMoveSet().getMoves();
        InBattleMove move = moves.stream().filter(m -> m.getId().equals(wanted)).findFirst()
                .orElseThrow(() -> new AdapterException("There is no such move. There are: " + String.join(", ", moves.stream().map(InBattleMove::getId).toList())));
        if (!move.canBeUsed()) throw new AdapterException("This move can't be used now.");
        List<Targetable> targets = move.getTarget().getTargetList().invoke(request.getActivePokemon());
        String target = null;
        if (targets != null && targets.size() == 1) target = targets.getFirst().getPNX();
        else if (targets != null && targets.size() > 1) {
            String code = call.string("target", "");
            target = targets.stream().map(Targetable::getPNX).filter(code::equals).findFirst()
                    .orElseThrow(() -> new AdapterException("Say which target: " + String.join(", ", targets.stream().map(Targetable::getPNX).toList())));
        }
        return new MoveActionResponse(move.getId(), target, null);
    }
}
