package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.stacks.GenericStack;
import appeng.api.stacks.AEItemKey;
import appeng.core.definitions.AEItems;
import appeng.integration.modules.itemlists.EncodingHelper;
import appeng.menu.SlotSemantics;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.items.PatternEncodingTermMenu;
import com.google.gson.JsonArray;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.act.Clicks;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.List;

/** Writes a pattern in a pattern encoding terminal and takes it into the inventory. */
final class PatternTask extends TerminalTask {
    private static final int SETTLE = 8;
    private static final int PATIENCE = 40;

    private enum Stage { CLEAR, BLANK, FILL, ENCODE, TAKE }

    private final RecipeHolder<?> recipe;
    private final List<GenericStack> inputs;
    private final List<GenericStack> outputs;
    private final boolean substitutes;
    private Stage stage = Stage.CLEAR;
    private int ticks;

    /** @param recipe a crafting recipe, or null to use the inputs and outputs for a machine */
    PatternTask(EnderMcp mod, BlockPos terminal, RecipeHolder<?> recipe, List<GenericStack> inputs, List<GenericStack> outputs, boolean substitutes) {
        super(mod, terminal, true);
        this.recipe = recipe;
        this.inputs = inputs;
        this.outputs = outputs;
        this.substitutes = substitutes;
    }

    @Override public String label() { return "encoding a pattern for " + (recipe != null ? recipe.id() : outputs.getFirst().what().getId()); }

    private void go(Stage next) {
        stage = next;
        ticks = 0;
    }

    @Override
    protected String inTerminal(Minecraft mc, MEStorageMenu any) throws ToolException {
        PatternEncodingTermMenu menu = (PatternEncodingTermMenu) any;
        Slot blank = menu.getSlots(SlotSemantics.BLANK_PATTERN).getFirst(), encoded = menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst();
        ticks++;
        switch (stage) {
            case CLEAR -> {
                // A pattern that someone left there would be overwritten.
                if (!encoded.hasItem()) go(Stage.BLANK);
                else if (ticks == 1) new Clicks(menu).quick(encoded.index).tick(mc);
                else if (ticks > PATIENCE) throw new ToolException("the terminal still holds another pattern, and the inventory has no room for it");
            }
            case BLANK -> {
                boolean stored = stored(menu, k -> k instanceof AEItemKey i && AEItems.BLANK_PATTERN.is(i)) > 0;
                if (blank.hasItem() || stored) {
                    go(Stage.FILL);
                    return null;
                }
                Slot mine = Clicks.playerSlots(menu).stream().filter(s -> AEItems.BLANK_PATTERN.is(s.getItem())).findFirst().orElse(null);
                if (mine == null && ticks == 1) throw new ToolException("there is no blank pattern in the terminal, the network or the inventory. Craft ae2:blank_pattern first");
                if (ticks == 1) new Clicks(menu).left(mine.index).right(blank.index).left(mine.index).tick(mc);
                else if (ticks > PATIENCE) throw new ToolException("the blank patterns don't go into the terminal");
            }
            case FILL -> {
                if (ticks == 1) {
                    if (recipe != null) EncodingHelper.encodeCraftingRecipe(menu, recipe, List.of(), s -> true);
                    else EncodingHelper.encodeProcessingRecipe(menu, inputs.stream().map(List::of).toList(), outputs);
                    menu.setSubstitute(substitutes);
                }
                if (ticks < SETTLE) return null;
                menu.encode();
                go(Stage.ENCODE);
            }
            case ENCODE -> {
                if (encoded.hasItem() && !AEItems.BLANK_PATTERN.is(encoded.getItem())) {
                    describe(mc, encoded.getItem());
                    new Clicks(menu).quick(encoded.index).tick(mc);
                    go(Stage.TAKE);
                } else if (ticks > PATIENCE) throw new ToolException("the terminal did not write the pattern. The recipe may not fit this kind of pattern");
            }
            case TAKE -> {
                if (!encoded.hasItem()) return "wrote the pattern. It is in the inventory. Put it into a pattern provider";
                if (ticks > PATIENCE) throw new ToolException("the pattern is written, but the inventory is full. It is still in the terminal");
            }
        }
        return null;
    }

    private void describe(Minecraft mc, ItemStack pattern) {
        result.addProperty("pattern", Describe.id(pattern.getItem()));
        var details = appeng.api.crafting.PatternDetailsHelper.decodePattern(pattern, mc.level);
        if (details == null) return;
        JsonArray in = new JsonArray(), out = new JsonArray();
        for (var i : details.getInputs()) in.add(amount(i.getPossibleInputs()[0].what(), i.getPossibleInputs()[0].amount() * i.getMultiplier()));
        for (GenericStack o : details.getOutputs()) out.add(amount(o.what(), o.amount()));
        result.add("inputs", in);
        result.add("outputs", out);
    }
}
