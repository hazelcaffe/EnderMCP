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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Crafts one kind of item by laying out the ingredients in a real crafting grid, click by click. */
public final class CraftTask extends StationTask {
    private static final TagKey<Block> TABLES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "player_workstations/crafting_tables"));
    private static final int RESULT_TICKS = 40;

    /** A recipe laid out on a grid: rows from the top, left to right, with nulls for empty cells. */
    record Layout(RecipeHolder<CraftingRecipe> recipe, int width, int height, List<Ingredient> cells) {}

    private enum Step { LAY_OUT, WAIT_FOR_RESULT, TAKE, SETTLE }

    private final Item item;
    private final int wanted;
    private final Layout layout;
    private final int perCraft;
    private final Map<Item, Integer> before;
    private final int hadBefore;
    private Step step = Step.LAY_OUT;
    private Clicks clicks;
    private int batches;
    private int waited;

    private CraftTask(EnderMcp mod, Minecraft mc, Item item, int wanted, Layout layout, int perCraft, BlockPos table) {
        super(mod, table, 16);
        this.item = item;
        this.wanted = wanted;
        this.layout = layout;
        this.perCraft = perCraft;
        this.before = Items.totals(mc.player.getInventory());
        this.hadBefore = before.getOrDefault(item, 0);
    }

    public static CraftTask create(EnderMcp mod, Minecraft mc, Item item, int wanted, String recipeId, BlockPos table) throws ToolException {
        List<Layout> known = new ArrayList<>();
        boolean special = false;
        for (RecipeHolder<CraftingRecipe> h : mc.level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipeId != null ? !h.id().toString().equals(recipeId) : !Recipes.output(h.value(), mc.level.registryAccess()).is(item)) continue;
            Layout l = layout(h);
            if (l == null) special = true;
            else known.add(l);
        }
        if (known.isEmpty()) {
            if (special) throw new ToolException("This recipe is made by code, so EnderMCP can't lay it out. Open a crafting table with interact_block and use click_slot.");
            throw new ToolException(recipeId != null ? "There is no crafting recipe '" + recipeId + "'. find_recipes lists recipe IDs."
                    : Describe.id(item) + " has no crafting recipe. find_recipes shows other ways to get it.");
        }
        Layout best = null;
        List<String> bestMissing = null;
        for (Layout l : known) {
            ItemStack out = Recipes.output(l.recipe.value(), mc.level.registryAccess());
            int crafts = (wanted + out.getCount() - 1) / out.getCount();
            List<String> missing = missing(mc.player.getInventory(), l, crafts);
            if (bestMissing == null || missing.size() < bestMissing.size()) {
                best = l;
                bestMissing = missing;
            }
        }
        if (!bestMissing.isEmpty())
            throw new ToolException("Not enough ingredients for " + wanted + " " + Describe.id(item) + ". Missing: " + String.join(", ", bestMissing)
                    + (known.size() > 1 ? ". There are " + known.size() + " recipes, see find_recipes." : "."));
        ItemStack out = Recipes.output(best.recipe.value(), mc.level.registryAccess());
        return new CraftTask(mod, mc, out.getItem(), wanted, best, out.getCount(), table);
    }

    private static Layout layout(RecipeHolder<CraftingRecipe> h) {
        CraftingRecipe r = h.value();
        if (r.isSpecial()) return null;
        List<Ingredient> all;
        try {
            all = r.getIngredients();
        } catch (Throwable t) {
            return null;
        }
        if (all.isEmpty() || all.size() > 9) return null;
        int w, height;
        if (r instanceof ShapedRecipe s) {
            w = s.getWidth();
            height = s.getHeight();
            if (w * height != all.size() || w > 3 || height > 3) return null;
        } else {
            w = all.size() <= 4 ? 2 : 3;
            height = (all.size() + w - 1) / w;
        }
        List<Ingredient> cells = new ArrayList<>();
        for (int i = 0; i < w * height; i++) cells.add(i < all.size() && all.get(i) != null && !all.get(i).isEmpty() ? all.get(i) : null);
        return new Layout(h, w, height, cells);
    }

    /**
     * Picks a stack type for every cell, so that each can be filled the given number of times. Returns null if the
     * inventory doesn't hold enough. Cells with the fewest choices go first.
     */
    private static ItemStack[] assign(Iterable<ItemStack> carried, Layout l, int batches) {
        List<ItemStack> kinds = new ArrayList<>();
        List<Integer> left = new ArrayList<>();
        for (ItemStack s : carried) {
            if (s.isEmpty()) continue;
            int k = 0;
            while (k < kinds.size() && !ItemStack.isSameItemSameComponents(kinds.get(k), s)) k++;
            if (k == kinds.size()) {
                kinds.add(s);
                left.add(0);
            }
            left.set(k, left.get(k) + s.getCount());
        }
        List<Integer> order = new ArrayList<>();
        int[] choices = new int[l.cells.size()];
        for (int c = 0; c < l.cells.size(); c++) {
            if (l.cells.get(c) == null) continue;
            order.add(c);
            for (ItemStack k : kinds) if (l.cells.get(c).test(k)) choices[c]++;
        }
        order.sort(java.util.Comparator.comparingInt(c -> choices[c]));
        ItemStack[] out = new ItemStack[l.cells.size()];
        for (int c : order) {
            int best = -1;
            for (int k = 0; k < kinds.size(); k++)
                if (left.get(k) >= batches && kinds.get(k).getMaxStackSize() >= batches && l.cells.get(c).test(kinds.get(k)) && (best < 0 || left.get(k) > left.get(best))) best = k;
            if (best < 0) return null;
            left.set(best, left.get(best) - batches);
            out[c] = kinds.get(best);
        }
        return out;
    }

    private static List<ItemStack> main(Inventory inv) { return inv.items; }

    /** What to get before the recipe can be made that many times. Empty if there is enough. */
    private static List<String> missing(Inventory inv, Layout l, int crafts) {
        // Several rounds may use different variants, such as two kinds of planks, so count one craft at a time.
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack s : main(inv)) left.add(s.copy());
        Map<String, Integer> missing = new LinkedHashMap<>();
        var tags = Recipes.tagsByContent();
        for (int n = 0; n < crafts; n++)
            for (Ingredient cell : l.cells) {
                if (cell == null) continue;
                ItemStack from = null;
                for (ItemStack s : left) if (!s.isEmpty() && cell.test(s) && (from == null || s.getCount() > from.getCount())) from = s;
                if (from != null) from.shrink(1);
                else missing.merge(Recipes.describe(cell, tags), 1, Integer::sum);
            }
        List<String> out = new ArrayList<>();
        missing.forEach((what, n) -> out.add(n + "x " + what));
        return out;
    }

    @Override public String label() { return "crafting " + wanted + " " + Describe.id(item); }

    @Override
    public JsonObject progress(Minecraft mc) {
        JsonObject o = Json.obj("crafted", made(mc), "wanted", wanted);
        if (pos != null) Json.put(o, "station", pos);
        return o;
    }

    private int made(Minecraft mc) { return Math.max(0, Items.count(mc.player.getInventory(), s -> s.is(item)) - hadBefore); }

    @Override protected String stationName() { return "crafting table"; }

    @Override protected boolean isStation(BlockState state) { return state.is(Blocks.CRAFTING_TABLE) || state.is(TABLES); }

    @Override
    protected boolean accepts(AbstractContainerMenu menu) {
        CraftingContainer grid = grid(menu);
        return grid != null && result(menu) != null && grid.getWidth() >= layout.width && grid.getHeight() >= layout.height;
    }

    private static CraftingContainer grid(AbstractContainerMenu menu) {
        for (Slot s : menu.slots) if (s.container instanceof CraftingContainer c) return c;
        return null;
    }

    private static Slot result(AbstractContainerMenu menu) {
        for (Slot s : menu.slots) if (s instanceof ResultSlot) return s;
        return null;
    }

    private static Slot cell(AbstractContainerMenu menu, CraftingContainer grid, int index) {
        for (Slot s : menu.slots) if (s.container == grid && s.getContainerSlot() == index) return s;
        throw new IllegalStateException("no slot for grid cell " + index);
    }

    @Override
    protected String work(Minecraft mc, AbstractContainerMenu menu) throws ToolException {
        CraftingContainer grid = grid(menu);
        Slot result = result(menu);
        if (clicks != null) {
            if (!clicks.tick(mc)) return null;
            clicks = null;
        }
        switch (step) {
            case LAY_OUT -> {
                int made = made(mc);
                if (made >= wanted) return "crafted " + made + " " + Describe.id(item);
                if (!menu.getCarried().isEmpty()) throw new ToolException("the mouse cursor holds an item. Put it down with click_slot first");
                for (int i = 0; i < grid.getContainerSize(); i++) if (!grid.getItem(i).isEmpty()) {
                    emptyGrid(menu, grid);
                    return null;
                }
                if (!Items.hasRoomFor(mc.player.getInventory(), new ItemStack(item))) throw new ToolException("inventory full, crafted " + made + "/" + wanted);
                lay(mc, menu, grid, made);
                expected = made + batches * perCraft;
                step = Step.WAIT_FOR_RESULT;
                waited = 0;
            }
            case WAIT_FOR_RESULT -> {
                if (result.getItem().is(item)) {
                    clicks = new Clicks(menu).quick(result.index);
                    step = Step.TAKE;
                    waited = 0;
                } else if (++waited > RESULT_TICKS) {
                    emptyGrid(menu, grid);
                    throw new ToolException("the server gave no result for recipe " + layout.recipe.id() + ". It may be locked (gamerule doLimitedCrafting) or changed by a mod");
                }
            }
            case TAKE -> {
                step = Step.SETTLE;
                waited = 0;
            }
            case SETTLE -> {
                // Give the server a moment to correct what the client predicted. The client only knows the first result of
                // several, so while some are missing it waits longer. A slow server needs that.
                if (++waited < 4 || waited < RESULT_TICKS && made(mc) < Math.min(wanted, expected)) return null;
                step = Step.LAY_OUT;
            }
        }
        return null;
    }

    private void emptyGrid(AbstractContainerMenu menu, CraftingContainer grid) {
        clicks = new Clicks(menu);
        for (Slot s : menu.slots) if (s.container == grid && s.hasItem()) clicks.quick(s.index);
        if (++emptied > 100) throw new IllegalStateException("the grid can't be emptied");
    }

    private int emptied;
    /** How many there should be after the current layout. */
    private int expected;

    private void lay(Minecraft mc, AbstractContainerMenu menu, CraftingContainer grid, int made) throws ToolException {
        List<Slot> sources = Clicks.playerSlots(menu);
        List<ItemStack> carried = sources.stream().map(Slot::getItem).toList();
        ItemStack[] kinds = null;
        for (batches = Math.min(64, (wanted - made + perCraft - 1) / perCraft); batches > 0; batches--) if ((kinds = assign(carried, layout, batches)) != null) break;
        if (kinds == null) throw new ToolException("ran out of ingredients, crafted " + made + "/" + wanted);
        List<ItemStack> input = new ArrayList<>();
        for (ItemStack k : kinds) input.add(k == null ? ItemStack.EMPTY : k.copyWithCount(1));
        if (!layout.recipe.value().matches(CraftingInput.of(layout.width, layout.height, input), mc.level))
            throw new ToolException("recipe " + layout.recipe.id() + " needs a special layout. Open a crafting table with interact_block and use click_slot");
        clicks = new Clicks(menu);
        boolean[] done = new boolean[kinds.length];
        for (int c = 0; c < kinds.length; c++) {
            if (kinds[c] == null || done[c]) continue;
            ItemStack kind = kinds[c];
            List<Integer> cells = new ArrayList<>();
            for (int d = c; d < kinds.length; d++)
                if (kinds[d] == kind) {
                    done[d] = true;
                    cells.add(cell(menu, grid, d / layout.width * grid.getWidth() + d % layout.width).index);
                }
            ItemStack like = kind.copy();
            clicks.spread(sources, s -> ItemStack.isSameItemSameComponents(s, like), cells, batches);
        }
    }

    /** Puts everything back when the task is stopped halfway through a layout in the player's own grid. */
    @Override
    public void end(Minecraft mc) {
        super.end(mc);
        if (mc.player == null || mc.player.containerMenu != mc.player.inventoryMenu || mc.player.isDeadOrDying()) return;
        AbstractContainerMenu menu = mc.player.inventoryMenu;
        try {
            Clicks back = new Clicks(menu);
            if (!menu.getCarried().isEmpty()) {
                for (Slot s : Clicks.playerSlots(menu)) if (!s.hasItem()) {
                    back.left(s.index);
                    break;
                }
            }
            CraftingContainer grid = grid(menu);
            for (Slot s : menu.slots) if (s.container == grid && s.hasItem()) back.quick(s.index);
            while (!back.tick(mc)) ;
        } catch (ToolException e) {
            EnderMcp.LOG.warn("Could not empty the crafting grid: {}", e.getMessage());
        }
    }
}
