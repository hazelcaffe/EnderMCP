package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Aim;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;

import java.util.LinkedHashMap;
import java.util.Map;

/** Eats until the player is full, or a certain food once. */
public final class EatTask extends Task {
    private static final int MAX_TICKS = 20 * 8;

    private final Item wanted;
    private final Map<String, Integer> eaten = new LinkedHashMap<>();
    private ItemStack eating;
    private int countBefore;
    private int ticks;
    private int tries;

    public EatTask(EnderMcp mod, Minecraft mc, Item wanted) throws ToolException {
        super(mod);
        this.wanted = wanted;
        if (wanted != null) {
            int slot = Items.find(mc.player.getInventory(), s -> s.is(wanted));
            if (slot < 0) throw new ToolException("You don't carry " + Describe.id(wanted) + ".");
            FoodProperties food = food(mc.player.getInventory().getItem(slot));
            if (food == null) throw new ToolException(Describe.id(wanted) + " is not food.");
            if (!mc.player.canEat(food.canAlwaysEat())) throw new ToolException("The player isn't hungry, so " + Describe.id(wanted) + " can't be eaten now.");
        } else if (mc.player.getFoodData().needsFood() && best(mc.player) < 0) {
            throw new ToolException("You carry no safe food. Name an item to eat one that is risky or valuable.");
        }
    }

    private static FoodProperties food(ItemStack s) { return s.get(DataComponents.FOOD); }

    /** The food that fills the hunger bar best without waste. Skips food with side effects, which includes golden apples. */
    private static int best(LocalPlayer p) {
        Inventory inv = p.getInventory();
        int hunger = 20 - p.getFoodData().getFoodLevel(), best = -1;
        double most = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = inv.getItem(i);
            FoodProperties f = s.isEmpty() ? null : food(s);
            if (f == null || !f.effects().isEmpty() || s.is(net.minecraft.world.item.Items.CHORUS_FRUIT) || s.has(DataComponents.SUSPICIOUS_STEW_EFFECTS)) continue;
            double score = Math.min(hunger, f.nutrition()) - Math.max(0, f.nutrition() - hunger) * 2 + f.saturation() * 0.1;
            if (score > most) {
                most = score;
                best = i;
            }
        }
        return best;
    }

    @Override public String label() { return wanted == null ? "eating" : "eating " + Describe.id(wanted); }

    @Override
    public String tick(Minecraft mc) throws ToolException {
        LocalPlayer p = mc.player;
        mod.controls().take();
        if (eating != null) {
            ItemStack held = p.getMainHandItem();
            boolean gone = !ItemStack.isSameItemSameComponents(held, eating) || held.getCount() < countBefore;
            if (gone) {
                eaten.merge(Describe.id(eating.getItem()), 1, Integer::sum);
                eating = null;
                ticks = 0;
                if (wanted != null) return "ate " + Describe.id(wanted);
                return null;
            }
            if (++ticks > MAX_TICKS) throw new ToolException("eating " + Describe.id(eating.getItem()) + " doesn't work here");
            if (ticks > 3 && !p.isUsingItem()) {
                // The first click may have gone to something else.
                eating = null;
                if (++tries > 5) throw new ToolException("can't eat right now. Something in front of the player gets the click. Look elsewhere first");
                return null;
            }
            mod.controls().sneak().use();
            return null;
        }
        // Let the server's new food level arrive.
        if (++ticks < 5) {
            mod.controls().sneak();
            return null;
        }
        if (wanted == null && !p.getFoodData().needsFood()) return eaten.isEmpty() ? "not hungry" : "full";
        int slot = wanted != null ? Items.find(p.getInventory(), s -> s.is(wanted)) : best(p);
        if (slot < 0) return "ate everything that is safe to eat";
        // Don't overeat: a big meal for half a drumstick is a waste, unless the health bar needs it.
        if (wanted == null && !eaten.isEmpty() && food(p.getInventory().getItem(slot)).nutrition() > 20 - p.getFoodData().getFoodLevel() && p.getHealth() >= p.getMaxHealth()) return "full enough";
        Items.hold(mc, slot);
        // Sneaking makes Minecraft skip the block in front. Entities have to be looked away from.
        mod.controls().sneak();
        mc.gameRenderer.pick(1);
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) {
            Aim.to(p, p.getYRot() + 30, 60, Aim.TURN_SPEED);
            if (++tries > 40) throw new ToolException("something in front of the player gets the click");
            return null;
        }
        eating = p.getMainHandItem().copy();
        countBefore = eating.getCount();
        ticks = 0;
        mod.controls().use();
        Aim.use(mc);
        return null;
    }

    @Override
    public JsonObject progress(Minecraft mc) {
        return Json.obj("eaten", new com.google.gson.Gson().toJsonTree(eaten), "food", mc.player.getFoodData().getFoodLevel() + "/20", "health", mc.player.getHealth() + "/" + mc.player.getMaxHealth());
    }
}
