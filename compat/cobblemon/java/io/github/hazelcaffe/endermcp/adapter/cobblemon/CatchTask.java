package io.github.hazelcaffe.endermcp.adapter.cobblemon;

import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.task.Task;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Throws Poké Balls at a wild Pokémon until it is caught, breaks free too often or the balls run out. */
final class CatchTask extends Task {
    private static final double GRAVITY = 0.03;
    private static final int FLIGHT_TICKS = 30;

    private final PokemonEntity wild;
    private final Predicate<ItemStack> ball;
    private final int maxThrows;
    private final Set<UUID> before = new HashSet<>();
    private final String species;
    private Approach approach;
    private EmptyPokeBallEntity flying;
    private int throwsDone;
    private int waited = -1;
    private int settled;
    private String last = "";

    CatchTask(EnderMcp mod, PokemonEntity wild, Predicate<ItemStack> ball, int maxThrows) {
        super(mod);
        this.wild = wild;
        this.ball = ball;
        this.maxThrows = maxThrows;
        this.species = State.species(wild.getPokemon());
        State.party().stream().filter(Objects::nonNull).forEach(p -> before.add(p.getUuid()));
    }

    @Override public String label() { return "catching " + species; }

    @Override public boolean usesScreen(Screen screen) { return screen instanceof BattleGUI; }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        ClientBattle battle = State.battle();
        mod.controls().take();
        if (waited >= 0) return watch(mc, battle);
        if (wild.isRemoved()) throw new ToolException("the Pokémon is gone");
        if (throwsDone >= maxThrows) throw new ToolException("it broke free " + throwsDone + " times. It is easier with less health, asleep, or with a better ball");
        if (battle != null) {
            // Throwing a ball is the action of this turn.
            if (!battle.getMustChoose()) return null;
            battle.setMinimised(true);
            if (mc.screen instanceof BattleGUI) mc.setScreen(null);
        }
        int slot = Items.find(p.getInventory(), ball);
        if (slot < 0) throw new ToolException(throwsDone == 0 ? "you carry no such ball" : "no balls left. It broke free " + throwsDone + " times");
        if (approach == null) approach = Approach.entity(mod, wild, "the Pokémon", PathOptions.WALK);
        Vec3 point = approach.tick(mc);
        if (point == null) return null;
        if (!ball.test(p.getMainHandItem())) {
            Items.hold(mc, slot);
            return null;
        }
        Vec3 eye = p.getEyePosition(), target = wild.getBoundingBox().getCenter();
        if (!Aim.to(p, Aim.yaw(eye, target), pitch(eye, target, ((PokeBallItem) p.getMainHandItem().getItem()).getPokeBall().getThrowPower()), Aim.TURN_SPEED)) return null;
        Aim.use(mc);
        throwsDone++;
        waited = settled = 0;
        flying = null;
        return null;
    }

    private String watch(Minecraft mc, ClientBattle battle) throws ToolException {
        waited++;
        if (flying == null) for (Entity e : mc.level.entitiesForRendering()) if (e instanceof EmptyPokeBallEntity b && b.distanceTo(mc.player) < 16 && b.tickCount < 20) flying = b;
        if (flying == null) {
            if (waited < FLIGHT_TICKS) return null;
            throw new ToolException("no ball was thrown. It may not be your turn, or this Pokémon can't be caught");
        }
        if (!flying.isRemoved()) {
            if (waited > 20 * 40) throw new ToolException("the ball lies there without a result");
            return null;
        }
        if (++settled < 20) return null;
        // A battle takes a moment longer to end.
        if (wild.isRemoved() && battle != null && settled < 100) return null;
        for (Pokemon p : State.party()) if (p != null && !before.contains(p.getUuid())) return "caught " + species + " with " + throwsDone + (throwsDone == 1 ? " ball" : " balls") + ". It is in the party";
        if (wild.isRemoved()) return "caught " + species + " with " + throwsDone + (throwsDone == 1 ? " ball" : " balls") + ". The party is full, so it went to the PC";
        last = "it broke free or the ball missed";
        // In a battle the opponent may strike back first.
        if (battle != null && !battle.getMustChoose() && settled < 20 * 30) return null;
        waited = -1;
        approach = null;
        return null;
    }

    /** The angle at which a ball hits the target. Cobblemon throws a little higher than the player looks. */
    private static float pitch(Vec3 eye, Vec3 target, float power) {
        double flat = Math.hypot(target.x - eye.x, target.z - eye.z), best = Double.MAX_VALUE;
        float found = Aim.pitch(eye, target);
        for (float look = -60; look <= 89; look += 0.5f) {
            double angle = (look - (look < 0 ? 5 * Math.cos(look * Mth.DEG_TO_RAD) : 5)) * Mth.DEG_TO_RAD, vx = Math.cos(angle) * power, vy = -Math.sin(angle) * power;
            double x = Math.cos(angle), y = eye.y - 0.1 - Math.sin(angle), miss = Double.MAX_VALUE;
            for (int i = 0; i < 40 && x < flat + 2; i++) {
                miss = Math.min(miss, Math.hypot(x - flat, y - target.y));
                // Between two ticks the ball may be closer.
                miss = Math.min(miss, Math.hypot(x + vx / 2 - flat, y + vy / 2 - target.y));
                x += vx;
                y += vy;
                vx *= 0.99;
                vy = vy * 0.99 - GRAVITY;
            }
            if (miss < best - 1e-3) {
                best = miss;
                found = look;
            }
        }
        return found;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("balls_thrown", throwsDone, "last", last.isEmpty() ? null : last, "balls_left", Items.count(mc.player.getInventory(), s -> s.getItem() instanceof PokeBallItem));
        ClientBattle battle = State.battle();
        if (battle != null) o.add("battle", State.battle(mc, battle));
        return o;
    }

}
