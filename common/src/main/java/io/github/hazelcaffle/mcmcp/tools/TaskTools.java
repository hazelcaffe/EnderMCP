package io.github.hazelcaffle.mcmcp.tools;

import com.google.gson.JsonObject;
import io.github.hazelcaffle.mcmcp.game.Ids;
import io.github.hazelcaffle.mcmcp.game.Screens;
import io.github.hazelcaffle.mcmcp.mcp.Schema;
import io.github.hazelcaffle.mcmcp.mcp.ToolResult;
import io.github.hazelcaffle.mcmcp.path.Goal;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import io.github.hazelcaffle.mcmcp.task.CollectTask;
import io.github.hazelcaffle.mcmcp.task.GotoTask;
import io.github.hazelcaffle.mcmcp.task.MineTask;
import io.github.hazelcaffle.mcmcp.task.Task;
import io.github.hazelcaffle.mcmcp.task.TaskRecord;
import io.github.hazelcaffle.mcmcp.tool.Args;
import io.github.hazelcaffle.mcmcp.tool.Json;
import io.github.hazelcaffle.mcmcp.tool.Tool;
import io.github.hazelcaffle.mcmcp.tool.Tool.Access;
import io.github.hazelcaffle.mcmcp.tool.ToolContext;
import io.github.hazelcaffle.mcmcp.tool.ToolException;
import io.github.hazelcaffle.mcmcp.tool.ToolRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class TaskTools {
    /** How long a tool waits for its task before it answers with "running". */
    static final double FIRST_WAIT = 8;
    static final String TASK_NOTE = " Runs as a task: if it takes longer than a few seconds, you get status \"running\" and a task_id for task_status.";

    private TaskTools() {}

    static void registerActions(ToolRegistry tools) {
        tools.add(new Tool("goto", "Go to",
                "Walk to a position. Finds its own way around obstacles: jumps, swims, climbs ladders, opens doors, avoids lava and deadly drops. Leave out y to go to a column at any height." + TASK_NOTE,
                digging(Schema.object()
                        .require("x", Schema.integer("Block x.").range(-30_000_000, 30_000_000))
                        .prop("y", Schema.integer("Block y of the feet.").range(-2048, 2048))
                        .require("z", Schema.integer("Block z.").range(-30_000_000, 30_000_000))
                        .prop("range", Schema.integer("How close is close enough, in blocks. 0 means exactly there.").range(0, 64).defaults(1)), false),
                Access.ACT, (args, ctx) -> run(ctx, mc -> goTo(args, ctx))));

        tools.add(new Tool("mine", "Mine blocks",
                "Mine a number of blocks of the given kinds: finds the nearest ones, goes there, picks the best tool, breaks them and collects the drops. Works for ores, logs, dirt, crops and so on. "
                        + "Ends early with a reason if the inventory is full, no more are found, or the tools are too weak." + TASK_NOTE,
                digging(Schema.object()
                        .require("blocks", Schema.array(Schema.string("Block ID, #tag, or either with properties, as in find_blocks.").length(1, 200),
                                "Kinds to mine. Include variants, such as minecraft:iron_ore and minecraft:deepslate_iron_ore.").items(1, 20))
                        .prop("count", Schema.integer("How many blocks to break.").range(1, 2304).defaults(1))
                        .prop("radius", Schema.integer("How far from the start to look, in blocks.").range(1, 128).defaults(48)), true),
                Access.ACT, (args, ctx) -> run(ctx, mc -> new MineTask(ctx.mod(), mc, Ids.blocks(args.strings("blocks")), args.integer("count", 1), args.integer("radius", 48), options(args, true)))));

        tools.add(new Tool("collect_items", "Collect items",
                "Walk to dropped items nearby and pick them up." + TASK_NOTE,
                digging(Schema.object()
                        .prop("items", Schema.array(Schema.string("Item ID or #tag.").length(1, 200), "Only these items. Leave out for all.").items(1, 20))
                        .prop("radius", Schema.integer("How far to look, in blocks.").range(1, 64).defaults(16)), false),
                Access.ACT, (args, ctx) -> run(ctx, mc -> args.has("items")
                ? new CollectTask(ctx.mod(), mc, Ids.items(args.strings("items")).label(), Ids.items(args.strings("items")), args.integer("radius", 16), options(args, false))
                : new CollectTask(ctx.mod(), mc, "all items", s -> true, args.integer("radius", 16), options(args, false)))));
    }

    static void registerControl(ToolRegistry tools) {
        tools.add(new Tool("task_status", "Task status",
                "Check on a task, and wait for it. Returns as soon as it ends, or after wait_seconds. The final 'reason' says how it went.",
                Schema.object()
                        .prop("task_id", Schema.string("The task to check. Leave out for the latest one.").length(1, 20))
                        .prop("wait_seconds", Schema.number("How long to wait for the task to end.").range(0, 50).defaults(0)),
                Access.STOP, (args, ctx) -> {
            TaskRecord r = ctx.onClient(mc -> args.has("task_id") ? ctx.mod().playerControl().find(args.str("task_id")) : ctx.mod().playerControl().latest());
            return r == null ? ToolResult.json(Json.obj("status", "none", "reason", "No task has been started yet.")) : await(ctx, r, args.number("wait_seconds", 0));
        }));

        tools.add(new Tool("cancel_task", "Cancel task", "Stop the running task. The player lets go of all keys at once.",
                Schema.object().prop("task_id", Schema.string("The task to cancel. Leave out for the running one.").length(1, 20)),
                Access.STOP, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> {
            var control = ctx.mod().playerControl();
            TaskRecord r = args.has("task_id") ? control.find(args.str("task_id")) : control.current();
            if (r == null) throw new ToolException("No task is running.");
            if (r == control.current()) control.stop("cancelled");
            return control.describe(mc, r);
        }))));

        tools.add(new Tool("stop_everything", "Stop everything",
                "Stop at once: cancels the running task, lets go of all keys and withdraws an open command request. Use it if something goes wrong.",
                Schema.object(), Access.STOP, (args, ctx) -> ToolResult.json(ctx.onClient(mc -> {
            TaskRecord r = ctx.mod().playerControl().current();
            ctx.mod().playerControl().stop("stopped by stop_everything");
            ctx.mod().approvals().denyOpen();
            return Json.obj("stopped", true, "task", r == null ? null : ctx.mod().playerControl().describe(mc, r));
        }))));
    }

    private static Schema digging(Schema s, boolean digs) {
        return s.prop("allow_dig", Schema.bool("May dig through natural blocks such as stone and dirt to get there. Never breaks things that look built, and never next to water or lava.").defaults(digs))
                .prop("allow_pillar", Schema.bool("May climb by placing dirt or cobblestone from the inventory below the feet. The blocks stay there.").defaults(false));
    }

    static PathOptions options(Args args, boolean digByDefault) {
        return new PathOptions(args.bool("allow_dig", digByDefault), args.bool("allow_pillar", false) ? Integer.MAX_VALUE : 0, 3);
    }

    private static Task goTo(Args args, ToolContext ctx) {
        int range = args.integer("range", 1);
        if (!args.has("y")) return new GotoTask(ctx.mod(), "x=" + args.integer("x") + " z=" + args.integer("z"), Goal.column(args.integer("x"), args.integer("z"), range), options(args, false));
        BlockPos target = args.pos();
        return new GotoTask(ctx.mod(), target.toShortString(), Goal.near(target, range), options(args, false));
    }

    static ToolResult run(ToolContext ctx, ToolContext.GameWork<Task> make) throws ToolException {
        TaskRecord r = ctx.onClient(mc -> {
            ctx.mod().playerControl().requireIdle();
            Task task = make.run(mc);
            if (mc.screen != null && !task.usesScreen(mc.screen))
                throw new ToolException("The screen " + Screens.name(mc.screen) + " is open. Call close_screen first, unless the player is using it.");
            return ctx.mod().playerControl().start(mc, task);
        });
        return await(ctx, r, FIRST_WAIT);
    }

    private static ToolResult await(ToolContext ctx, TaskRecord r, double seconds) throws ToolException {
        try {
            r.ended().get((long) (seconds * 1000), TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException e) {
            // Still running.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolException("The request was interrupted. The task goes on. Check it with task_status.");
        }
        JsonObject o = ctx.mod().clientThread().call(ToolContext.DEFAULT_TIMEOUT_MS, () -> ctx.mod().playerControl().describe(Minecraft.getInstance(), r));
        return ToolResult.json(o);
    }
}
