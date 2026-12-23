package io.github.hazelcaffle.mcmcp.act;

import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.path.PathOptions;
import net.minecraft.core.BlockPos;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Walks with Baritone, if the player has installed its "api" build and allows it in the config. Called by reflection, so
 * mc-mcp neither contains nor needs any of it.
 */
public final class BaritoneWalk {
    private final Object process;
    private final Object pathing;
    private final Object goal;
    private final Object settings;
    private final Map<String, Object> wanted = new LinkedHashMap<>();
    private final Map<String, Object> before = new LinkedHashMap<>();
    private boolean running;
    private int idle;

    private BaritoneWalk(BlockPos target, int x, int z, int range, PathOptions options) throws ReflectiveOperationException {
        Object baritone = get(get(null, "baritone.api.BaritoneAPI", "getProvider"), "baritone.api.IBaritoneProvider", "getPrimaryBaritone");
        process = get(baritone, "baritone.api.IBaritone", "getCustomGoalProcess");
        pathing = get(baritone, "baritone.api.IBaritone", "getPathingBehavior");
        settings = get(null, "baritone.api.BaritoneAPI", "getSettings");
        goal = target != null ? make("baritone.api.pathing.goals.GoalNear", target, range) : make("baritone.api.pathing.goals.GoalXZ", x, z);
        wanted.put("allowBreak", options.dig());
        wanted.put("allowPlace", options.pillar() > 0);
        wanted.put("allowParkourPlace", false);
        wanted.put("allowWaterBucketFall", false);
        wanted.put("maxFallHeightNoWater", options.maxFall());
    }

    /** Returns null if Baritone isn't there, isn't wanted or doesn't fit. A null target means any height at x, z. */
    public static BaritoneWalk create(McMcp mod, BlockPos target, int x, int z, int range, PathOptions options) {
        if (!mod.config().useBaritone) return null;
        try {
            return new BaritoneWalk(target, x, z, range, options);
        } catch (ClassNotFoundException e) {
            McMcp.LOG.warn("useBaritone is on, but Baritone's API was not found. Install its \"api\" build. Using the built-in pathfinder");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            McMcp.LOG.warn("This version of Baritone can't be used. Using the built-in pathfinder", e);
        }
        return null;
    }

    /** Starts or goes on. Returns false once Baritone has stopped, at the goal or not. */
    public boolean tick() {
        try {
            if (!running) {
                for (var e : wanted.entrySet()) before.put(e.getKey(), set(e.getKey(), e.getValue()));
                running = true;
                idle = 0;
                call(process, "baritone.api.process.ICustomGoalProcess", "setGoalAndPath", goal);
                return true;
            }
            boolean active = (boolean) get(process, "baritone.api.process.IBaritoneProcess", "isActive");
            idle = active ? 0 : idle + 1;
            if (idle < 3) return true;
            stop();
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            McMcp.LOG.warn("Baritone failed. Using the built-in pathfinder", e);
            stop();
            return false;
        }
    }

    /** Stops Baritone and gives the player their settings back. */
    public void stop() {
        if (!running) return;
        running = false;
        try {
            get(pathing, "baritone.api.behavior.IPathingBehavior", "cancelEverything");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            McMcp.LOG.error("Baritone could not be stopped", e);
        }
        for (var e : before.entrySet()) {
            try {
                set(e.getKey(), e.getValue());
            } catch (ReflectiveOperationException ex) {
                McMcp.LOG.error("The Baritone setting {} could not be restored", e.getKey(), ex);
            }
        }
        before.clear();
    }

    /** Changes a setting in memory only and returns what it was. */
    private Object set(String name, Object value) throws ReflectiveOperationException {
        Object setting = settings.getClass().getField(name).get(settings);
        var field = setting.getClass().getField("value");
        Object old = field.get(setting);
        field.set(setting, value);
        return old;
    }

    private static Object get(Object on, String type, String method) throws ReflectiveOperationException {
        return Class.forName(type).getMethod(method).invoke(on);
    }

    private static void call(Object on, String type, String method, Object argument) throws ReflectiveOperationException {
        for (Method m : Class.forName(type).getMethods())
            if (m.getName().equals(method) && m.getParameterCount() == 1) {
                m.invoke(on, argument);
                return;
            }
        throw new NoSuchMethodException(type + "." + method);
    }

    private static Object make(String type, Object... arguments) throws ReflectiveOperationException {
        for (Constructor<?> c : Class.forName(type).getConstructors())
            if (c.getParameterCount() == arguments.length) return c.newInstance(arguments);
        throw new NoSuchMethodException(type);
    }
}
