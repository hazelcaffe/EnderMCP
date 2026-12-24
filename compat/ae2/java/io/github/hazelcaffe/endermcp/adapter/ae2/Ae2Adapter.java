package io.github.hazelcaffe.endermcp.adapter.ae2;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.widgets.ITooltip;
import appeng.core.network.serverbound.InventoryActionPacket;
import appeng.helpers.InventoryAction;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.adapter.Adapters.BuiltInTask;
import io.github.hazelcaffe.endermcp.api.AdapterException;
import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;
import io.github.hazelcaffe.endermcp.api.Param;
import io.github.hazelcaffe.endermcp.api.ScreenReader;
import io.github.hazelcaffe.endermcp.api.ToolBuilder;
import io.github.hazelcaffe.endermcp.api.ToolCall;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.game.Ids.Matcher;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Lets the AI work with Applied Energistics 2: storage, crafting jobs, patterns, cables and finding faults. */
public final class Ae2Adapter implements EnderMcpAdapter {
    private static final Pattern AMOUNT = Pattern.compile("(\\d{1,9})\\s*x?\\s+(.+)");
    private static final String TERMINAL = " Uses the open ME terminal, a wireless one that you carry, or walks to the nearest within " + TerminalTask.RADIUS + " blocks.";

    @Override public String modId() { return "ae2"; }

    @Override
    public void register(AdapterRegistrar registrar) {
        registrar.hint("Applied Energistics 2: use the ae2_ tools for ME networks: storage, autocrafting, patterns, cables, faults. Read ae2_guide before building something.");

        terminal(registrar.tool("storage")
                .description("List what an ME network stores and can craft." + TERMINAL)
                .param(Param.string("search", "Words that must be in the ID or name, such as iron ingot. Leave out for everything, most first."))
                .param(Param.bool("craftable_only", "Only what the network has patterns for. Default false."))
                .param(Param.integer("limit", "Most entries to return. Default 40.", 1, 200))
                .param(Param.integer("offset", "How many to skip, to read on. Default 0.", 0, 1_000_000)))
                .task(call -> task(new StorageTask(EnderMcp.get(), terminal(call), call.string("search", null), call.bool("craftable_only", false), call.integer("limit", 40), call.integer("offset", 0))));

        terminal(registrar.tool("take")
                .description("Take an exact number of items out of an ME network into the inventory." + TERMINAL)
                .param(Param.string("item", "Item ID or #tag.").required())
                .param(Param.integer("count", "How many. Default 1.", 1, 2304)))
                .task(call -> task(new TakeTask(EnderMcp.get(), terminal(call), Ids.items(List.of(call.string("item", ""))), call.integer("count", 1))));

        terminal(registrar.tool("put")
                .description("Put items from the inventory into an ME network." + TERMINAL)
                .param(Param.strings("items", "Item IDs or #tags.", 50).required())
                .param(Param.integer("count", "How many in total. Leave out for all of them.", 1, 2304)))
                .task(call -> task(new PutTask(EnderMcp.get(), terminal(call), Ids.items(call.strings("items")), call.integer("count", Integer.MAX_VALUE))));

        terminal(registrar.tool("craft")
                .description("Let an ME network craft something with its patterns, machines and crafting CPUs, including everything needed for it. Tells what is missing if it can't. "
                        + "The result stays in the network: get it with ae2_take." + TERMINAL)
                .param(Param.string("item", "Item ID, or fluid ID.").required())
                .param(Param.integer("count", "How many to make, on top of what is stored. Fluids in mB, 1000 per bucket. Default 1.", 1, 1_000_000_000))
                .param(Param.bool("plan_only", "Only work out what it needs, and start nothing. Default false."))
                .param(Param.bool("wait", "Watch until the job is done. false returns once it has started. Default true.")))
                .task(call -> task(new AutoCraftTask(EnderMcp.get(), terminal(call), key(call.string("item", "")), call.integer("count", 1), !call.bool("plan_only", false), call.bool("wait", true))));

        terminal(registrar.tool("crafting")
                .description("List the crafting CPUs of an ME network, what each one works on, how far it is and which step waits for what. Can also cancel jobs." + TERMINAL)
                .param(Param.string("cancel", "Item ID. Cancels the jobs that make this item.")))
                .task(call -> task(new JobsTask(EnderMcp.get(), terminal(call), call.has("cancel") ? key(call.string("cancel", "")) : null)));

        terminal(registrar.tool("encode_pattern")
                .description("Write a pattern, which teaches an ME network a recipe, and take it into the inventory. For crafting, stonecutting and smithing give item or recipe. "
                        + "For a machine such as a furnace or inscriber give inputs and outputs. Needs an ME pattern encoding terminal and a blank pattern. "
                        + "Then put it into a pattern provider: use interact_block on it, then move_items. Crafting patterns need a molecular assembler next to the provider, others the machine.")
                .param(Param.string("item", "What the pattern makes, by crafting."))
                .param(Param.string("recipe", "Recipe ID, if there is more than one recipe for the item."))
                .param(Param.strings("inputs", "What goes into the machine for one round, such as [\"1 minecraft:raw_iron\"]. Fluids in mB, such as \"1000 minecraft:water\".", 81))
                .param(Param.strings("outputs", "What comes out of it. The main product first.", 27))
                .param(Param.bool("substitutes", "Let the network use other items that the recipe accepts, such as any planks. Default false.")))
                .task(Ae2Adapter::pattern);

        registrar.tool("place_part")
                .description("Place AE2 cables, or parts such as terminals, buses, panels and cable anchors. A block holds one cable in its center and one part on each side. "
                        + "Place full blocks such as drives and controllers with place_block. Cables and devices that touch connect by themselves, unless the cable colors differ.")
                .param(Param.string("item", "Item ID, such as ae2:fluix_glass_cable or ae2:storage_bus.").required())
                .param(Param.integer("x", "Block X that gets the part.", -30_000_000, 30_000_000).required())
                .param(Param.integer("y", "Block Y.", -2048, 2048).required())
                .param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000).required())
                .param(Param.integer("to_x", "For a straight line: where it ends. Leave out what stays the same.", -30_000_000, 30_000_000))
                .param(Param.integer("to_y", "End of the line.", -2048, 2048))
                .param(Param.integer("to_z", "End of the line.", -30_000_000, 30_000_000))
                .param(Param.choice("side", "For parts, not cables: the side of this block that the part is on. A terminal faces that way. A bus works on the neighbour there.", "down", "up", "north", "south", "west", "east"))
                .task(Ae2Adapter::place);

        registrar.tool("use_part")
                .description("Right-click one part of a cable block, such as a bus or terminal: opens its settings. With an item: puts in an upgrade card, or with a wrench and sneak takes the part off.")
                .param(Param.integer("x", "Block X.", -30_000_000, 30_000_000).required())
                .param(Param.integer("y", "Block Y.", -2048, 2048).required())
                .param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000).required())
                .param(Param.choice("side", "The side of the block that the part is on, or center for the cable.", "center", "down", "up", "north", "south", "west", "east").required())
                .param(Param.string("item", "Item to click with. Default: the empty hand."))
                .param(Param.bool("sneak", "Sneak while clicking. Default false."))
                .task(call -> task(new UsePartTask(EnderMcp.get(), call.minecraft(), new BlockPos(call.integer("x", 0), call.integer("y", 0), call.integer("z", 0)), Direction.byName(call.string("side", "")),
                        call.has("item") ? Ids.item(call.string("item", "")) : null, call.bool("sneak", false))));

        registrar.tool("network")
                .description("Check all AE2 devices nearby: how many of each there are, which have no power or channel, controller conflicts, full storage cells and full cables. "
                        + "With an ae2:network_tool in the inventory also power, channel and machine totals. Use this first when something doesn't work.")
                .param(Param.integer("radius", "How far to look, in blocks. Default 32.", 1, 96))
                .task(call -> task(new NetworkTask(EnderMcp.get(), call.minecraft(), call.minecraft().player.blockPosition(), call.integer("radius", 32))));

        registrar.tool("inspect")
                .description("Look closely at one AE2 block from afar: the cable and parts in it, channels in use, storage cells of a drive, what is wrong.")
                .param(Param.integer("x", "Block X.", -30_000_000, 30_000_000).required())
                .param(Param.integer("y", "Block Y.", -2048, 2048).required())
                .param(Param.integer("z", "Block Z.", -30_000_000, 30_000_000).required())
                .readOnly()
                .handler(call -> check(() -> NetworkTask.inspect(call.minecraft(), new BlockPos(call.integer("x", 0), call.integer("y", 0), call.integer("z", 0)))));

        registrar.tool("set_filter")
                .description("Set or clear one filter slot in the open screen of an AE2 device, such as an import bus, storage bus, level emitter or interface. "
                        + "Doesn't use up the item. Open the device first, with ae2_use_part or for full blocks with interact_block.")
                .param(Param.string("item", "Item or fluid ID. Leave out to clear the slot."))
                .param(Param.integer("slot", "Slot number from read_screen. Default: the first empty filter slot.", 0, 1000))
                .param(Param.integer("amount", "For an interface: how many to keep in stock there. Fluids in mB.", 1, 1_000_000))
                .handler(call -> check(() -> filter(call)));

        registrar.tool("guide")
                .description("Search or read AE2's guide: channels, energy, autocrafting, subnetworks, every device, example setups.")
                .param(Param.string("search", "Words to look for, such as level emitter."))
                .param(Param.string("page", "Page to read, as given by a search."))
                .param(Param.integer("offset", "Where to go on reading a long page. Default 0.", 0, 1_000_000))
                .readOnly()
                .handler(Guide::read);

        registrar.screenReader(new ScreenReader() {
            @Override public boolean canRead(Screen screen) { return screen instanceof AEBaseScreen<?>; }

            @Override public JsonObject read(Screen screen, Positions at) { return screen((AEBaseScreen<?>) screen, at); }
        });
    }

    /** Lets the AI choose between several terminals. */
    private static ToolBuilder terminal(ToolBuilder tool) {
        return tool.param(Param.integer("terminal_x", "Position of the terminal to use, if there are several networks.", -30_000_000, 30_000_000))
                .param(Param.integer("terminal_y", "Its Y.", -2048, 2048))
                .param(Param.integer("terminal_z", "Its Z.", -30_000_000, 30_000_000));
    }

    private static BlockPos terminal(ToolCall call) throws AdapterException {
        boolean x = call.has("terminal_x"), y = call.has("terminal_y"), z = call.has("terminal_z");
        if (!x && !y && !z) return null;
        if (!x || !y || !z) throw new AdapterException("Give terminal_x, terminal_y and terminal_z together, or none of them.");
        return new BlockPos(call.integer("terminal_x", 0), call.integer("terminal_y", 0), call.integer("terminal_z", 0));
    }

    private static BuiltInTask task(io.github.hazelcaffe.endermcp.task.Task task) { return new BuiltInTask(task); }

    @FunctionalInterface
    private interface Work { JsonElement run() throws ToolException, AdapterException; }

    private static JsonElement check(Work work) throws AdapterException {
        try {
            return work.run();
        } catch (ToolException e) {
            throw new AdapterException(e.getMessage());
        }
    }

    // ---- items and fluids ----

    private static Matcher<AEKey> key(String text) throws ToolException {
        ResourceLocation id = ResourceLocation.tryParse(text.strip());
        if (id != null && !BuiltInRegistries.ITEM.containsKey(id) && BuiltInRegistries.FLUID.containsKey(id)) return new Matcher<>(id.toString(), k -> k instanceof AEFluidKey && k.getId().equals(id));
        Matcher<ItemStack> items = Ids.items(List.of(text));
        return new Matcher<>(items.label(), k -> k instanceof AEItemKey i && items.test(i.getReadOnlyStack()));
    }

    private static GenericStack stack(String text) throws ToolException {
        var m = AMOUNT.matcher(text.strip());
        long amount = m.matches() ? Long.parseLong(m.group(1)) : 1;
        return new GenericStack(one(m.matches() ? m.group(2) : text), Math.max(1, amount));
    }

    private static AEKey one(String text) throws ToolException {
        ResourceLocation id = ResourceLocation.tryParse(text.strip());
        if (id != null && !BuiltInRegistries.ITEM.containsKey(id) && BuiltInRegistries.FLUID.containsKey(id)) return AEFluidKey.of(BuiltInRegistries.FLUID.get(id));
        return AEItemKey.of(Ids.item(text));
    }

    // ---- patterns ----

    private static BuiltInTask pattern(ToolCall call) throws Exception {
        List<GenericStack> in = new ArrayList<>(), out = new ArrayList<>();
        for (String s : call.strings("inputs")) in.add(stack(s));
        for (String s : call.strings("outputs")) out.add(stack(s));
        boolean machine = !in.isEmpty() || !out.isEmpty();
        if (machine && (in.isEmpty() || out.isEmpty())) throw new AdapterException("A machine pattern needs both inputs and outputs.");
        if (machine == (call.has("item") || call.has("recipe"))) throw new AdapterException("Give either item or recipe, or inputs and outputs for a machine.");
        return task(new PatternTask(EnderMcp.get(), terminal(call), machine ? null : recipe(call), in, out, call.bool("substitutes", false)));
    }

    private static RecipeHolder<?> recipe(ToolCall call) throws Exception {
        Minecraft mc = call.minecraft();
        var manager = mc.level.getRecipeManager();
        if (call.has("recipe")) {
            ResourceLocation id = ResourceLocation.tryParse(call.string("recipe", ""));
            RecipeHolder<?> r = id == null ? null : manager.byKey(id).orElse(null);
            if (r == null) throw new AdapterException("There is no recipe '" + call.string("recipe", "") + "'. find_recipes lists recipes with their IDs.");
            if (!fits(r)) throw new AdapterException("This recipe isn't for crafting, stonecutting or smithing. Give inputs and outputs instead.");
            return r;
        }
        Item item = Ids.item(call.string("item", ""));
        List<RecipeHolder<?>> all = new ArrayList<>();
        for (RecipeHolder<?> r : manager.getRecipes()) if (fits(r) && !r.value().isSpecial() && r.value().getResultItem(mc.level.registryAccess()).is(item)) all.add(r);
        List<RecipeHolder<?>> crafting = all.stream().filter(r -> r.value().getType() == RecipeType.CRAFTING).toList();
        if (!crafting.isEmpty()) all = crafting;
        if (all.isEmpty()) throw new AdapterException("There is no crafting recipe for this item. If a machine makes it, give inputs and outputs. find_recipes shows how it is made.");
        if (all.size() == 1) return all.getFirst();
        ResourceLocation name = BuiltInRegistries.ITEM.getKey(item);
        for (RecipeHolder<?> holder : all) if (holder.id().equals(name)) return holder;
        throw new AdapterException("There are " + all.size() + " recipes. Choose one with recipe: " + String.join(", ", all.stream().limit(15).map(holder -> holder.id().toString()).toList()));
    }

    private static boolean fits(RecipeHolder<?> r) {
        RecipeType<?> t = r.value().getType();
        return t == RecipeType.CRAFTING || t == RecipeType.STONECUTTING || t == RecipeType.SMITHING;
    }

    // ---- parts ----

    private static BuiltInTask place(ToolCall call) throws Exception {
        BlockPos from = new BlockPos(call.integer("x", 0), call.integer("y", 0), call.integer("z", 0));
        BlockPos to = new BlockPos(call.integer("to_x", from.getX()), call.integer("to_y", from.getY()), call.integer("to_z", from.getZ()));
        BlockPos d = to.subtract(from);
        int length = Math.abs(d.getX()) + Math.abs(d.getY()) + Math.abs(d.getZ());
        if (Math.max(Math.abs(d.getX()), Math.max(Math.abs(d.getY()), Math.abs(d.getZ()))) != length) throw new AdapterException("The line must be straight. Place one line after the other.");
        if (length > 128) throw new AdapterException("The line is longer than 128 blocks. Place it in parts.");
        List<BlockPos> line = new ArrayList<>();
        for (int i = 0; i <= length; i++) line.add(from.offset(Integer.signum(d.getX()) * i, Integer.signum(d.getY()) * i, Integer.signum(d.getZ()) * i));
        return task(new PlacePartTask(EnderMcp.get(), call.minecraft(), Ids.item(call.string("item", "")), line, call.has("side") ? Direction.byName(call.string("side", "")) : null));
    }

    // ---- screens ----

    private static JsonObject filter(ToolCall call) throws ToolException, AdapterException {
        Minecraft mc = call.minecraft();
        if (!(mc.screen instanceof AEBaseScreen<?> screen)) throw new AdapterException("No AE2 screen is open. Open the device first, with ae2_use_part or for full blocks with interact_block.");
        List<Slot> slots = filters(screen.getMenu());
        if (slots.isEmpty()) throw new AdapterException("This screen has no filter slots.");
        Slot slot = null;
        for (Slot s : slots) if (call.has("slot") ? s.index == call.integer("slot", -1) : !s.hasItem()) { slot = s; break; }
        if (slot == null) throw new AdapterException(call.has("slot") ? "Slot " + call.integer("slot", -1) + " is not a filter slot. The filter slots are " + slots.stream().map(s -> s.index).toList() + "."
                : "All filter slots are in use. Say which slot to change.");
        ItemStack stack = ItemStack.EMPTY;
        if (call.has("item")) {
            AEKey key = one(call.string("item", ""));
            stack = call.has("amount") || !(key instanceof AEItemKey) ? GenericStack.wrapInItemStack(key, call.integer("amount", key.getAmountPerUnit())) : ((AEItemKey) key).toStack();
        }
        PacketDistributor.sendToServer(new InventoryActionPacket(InventoryAction.SET_FILTER, slot.index, stack));
        return Json.obj("slot", slot.index, "set_to", call.has("item") ? call.string("item", "") : "nothing", "note", "read_screen shows whether the device took it.");
    }

    private static List<Slot> filters(AEBaseMenu menu) { return menu.getSlots(SlotSemantics.CONFIG).stream().filter(Slot::isActive).toList(); }

    private static JsonObject screen(AEBaseScreen<?> screen, ScreenReader.Positions at) {
        JsonArray buttons = new JsonArray();
        for (GuiEventListener c : screen.children()) {
            if (!(c instanceof AbstractWidget w) || !(c instanceof ITooltip t) || !w.visible) continue;
            String text = String.join(" / ", t.getTooltipMessage().stream().map(l -> l.getString().replace('\n', ' ').strip()).filter(l -> !l.isEmpty()).toList());
            // read_screen lists the others with their label.
            if (!text.isEmpty() && !text.equals(w.getMessage().getString().replace('\n', ' ').strip())) buttons.add(Json.obj("button", Json.untrusted(text), "x", at.x(w.getX() + w.getWidth() / 2.0), "y", at.y(w.getY() + w.getHeight() / 2.0)));
        }
        JsonObject o = Json.obj("icon_buttons", buttons);
        List<Slot> filters = filters(screen.getMenu());
        if (!filters.isEmpty()) {
            JsonArray list = new JsonArray();
            for (Slot s : filters) {
                GenericStack g = GenericStack.fromItemStack(s.getItem());
                if (g != null) list.add(Json.obj("slot", s.index, "id", g.what().getId(), "amount", g.amount()));
            }
            o.add("filters", list);
            Json.put(o, "filter_slots", filters.getFirst().index + " to " + filters.getLast().index + ". Change them with ae2_set_filter");
        }
        if (screen instanceof MEStorageScreen<?>) Json.put(o, "note", "Use ae2_storage, ae2_take, ae2_put and ae2_craft for the network's contents.");
        return o;
    }
}
