package io.github.hazelcaffe.endermcp.act;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Lays out recipes in a container that behaves like Minecraft's for left and right clicks. */
class ClicksTest {
    @BeforeAll static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        //#if MC >= 26.1
        //$$ // Items get their components when a world loads.
        //$$ for (Item i : List.of(Items.IRON_INGOT, Items.STICK, Items.DIRT, Items.AIR)) i.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponents.COMMON_ITEM_COMPONENTS);
        //#endif
    }

    private final SimpleContainer items = new SimpleContainer(20);
    private final List<Slot> slots = new ArrayList<>();
    private ItemStack cursor = ItemStack.EMPTY;

    ClicksTest() {
        for (int i = 0; i < 20; i++) {
            Slot s = new Slot(items, i, 0, 0);
            s.index = i;
            slots.add(s);
        }
    }

    private void click(int slot, int button) {
        ItemStack in = items.getItem(slot);
        if (cursor.isEmpty()) {
            assertEquals(0, button, "only whole stacks are picked up");
            cursor = in;
            items.setItem(slot, ItemStack.EMPTY);
        } else {
            assertTrue(in.isEmpty() || ItemStack.isSameItemSameComponents(in, cursor), "would swap stacks");
            int n = button == 1 ? 1 : cursor.getCount();
            assertTrue(in.getCount() + n <= 64);
            items.setItem(slot, cursor.copyWithCount(in.getCount() + n));
            cursor.shrink(n);
        }
    }

    /** Slots 0-8 are the grid, 9-19 the inventory. Returns what spread() reported as missing. */
    private int spread(Item item, List<Integer> targets, int each) {
        Clicks clicks = new Clicks(null);
        int missing = clicks.spread(slots.subList(9, 20), s -> s.is(item), targets, each);
        clicks.forEachQueued(this::click);
        return missing;
    }

    private int total(Item item) {
        int n = cursor.is(item) ? cursor.getCount() : 0;
        for (int i = 0; i < 20; i++) if (items.getItem(i).is(item)) n += items.getItem(i).getCount();
        return n;
    }

    @Test void putsTheRestBack() {
        items.setItem(12, new ItemStack(Items.IRON_INGOT, 10));
        assertEquals(0, spread(Items.IRON_INGOT, List.of(0, 2, 4), 2));
        for (int i : new int[]{0, 2, 4}) assertEquals(2, items.getItem(i).getCount());
        assertEquals(4, items.getItem(12).getCount());
        assertTrue(cursor.isEmpty());
    }

    @Test void saysWhatIsMissing() {
        items.setItem(9, new ItemStack(Items.IRON_INGOT, 3));
        assertEquals(1, spread(Items.IRON_INGOT, List.of(0, 1), 2));
        assertTrue(cursor.isEmpty());
        assertEquals(3, total(Items.IRON_INGOT));
    }

    @Test void neverLosesOrMixesItems() {
        Random random = new Random(42);
        for (int run = 0; run < 500; run++) {
            items.clearContent();
            for (int i = 9; i < 20; i++) if (random.nextBoolean()) items.setItem(i, new ItemStack(random.nextInt(3) > 0 ? Items.STICK : Items.DIRT, 1 + random.nextInt(64)));
            int sticks = total(Items.STICK), dirt = total(Items.DIRT);
            List<Integer> targets = new ArrayList<>();
            for (int i = 0; i < 9; i++) if (random.nextBoolean()) targets.add(i);
            int each = 1 + random.nextInt(64);
            int missing = spread(Items.STICK, targets, each);
            assertTrue(cursor.isEmpty(), "nothing stays on the cursor");
            assertEquals(Math.max(0, targets.size() * each - sticks), missing);
            assertEquals(sticks, total(Items.STICK));
            assertEquals(dirt, total(Items.DIRT));
            if (missing == 0) for (int t : targets) assertEquals(each, items.getItem(t).getCount());
        }
    }
}
