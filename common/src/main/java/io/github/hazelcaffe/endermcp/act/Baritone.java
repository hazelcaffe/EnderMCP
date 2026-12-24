package io.github.hazelcaffe.endermcp.act;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Baritone's API, called by reflection. EnderMCP neither contains nor compiles against it, because it is LGPL and because
 * this way one jar fits many of its versions. Only its "api" build keeps these names.
 */
public final class Baritone {
    private static final String API = "baritone.api.";

    private final Object baritone;
    private final Object pathing;
    private final Object control;
    private final Object settings;
    private final Map<String, Object> before = new LinkedHashMap<>();

    public Baritone() throws ReflectiveOperationException {
        baritone = get(get(null, "BaritoneAPI", "getProvider"), "IBaritoneProvider", "getPrimaryBaritone");
        pathing = get(baritone, "IBaritone", "getPathingBehavior");
        control = get(baritone, "IBaritone", "getPathingControlManager");
        settings = get(null, "BaritoneAPI", "getSettings");
    }

    /** Whether the "api" build is installed. */
    public static boolean isUsable() {
        try {
            Class.forName(API + "BaritoneAPI", false, Baritone.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** Runs one of Baritone's chat commands, without its prefix. Returns false if there is no such command. */
    public boolean execute(String command) throws ReflectiveOperationException {
        Object manager = get(baritone, "IBaritone", "getCommandManager");
        return (boolean) Class.forName(API + "command.manager.ICommandManager").getMethod("execute", String.class).invoke(manager, command);
    }

    /**
     * Whether Baritone can tell what blocks drop. Some can't: on Fabric, Fabric API can get in the way of the loot tables
     * Baritone loads for itself. It then counts only the blocks themselves, so a number of ores is never reached.
     */
    public boolean knowsDrops() throws ReflectiveOperationException {
        Class<?> type = Class.forName(API + "utils.BlockOptionalMeta");
        Object stone = type.getConstructor(String.class).newInstance("stone");
        return (boolean) type.getMethod("matches", ItemStack.class).invoke(stone, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
    }

    /** Walks to a goal. */
    public void walk(Object goal) throws ReflectiveOperationException {
        call(process("getCustomGoalProcess"), "process.ICustomGoalProcess", "setGoalAndPath", goal);
    }

    public static Object goal(String type, Object... arguments) throws ReflectiveOperationException {
        for (Constructor<?> c : Class.forName(API + "pathing.goals." + type).getConstructors())
            if (c.getParameterCount() == arguments.length) return c.newInstance(arguments);
        throw new NoSuchMethodException(type);
    }

    /** Whether Baritone is doing something, be it only thinking. */
    public boolean isBusy() throws ReflectiveOperationException {
        return (boolean) get(pathing, "behavior.IPathingBehavior", "isPathing") || activeProcess() != null;
    }

    /** What is in control, such as "Mine 32 iron_ore", or null. */
    public String activeProcess() throws ReflectiveOperationException {
        Object p = ((Optional<?>) get(control, "pathing.calc.IPathingControlManager", "mostRecentInControl")).orElse(null);
        return p != null && (boolean) get(p, "process.IBaritoneProcess", "isActive") ? (String) get(p, "process.IBaritoneProcess", "displayName") : null;
    }

    /** Building stops by itself when blocks are missing. It would wait for ever then. */
    public boolean isBuildPaused() throws ReflectiveOperationException {
        Object builder = process("getBuilderProcess");
        return (boolean) get(builder, "process.IBaritoneProcess", "isActive") && (boolean) get(builder, "process.IBuilderProcess", "isPaused");
    }

    /** Where it is going, in Baritone's words, or null. */
    public String goalText() throws ReflectiveOperationException {
        Object goal = get(pathing, "behavior.IPathingBehavior", "getGoal");
        if (goal == null) return null;
        // A goal made of many blocks lists them all, which tells nobody anything.
        String text = goal.toString();
        return text.length() > 150 ? text.substring(0, 100) + "... and more" : text;
    }

    /** Seconds to the goal, or null if unknown. */
    public Integer eta() throws ReflectiveOperationException {
        Object ticks = ((Optional<?>) get(pathing, "behavior.IPathingBehavior", "estimatedTicksToGoal")).orElse(null);
        return ticks instanceof Double d && d > 0 && d < 1e7 ? (int) (d / 20) : null;
    }

    /** Stops whatever it is doing and gives the player their settings back. */
    public void stop() {
        try {
            get(pathing, "behavior.IPathingBehavior", "cancelEverything");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            EnderMcp.LOG.error("Baritone could not be stopped", e);
        }
        for (var e : before.entrySet()) {
            try {
                setting(e.getKey()).set(e.getValue());
            } catch (ReflectiveOperationException ex) {
                EnderMcp.LOG.error("The Baritone setting {} could not be restored", e.getKey(), ex);
            }
        }
        before.clear();
    }

    /** One setting, in memory only. Changes don't reach Baritone's file. */
    public final class Setting {
        private final String name;
        private final Object holder;
        private final java.lang.reflect.Field value;

        private Setting(String name) throws ReflectiveOperationException {
            this.name = name;
            holder = settings.getClass().getField(name).get(settings);
            value = holder.getClass().getField("value");
        }

        public Object get() throws ReflectiveOperationException { return value.get(holder); }

        /** Changes it until {@link #stop}. */
        public void change(Object to) throws ReflectiveOperationException {
            before.putIfAbsent(name, get());
            set(to);
        }

        private void set(Object to) throws ReflectiveOperationException { value.set(holder, to); }
    }

    /** @throws NoSuchFieldException if this version of Baritone has no such setting */
    public Setting setting(String name) throws ReflectiveOperationException { return new Setting(name); }

    /** Also sends everything Baritone says to a listener, until {@link #stop}. */
    @SuppressWarnings("unchecked")
    public <T> void listen(Consumer<T> listener) throws ReflectiveOperationException {
        Setting logger = setting("logger");
        Consumer<T> chat = (Consumer<T>) logger.get();
        logger.change(chat.andThen(listener));
    }

    private Object process(String getter) throws ReflectiveOperationException { return get(baritone, "IBaritone", getter); }

    private static Object get(Object on, String type, String method) throws ReflectiveOperationException {
        return Class.forName(API + type).getMethod(method).invoke(on);
    }

    private static void call(Object on, String type, String method, Object argument) throws ReflectiveOperationException {
        for (Method m : Class.forName(API + type).getMethods())
            if (m.getName().equals(method) && m.getParameterCount() == 1) {
                m.invoke(on, argument);
                return;
            }
        throw new NoSuchMethodException(type + "." + method);
    }
}
