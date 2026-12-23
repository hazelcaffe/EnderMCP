package io.github.hazelcaffe.endermcp.task;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Clicks;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Recipes;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BlastFurnaceBlock;
import net.minecraft.world.level.block.SmokerBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Smelts, blasts or smokes items in a furnace: loads it, keeps it fuelled, waits, and takes the result out. */
public final class SmeltTask extends StationTask {
    /** Fuels that may be burned without asking, best first. Anything else has to be named. */
    private static final List<Predicate<ItemStack>> USUAL_FUEL = List.of(
            s -> s.is(net.minecraft.world.item.Items.COAL), s -> s.is(net.minecraft.world.item.Items.CHARCOAL),
            s -> s.is(net.minecraft.world.item.Items.DRIED_KELP_BLOCK), s -> s.is(ItemTags.PLANKS), s -> s.is(ItemTags.LOGS_THAT_BURN),
            s -> s.is(net.minecraft.world.item.Items.STICK));

    private final Item input;
    private final int wanted;
    private final Predicate<ItemStack> fuel;
    private final String fuelName;
    private final boolean wait;
    private final int cookTicks;
    private final Map<Item, Integer> before;
    private Clicks clicks;
    private int loaded;
    private int smelted;
    private int inFurnace;
    private int idle;
    private int settle;

    private SmeltTask(EnderMcp mod, Minecraft mc, Item input, int wanted, Predicate<ItemStack> fuel, String fuelName, boolean wait, int cookTicks, BlockPos furnace) {
        super(mod, furnace, 16);
        this.input = input;
        this.wanted = wanted;
        this.fuel = fuel;
        this.fuelName = fuelName;
        this.wait = wait;
        this.cookTicks = cookTicks;
        this.before = Items.totals(mc.player.getInventory());
    }

    public static SmeltTask create(EnderMcp mod, Minecraft mc, Item input, int wanted, Item fuel, boolean wait, BlockPos furnace) throws ToolException {
        AbstractCookingRecipe recipe = null;
        for (RecipeType<? extends AbstractCookingRecipe> type : List.of(RecipeType.SMELTING, RecipeType.BLASTING, RecipeType.SMOKING))
            if (recipe == null) recipe = recipe(mc, type, input);
        if (recipe == null) throw new ToolException(Describe.id(input) + " can't be smelted. The item to give is the raw one, such as minecraft:raw_iron, not the result.");
        int have = Items.count(mc.player.getInventory(), s -> s.is(input));
        if (have < wanted) throw new ToolException("You carry " + have + " " + Describe.id(input) + ", not " + wanted + ".");
        if (fuel != null && !AbstractFurnaceBlockEntity.isFuel(new ItemStack(fuel))) throw new ToolException(Describe.id(fuel) + " doesn't burn.");
        Predicate<ItemStack> burns = fuel != null ? s -> s.is(fuel) : null;
        return new SmeltTask(mod, mc, input, wanted, burns, fuel == null ? null : Describe.id(fuel), wait, recipe.getCookingTime(), furnace);
    }

    private static <T extends AbstractCookingRecipe> T recipe(Minecraft mc, RecipeType<T> type, Item input) {
        for (RecipeHolder<T> h : mc.level.getRecipeManager().getAllRecipesFor(type))
            for (var i : Recipes.inputs(h.value())) if (Recipes.accepts(i, input)) return h.value();
        return null;
    }

    @Override public String label() { return "smelting " + wanted + " " + Describe.id(input); }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("loaded", loaded, "smelted", smelted, "wanted", wanted, "collected", CollectTask.gained(before, mc));
        if (pos != null) Json.put(o, "station", pos);
        return o;
    }

    @Override protected String stationName() { return "furnace"; }

    @Override
    protected boolean isStation(BlockState state) {
        if (!(state.getBlock() instanceof AbstractFurnaceBlock)) return false;
        Minecraft mc = Minecraft.getInstance();
        if (state.getBlock() instanceof BlastFurnaceBlock) return recipe(mc, RecipeType.BLASTING, input) != null;
        if (state.getBlock() instanceof SmokerBlock) return recipe(mc, RecipeType.SMOKING, input) != null;
        return recipe(mc, RecipeType.SMELTING, input) != null;
    }

    @Override protected boolean accepts(AbstractContainerMenu menu) { return menu instanceof AbstractFurnaceMenu; }

    @Override
    protected String work(Minecraft mc, AbstractContainerMenu open) throws ToolException {
        AbstractFurnaceMenu menu = (AbstractFurnaceMenu) open;
        if (clicks != null) {
            if (!clicks.tick(mc)) return null;
            clicks = null;
            settle = 4;
        }
        if (settle > 0) {
            // The contents arrive a moment after the screen opens, and after each change.
            settle--;
            return null;
        }
        if (!started) {
            started = true;
            settle = 5;
            return null;
        }
        Slot in = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT), burn = menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT), out = menu.getSlot(AbstractFurnaceMenu.RESULT_SLOT);
        int inside = in.hasItem() ? in.getItem().getCount() : 0;
        if (inside > 0 && !in.getItem().is(input))
            throw new ToolException("the furnace at " + (pos == null ? "hand" : pos.toShortString()) + " is still smelting " + inside + " " + Describe.id(in.getItem().getItem()) + ". Wait for it or use another one");
        if (inside < inFurnace) {
            smelted += inFurnace - inside;
            idle = 0;
        }
        inFurnace = inside;

        // Take results out when the batch is done, so there is always room for the next.
        if (out.hasItem() && (inside == 0 || loaded == 0)) {
            if (!Items.hasRoomFor(mc.player.getInventory(), out.getItem())) throw new ToolException("inventory full, smelted " + smelted + "/" + wanted);
            clicks = new Clicks(menu).quick(out.index);
            return null;
        }
        if (loaded < wanted && inside == 0) {
            int n = Math.min(wanted - loaded, new ItemStack(input).getMaxStackSize());
            clicks = new Clicks(menu);
            int missing = clicks.spread(Clicks.playerSlots(menu), s -> s.is(input), List.of(in.index), n);
            if (missing == n) throw new ToolException("ran out of " + Describe.id(input) + ", smelted " + smelted + "/" + wanted);
            loaded += n - missing;
            inFurnace = n - missing;
            return null;
        }
        if (inside == 0) return "smelted " + smelted + "/" + wanted;
        if (!burn.hasItem() && addFuel(mc, menu, burn, inside)) return null;
        if (!wait && burn.hasItem() || !wait && menu.isLit())
            return "loaded " + loaded + "/" + wanted + ". The results will be ready in about " + inside * cookTicks / 20 + " seconds. Take them out with interact_block and move_items";
        if (menu.isLit()) idle = 0;
        else if (++idle > 200)
            throw new ToolException((burn.hasItem() ? "the furnace isn't smelting" : "out of fuel" + (fuelName == null ? ". Carry coal, charcoal, planks or logs, or name another fuel" : ": no " + fuelName + " left")) + ", smelted " + smelted + "/" + wanted);
        return null;
    }

    private boolean started;

    /** Adds fuel for what is loaded. Returns false if there is none, which is fine as long as the fire is still burning. */
    private boolean addFuel(Minecraft mc, AbstractFurnaceMenu menu, Slot slot, int inside) {
        if (menu.isLit() && wait) return false;
        List<Slot> mine = Clicks.playerSlots(menu);
        for (Predicate<ItemStack> kind : fuel != null ? List.of(fuel) : USUAL_FUEL)
            for (Slot s : mine) {
                ItemStack stack = s.getItem();
                if (stack.isEmpty() || !kind.test(stack) || stack.is(input) || !AbstractFurnaceBlockEntity.isFuel(stack)) continue;
                ItemStack like = stack.copy();
                // Blast furnaces and smokers cook and burn twice as fast, so the number per item is the same.
                int perFuel = Math.max(1, burnTicks(stack) / 200);
                int have = mine.stream().map(Slot::getItem).filter(x -> ItemStack.isSameItemSameComponents(x, like)).mapToInt(ItemStack::getCount).sum();
                int n = Math.min(Math.min(have, stack.getMaxStackSize()), (inside + perFuel - 1) / perFuel);
                clicks = new Clicks(menu);
                clicks.spread(mine, x -> ItemStack.isSameItemSameComponents(x, like), List.of(slot.index), n);
                return true;
            }
        return false;
    }

    private static int burnTicks(ItemStack stack) { return AbstractFurnaceBlockEntity.getFuel().getOrDefault(stack.getItem(), 200); }
}
