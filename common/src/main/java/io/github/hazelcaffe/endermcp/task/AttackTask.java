package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Approach;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.path.PathOptions;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/** Fights: goes to the target and hits it whenever the weapon has recovered. */
public final class AttackTask extends Task {
    private static final int MAX_TICKS_PER_TARGET = 20 * 60;

    private final String what;
    private final Entity only;
    private final Predicate<Entity> match;
    private final int wanted;
    private final int radius;
    private final float minHealth;
    private final Set<Integer> skipped = new HashSet<>();
    private Entity target;
    private boolean hit;
    private Approach approach;
    private int ticks;
    private int killed;
    private int hits;
    private boolean armed;
    private String lastProblem;

    /** @param only one certain entity, or null to pick the nearest that match */
    public AttackTask(EnderMcp mod, String what, Entity only, Predicate<Entity> match, int wanted, int radius, float minHealth) {
        super(mod);
        this.what = what;
        this.only = only;
        this.match = match;
        this.wanted = wanted;
        this.radius = radius;
        this.minHealth = minHealth;
    }

    @Override public String label() { return "attacking " + (only != null ? what : wanted + " " + what); }

    @Override public boolean expectsDamage() { return true; }

    @Override public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("killed", killed, "wanted", wanted, "hits", hits, "health", mc.player.getHealth());
        if (target instanceof LivingEntity l && !target.isRemoved()) Json.put(o, "target_health", l.getHealth());
        return o;
    }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        if (p.getHealth() <= minHealth) throw new ToolException("the player has only " + p.getHealth() + " health left, killed " + killed + "/" + wanted + ". Get away and eat, or lower min_health");
        if (target != null && (target.isRemoved() || target instanceof LivingEntity l && l.isDeadOrDying())) {
            // Entities that are only out of sight are removed as well, but not as dead ones.
            if (hit && (target instanceof LivingEntity l ? l.isDeadOrDying() : true)) killed++;
            else if (only != null) throw new ToolException(what + " is gone or too far away");
            target = null;
            approach = null;
        }
        if (killed >= wanted) return "killed " + killed + " " + what;
        if (target == null) {
            target = only != null ? only : nearest(mc);
            if (target == null) throw new ToolException("no " + (killed > 0 ? "more " : "") + what + " within " + radius + " blocks, killed " + killed + "/" + wanted + (lastProblem == null ? "" : ". Last problem: " + lastProblem));
            hit = false;
            ticks = 0;
            approach = Approach.entity(mod, target, Describe.id(target), PathOptions.WALK);
        }
        if (!armed) {
            armed = true;
            int weapon = bestWeapon(p.getInventory());
            if (weapon >= 0) Items.hold(mc, weapon);
        }
        Vec3 point;
        try {
            if (++ticks > MAX_TICKS_PER_TARGET) throw new ToolException("it takes too long");
            point = approach.tick(mc);
        } catch (ToolException e) {
            lastProblem = e.getMessage();
            if (only != null) throw e;
            skipped.add(target.getId());
            target = null;
            return null;
        }
        if (point == null) return null;
        mod.controls().take();
        Aim.at(p, point);
        // Hitting early does little damage, so wait until the weapon has recovered.
        if (p.getAttackStrengthScale(0) < 1 || !Aim.isOn(mc, target)) return null;
        Aim.attack(mc);
        hit = true;
        hits++;
        return null;
    }

    private Entity nearest(Minecraft mc) {
        Entity best = null;
        double distance = (double) radius * radius;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (skipped.contains(e.getId()) || !match.test(e) || !isFairTarget(mc.player, e)) continue;
            double d = e.distanceToSqr(mc.player);
            if (d < distance) {
                distance = d;
                best = e;
            }
        }
        return best;
    }

    /** What may be hit without being named by its ID: never players, or animals that belong to someone. */
    static boolean isFairTarget(LocalPlayer p, Entity e) {
        return e != p && e.isAlive() && e.isAttackable() && !(e instanceof Player) && !(e instanceof TamableAnimal t && t.isTame()) && !e.hasCustomName();
    }

    private static int bestWeapon(Inventory inv) {
        int best = -1;
        double most = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            double d = damage(inv.getItem(i));
            if (d > most + 0.01) {
                best = i;
                most = d;
            }
        }
        return best;
    }

    private static double damage(ItemStack s) {
        if (s.isEmpty()) return 0;
        double[] sum = {0};
        s.forEachModifier(EquipmentSlot.MAINHAND, (attribute, m) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE) && m.operation() == AttributeModifier.Operation.ADD_VALUE) sum[0] += m.amount();
        });
        return sum[0];
    }
}
