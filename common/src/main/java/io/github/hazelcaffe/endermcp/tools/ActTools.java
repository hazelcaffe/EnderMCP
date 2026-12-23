package io.github.hazelcaffe.endermcp.tools;

import com.google.gson.JsonObject;
import io.github.hazelcaffe.endermcp.act.Items;
import io.github.hazelcaffe.endermcp.game.Describe;
import io.github.hazelcaffe.endermcp.game.Ids;
import io.github.hazelcaffe.endermcp.game.Wanted;
import io.github.hazelcaffe.endermcp.mcp.Schema;
import io.github.hazelcaffe.endermcp.mcp.ToolResult;
import io.github.hazelcaffe.endermcp.task.AttackTask;
import io.github.hazelcaffe.endermcp.task.BreakTask;
import io.github.hazelcaffe.endermcp.task.BuildTask;
import io.github.hazelcaffe.endermcp.task.CraftTask;
import io.github.hazelcaffe.endermcp.task.EatTask;
import io.github.hazelcaffe.endermcp.task.FollowTask;
import io.github.hazelcaffe.endermcp.task.InteractTask;
import io.github.hazelcaffe.endermcp.task.LookTask;
import io.github.hazelcaffe.endermcp.task.PlaceTask;
import io.github.hazelcaffe.endermcp.task.SleepTask;
import io.github.hazelcaffe.endermcp.task.SmeltTask;
import io.github.hazelcaffe.endermcp.task.UseItemTask;
import io.github.hazelcaffe.endermcp.tool.Args;
import io.github.hazelcaffe.endermcp.tool.Json;
import io.github.hazelcaffe.endermcp.tool.Tool;
import io.github.hazelcaffe.endermcp.tool.Tool.Access;
import io.github.hazelcaffe.endermcp.tool.ToolContext;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import io.github.hazelcaffe.endermcp.tool.ToolRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Tools that use, place, craft, fight and handle items. */
final class ActTools {
    private static final String[] SIDES = {"down", "up", "north", "south", "west", "east"};

    private ActTools() {}

    private static Map<BlockPos, Wanted> plan(List<Args> parts) throws ToolException {
        Map<BlockPos, Wanted> plan = new LinkedHashMap<>();
        for (Args part : parts) {
            Wanted wanted = Wanted.parse(part.str("block"));
            List<Integer> from = part.integers("from"), to = part.has("to") ? part.integers("to") : from;
            BoundingBox box = BoundingBox.fromCorners(new BlockPos(from.get(0), from.get(1), from.get(2)), new BlockPos(to.get(0), to.get(1), to.get(2)));
            if ((long) box.getXSpan() * box.getYSpan() * box.getZSpan() > 10L * BuildTask.MAX_BLOCKS) throw new ToolException("A part is too big. Build at most " + BuildTask.MAX_BLOCKS + " blocks at a time.");
            String shape = part.str("shape", "full");
            BlockPos.betweenClosedStream(box).forEach(p -> {
                boolean wall = p.getX() == box.minX() || p.getX() == box.maxX() || p.getZ() == box.minZ() || p.getZ() == box.maxZ();
                if (shape.equals("full") || wall || shape.equals("shell") && (p.getY() == box.minY() || p.getY() == box.maxY())) plan.put(p.immutable(), wanted);
            });
            if (plan.size() > 10 * BuildTask.MAX_BLOCKS) throw new ToolException("This is too big. Build at most " + BuildTask.MAX_BLOCKS + " blocks at a time.");
        }
        return plan;
    }

    private static Ids.Matcher<BlockState> placed(Wanted w) throws ToolException {
        if (w.needsClickOnceThere()) throw new ToolException("Things like delay, mode and open can't be chosen while placing. Leave them out, then click the block with interact_block until get_block shows the right value. The build tool does this by itself.");
        return w.first().matcher();
    }

    static void register(ToolRegistry tools) {
        tools.add(new Tool("follow", "Follow",
                "Stay near an entity, such as a player or an animal, for some time." + TaskTools.TASK_NOTE,
                entity(Schema.object())
                        .prop("distance", Schema.integer("How close to stay, in blocks.").range(1, 16).defaults(3))
                        .prop("seconds", Schema.integer("How long to follow.").range(1, 600).defaults(60)),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> {
            Entity e = entity(mc, args);
            return new FollowTask(ctx.mod(), name(e), e, args.integer("distance", 3), args.integer("seconds", 60));
        })));

        tools.add(new Tool("look_at", "Look at", "Turn the player's head towards a position or an entity.",
                entity(coordinates(Schema.object(), "The exact point. Add 0.5 to look at the middle of a block.")),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> {
            Vec3 point = point(args);
            Entity e = point == null ? entity(mc, args) : null;
            return new LookTask(ctx.mod(), e != null ? name(e) : point.x + ", " + point.y + ", " + point.z, e, point);
        })));

        tools.add(new Tool("place_block", "Place block",
                "Place a block from the inventory at an empty position. Goes there if needed. The new block must touch an existing one." + TaskTools.TASK_NOTE,
                SeeTools.position(Schema.object().require("item", Schema.string("Block item ID.").length(1, 200)))
                        .prop("against", Schema.string("Which neighbour to click, seen from the new block. down puts a torch on the floor, north puts it on a wall to the north. Logs, slabs, stairs and ladders depend on it too.").oneOf(SIDES))
                        .prop("properties", Schema.string("How the block must come out, such as facing=north,half=top. Finds the place to stand and the spot to click for it. get_block shows the properties of a kind of block.").length(1, 200))
                        .prop("sneak", Schema.bool("Sneak while placing. Default: only next to blocks that a click would open.")),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> {
            SeeTools.requireLoaded(mc.level, args.pos());
            Item item = Ids.item(args.str("item"));
            return new PlaceTask(ctx.mod(), mc, item, args.pos(), side(args, "against"), args.has("sneak") ? args.bool("sneak", false) : null,
                    args.has("properties") ? placed(Wanted.parse(Block.byItem(item), args.str("properties"))) : null, TaskTools.options(args, false));
        })));

        tools.add(new Tool("break_block", "Break block",
                "Break the block at one position with the best tool, and pick up what it drops. To gather a number of blocks of a kind, use mine." + TaskTools.TASK_NOTE,
                TaskTools.digging(SeeTools.position(Schema.object()), false),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> {
            SeeTools.requireLoaded(mc.level, args.pos());
            return new BreakTask(ctx.mod(), mc, args.pos(), TaskTools.options(args, false));
        })));

        tools.add(new Tool("build", "Build",
                "Build something out of many blocks, with the items in the inventory. Give it as boxes: walls, floors, single blocks. Later parts replace earlier ones where they overlap, and air leaves holes such as doorways. "
                        + "Places every block the right way round, from the bottom up. Says what is missing before it starts. Set allow_pillar for anything higher than the player reaches; it takes the climbing blocks away again." + TaskTools.TASK_NOTE,
                TaskTools.digging(Schema.object()
                        .require("parts", Schema.array(Schema.object()
                                .require("block", Schema.string("Block ID, with properties where they matter, such as oak_stairs[facing=north] or oak_door[facing=south]. air for a hole.").length(1, 200))
                                .require("from", Schema.array(Schema.integer("").range(-30_000_000, 30_000_000), "One corner, or the only block: [x, y, z].").items(3, 3))
                                .prop("to", Schema.array(Schema.integer("").range(-30_000_000, 30_000_000), "The opposite corner, included.").items(3, 3))
                                .prop("shape", Schema.string("walls leaves out floor, ceiling and inside. shell leaves out only the inside.").oneOf("full", "walls", "shell").defaults("full")), "The boxes.").items(1, 200))
                        .prop("replace", Schema.bool("Also break blocks that are in the way, and what is where air should be.").defaults(false))
                        .prop("partial", Schema.bool("Start even if material is missing, and build as much as possible.").defaults(false)), false),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> new BuildTask(ctx.mod(), mc, "a plan", plan(args.objects("parts")), args.bool("replace", false), args.bool("partial", false), TaskTools.options(args, false)))));

        tools.add(new Tool("use_item", "Use item",
                "Right-click with an item in the hand, where the player looks: throw an ender pearl, cast or reel in a fishing rod, use a bucket on water, draw a bow. Give a position to look there first; this turns but doesn't walk. "
                        + "To click a certain block or entity, use interact_block or interact_entity.",
                coordinates(Schema.object().prop("item", Schema.string("Item ID. Leave out for the held one.").length(1, 200))
                        .prop("hold_seconds", Schema.number("How long to hold the button, such as 1.1 for a full bow shot. 0 is a click.").range(0, 30).defaults(0)), "Where to look first."),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> new UseItemTask(ctx.mod(), mc, item(args), point(args), args.number("hold_seconds", 0)))));

        tools.add(new Tool("interact_block", "Interact with block",
                "Go to a block and right-click it: open a chest or machine, pull a lever, open a door, till soil, plant seeds, fill a bucket from a cauldron. Tells whether a screen opened; read_screen shows it." + TaskTools.TASK_NOTE,
                SeeTools.position(Schema.object())
                        .prop("item", Schema.string("Item ID to hold while clicking. Leave out to use an empty hand if possible.").length(1, 200))
                        .prop("face", Schema.string("Which side of the block to click. Leave out for any.").oneOf(SIDES))
                        .prop("sneak", Schema.bool("Sneak while clicking.").defaults(false)),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> {
            SeeTools.requireLoaded(mc.level, args.pos());
            return InteractTask.block(ctx.mod(), mc, args.pos(), side(args, "face"), item(args), args.bool("sneak", false));
        })));

        tools.add(new Tool("interact_entity", "Interact with entity",
                "Go to an entity and right-click it: trade with a villager, feed or shear an animal, get into a boat, mount a horse." + TaskTools.TASK_NOTE,
                entity(Schema.object())
                        .prop("item", Schema.string("Item ID to hold while clicking. Leave out to use an empty hand if possible.").length(1, 200))
                        .prop("sneak", Schema.bool("Sneak while clicking.").defaults(false)),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> InteractTask.entity(ctx.mod(), mc, entity(mc, args), item(args), args.bool("sneak", false)))));

        tools.add(new Tool("attack", "Attack",
                "Fight with the best weapon until the target is dead. Give entity_id for one certain entity, or types, or hostile for any monster. Never picks players, tamed animals or named mobs by itself: those need their entity_id, so ask the user first. "
                        + "Drops are not picked up: use collect_items after it." + TaskTools.TASK_NOTE,
                Schema.object()
                        .prop("entity_id", Schema.integer("The numeric id from get_entities.").range(Integer.MIN_VALUE, Integer.MAX_VALUE))
                        .prop("types", Schema.array(Schema.string("Entity type ID or #tag.").length(1, 200), "Kinds to attack, nearest first.").items(1, 20))
                        .prop("hostile", Schema.bool("Attack any monster.").defaults(false))
                        .prop("count", Schema.integer("How many to kill.").range(1, 64).defaults(1))
                        .prop("radius", Schema.integer("How far to look for targets, in blocks.").range(1, 64).defaults(24))
                        .prop("min_health", Schema.number("Stop when the player has this much health or less. 20 is full.").range(0, 20).defaults(6)),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> attack(mc, args, ctx))));

        tools.add(new Tool("equip", "Equip",
                "Put an item from the inventory in a hand or armor slot.",
                Schema.object()
                        .require("item", Schema.string("Item ID.").length(1, 200))
                        .prop("slot", Schema.string("Where to put it. auto wears armor and holds everything else.").oneOf("auto", "mainhand", "offhand", "head", "chest", "legs", "feet").defaults("auto")),
                Access.ACT, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> equip(mc, args, ctx)))));

        tools.add(new Tool("drop_item", "Drop item", "Throw items from the inventory on the ground in front of the player.",
                Schema.object()
                        .require("item", Schema.string("Item ID.").length(1, 200))
                        .prop("count", Schema.integer("How many.").range(1, 2304).defaults(1)),
                Access.ACT, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> drop(mc, args, ctx)))));

        tools.add(new Tool("eat", "Eat",
                "Eat. Without an item: eats safe food from the inventory until the player is full. With an item: eats one of it, also risky or valuable food." + TaskTools.TASK_NOTE,
                Schema.object().prop("item", Schema.string("Item ID.").length(1, 200)),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> new EatTask(ctx.mod(), mc, item(args)))));

        tools.add(new Tool("craft", "Craft",
                "Craft an item from what is in the inventory. Uses a crafting table within 16 blocks if the recipe needs one. Makes only this item: craft ingredients such as planks and sticks first. If something is missing, the error lists it." + TaskTools.TASK_NOTE,
                station(Schema.object()
                        .require("item", Schema.string("Item ID of the result.").length(1, 200))
                        .prop("count", Schema.integer("How many to end up with. Rounded up to whole crafts.").range(1, 2304).defaults(1))
                        .prop("recipe_id", Schema.string("One certain recipe from find_recipes. Leave out to pick one that can be made.").length(1, 200)), "crafting table"),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> CraftTask.create(ctx.mod(), mc, Ids.item(args.str("item")), args.integer("count", 1), args.str("recipe_id", null), station(mc, args)))));

        tools.add(new Tool("smelt", "Smelt",
                "Smelt, blast or cook items in a furnace, blast furnace or smoker within 16 blocks: puts them in, adds fuel, waits and takes the results. A furnace needs 10 seconds per item." + TaskTools.TASK_NOTE,
                station(Schema.object()
                        .require("item", Schema.string("Item ID of what goes in, such as minecraft:raw_iron.").length(1, 200))
                        .prop("count", Schema.integer("How many to smelt.").range(1, 2304).defaults(1))
                        .prop("fuel", Schema.string("Item ID to burn. Leave out to use coal, charcoal, dried kelp blocks, planks, logs or sticks.").length(1, 200))
                        .prop("wait", Schema.bool("Stay until everything is done. If false, load the furnace once and leave, and take the results out later.").defaults(true)), "furnace"),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> SmeltTask.create(ctx.mod(), mc, Ids.item(args.str("item")), args.integer("count", 1),
                args.has("fuel") ? Ids.item(args.str("fuel")) : null, args.bool("wait", true), station(mc, args)))));

        tools.add(new Tool("sleep", "Sleep",
                "Go to a bed nearby and sleep until morning. Works at night or in a thunderstorm, with no monsters close. Also sets the spawn point." + TaskTools.TASK_NOTE,
                station(Schema.object().prop("radius", Schema.integer("How far to look for a bed, in blocks.").range(1, 64).defaults(32)), "bed"),
                Access.ACT, (args, ctx) -> TaskTools.run(ctx, mc -> new SleepTask(ctx.mod(), mc, station(mc, args), args.integer("radius", 32)))));
    }

    // ---- arguments ----

    private static Schema entity(Schema s) {
        return s.prop("entity_id", Schema.integer("The numeric id from get_entities.").range(Integer.MIN_VALUE, Integer.MAX_VALUE))
                .prop("type", Schema.string("Entity type ID or #tag, to take the nearest one instead.").length(1, 200))
                .prop("player", Schema.string("Name of a player, instead.").length(1, 40));
    }

    private static Schema coordinates(Schema s, String what) {
        return s.prop("x", Schema.number(what).range(-30_000_000, 30_000_000)).prop("y", Schema.number("See x.").range(-2048, 2048)).prop("z", Schema.number("See x.").range(-30_000_000, 30_000_000));
    }

    private static Schema station(Schema s, String what) {
        return s.prop("x", Schema.integer("Position of a certain " + what + ". Leave out x, y and z to use the nearest.").range(-30_000_000, 30_000_000))
                .prop("y", Schema.integer("See x.").range(-2048, 2048)).prop("z", Schema.integer("See x.").range(-30_000_000, 30_000_000));
    }

    private static BlockPos station(Minecraft mc, Args args) throws ToolException {
        if (!args.hasPos()) {
            if (args.has("x") || args.has("y") || args.has("z")) throw new ToolException("Give all of x, y and z, or none.");
            return null;
        }
        SeeTools.requireLoaded(mc.level, args.pos());
        return args.pos();
    }

    private static Vec3 point(Args args) throws ToolException {
        if (args.hasPos()) return new Vec3(args.number("x"), args.number("y"), args.number("z"));
        if (args.has("x") || args.has("y") || args.has("z")) throw new ToolException("Give all of x, y and z, or none.");
        return null;
    }

    private static Item item(Args args) throws ToolException { return args.has("item") ? Ids.item(args.str("item")) : null; }

    private static Direction side(Args args, String key) { return args.has(key) ? Direction.byName(args.str(key)) : null; }

    static String name(Entity e) { return Describe.id(e) + " " + e.getId(); }

    private static Entity entity(Minecraft mc, Args args) throws ToolException {
        if (args.has("entity_id")) {
            Entity e = mc.level.getEntity(args.integer("entity_id"));
            if (e == null || e == mc.player) throw new ToolException("There is no entity with id " + args.integer("entity_id") + " nearby. IDs change when entities unload. Call get_entities again.");
            return e;
        }
        Predicate<Entity> match;
        if (args.has("player")) match = e -> e instanceof Player p && p.getGameProfile().getName().equalsIgnoreCase(args.str("player"));
        else if (args.has("type")) match = Ids.entities(List.of(args.str("type")));
        else throw new ToolException("Say which one: entity_id, type or player.");
        Entity best = null;
        for (Entity e : mc.level.entitiesForRendering())
            if (e != mc.player && e.isAlive() && match.test(e) && (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player))) best = e;
        if (best == null) throw new ToolException("There is no " + (args.has("player") ? "player '" + args.str("player") + "'" : args.str("type")) + " in sight. get_entities lists what is nearby.");
        return best;
    }

    private static AttackTask attack(Minecraft mc, Args args, ToolContext ctx) throws ToolException {
        int count = args.integer("count", 1), radius = args.integer("radius", 24);
        float min = (float) args.number("min_health", 6);
        if (args.has("entity_id")) {
            Entity e = entity(mc, args);
            if (!e.isAttackable() || !e.isAlive()) throw new ToolException(name(e) + " can't be attacked.");
            return new AttackTask(ctx.mod(), name(e), e, x -> true, 1, radius, min);
        }
        if (args.has("types")) {
            Ids.Matcher<Entity> m = Ids.entities(args.strings("types"));
            return new AttackTask(ctx.mod(), m.label(), null, m, count, radius, min);
        }
        if (!args.bool("hostile", false)) throw new ToolException("Say what to attack: entity_id, types or hostile.");
        return new AttackTask(ctx.mod(), "monsters", null, e -> e instanceof LivingEntity && Describe.isCategory(e, "hostile"), count, radius, min);
    }

    // ---- inventory ----

    /** The slot number in the player's own menu for an inventory index. */
    private static int menuSlot(int index) { return index < Inventory.getSelectionSize() ? 36 + index : index; }

    private static JsonObject equip(Minecraft mc, Args args, ToolContext ctx) throws ToolException {
        ctx.mod().playerControl().requireIdle();
        Item item = Ids.item(args.str("item"));
        var p = mc.player;
        int from = Items.find(p.getInventory(), s -> s.is(item));
        String slot = args.str("slot", "auto");
        if (from < 0) {
            for (EquipmentSlot e : EquipmentSlot.values()) if (p.getItemBySlot(e).is(item)) return Json.obj("equipped", Describe.id(item), "slot", e.getName(), "note", "It was already there.");
            throw new ToolException("You don't carry " + Describe.id(item) + ".");
        }
        EquipmentSlot target;
        ItemStack stack = p.getInventory().getItem(from);
        if (slot.equals("auto")) {
            target = p.getEquipmentSlotForItem(stack);
            if (target != EquipmentSlot.OFFHAND && !target.isArmor()) target = EquipmentSlot.MAINHAND;
        } else target = EquipmentSlot.byName(slot);
        if (target == EquipmentSlot.MAINHAND) Items.hold(mc, from);
        else {
            Items.requireNoContainer(mc);
            int id = p.inventoryMenu.containerId, source = menuSlot(from);
            if (target == EquipmentSlot.OFFHAND) mc.gameMode.handleInventoryMouseClick(id, source, Inventory.SLOT_OFFHAND, ClickType.SWAP, p);
            else {
                int armor = 8 - target.getIndex();
                if (!p.inventoryMenu.getSlot(armor).mayPlace(stack)) throw new ToolException(Describe.id(item) + " can't be worn on the " + target.getName() + ".");
                if (!p.getItemBySlot(target).isEmpty() && !p.inventoryMenu.getSlot(armor).mayPickup(p)) throw new ToolException("What is worn there can't be taken off.");
                mc.gameMode.handleInventoryMouseClick(id, source, 0, ClickType.PICKUP, p);
                mc.gameMode.handleInventoryMouseClick(id, armor, 0, ClickType.PICKUP, p);
                // Puts down what was worn before, or the rest of the stack.
                if (!p.inventoryMenu.getCarried().isEmpty()) mc.gameMode.handleInventoryMouseClick(id, source, 0, ClickType.PICKUP, p);
            }
        }
        if (!p.getItemBySlot(target).is(item)) throw new ToolException(Describe.id(item) + " could not be put in the slot " + target.getName() + ".");
        return Json.obj("equipped", Describe.id(item), "slot", target.getName());
    }

    private static JsonObject drop(Minecraft mc, Args args, ToolContext ctx) throws ToolException {
        ctx.mod().playerControl().requireIdle();
        Item item = Ids.item(args.str("item"));
        Inventory inv = mc.player.getInventory();
        int count = args.integer("count", 1), have = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) if (inv.getItem(i).is(item)) have += inv.getItem(i).getCount();
        if (have == 0) throw new ToolException("You don't carry " + Describe.id(item) + ".");
        Items.requireNoContainer(mc);
        int left = Math.min(count, have);
        for (int i = Inventory.INVENTORY_SIZE - 1; i >= 0 && left > 0; i--) {
            ItemStack s = inv.getItem(i);
            if (!s.is(item)) continue;
            int n = s.getCount();
            if (n <= left) {
                mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, menuSlot(i), 1, ClickType.THROW, mc.player);
                left -= n;
            } else for (; left > 0; left--) mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, menuSlot(i), 0, ClickType.THROW, mc.player);
        }
        return Json.obj("dropped", Math.min(count, have), "item", Describe.id(item), "left", have - Math.min(count, have));
    }
}
