import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.List;

/**
 * Lets the tests act as the person at the keyboard since Minecraft 26.3. Its window library SDL drops the input of windows without
 * focus, and a window on the hidden desktop never has it. So this puts events into SDL's own queue, the same ones that SDL makes from
 * real keys and clicks, and Minecraft and the mod handle them as always. Only the tests load it, with -javaagent.
 */
public final class SdlInput {
    private static Class<?> events, video;

    public static void premain(String file, Instrumentation inst) {
        Path input = Path.of(file);
        Thread t = new Thread(() -> run(input, inst), "test input");
        t.setDaemon(true);
        t.start();
    }

    private static void run(Path input, Instrumentation inst) {
        while (true) {
            try {
                Thread.sleep(20);
                if (!Files.exists(input)) continue;
                List<String> lines = Files.readAllLines(input);
                if (events == null) for (Class<?> c : inst.getAllLoadedClasses()) if (c.getName().equals("org.lwjgl.sdl.SDLEvents")) events = c;
                if (events == null) continue;
                video = Class.forName("org.lwjgl.sdl.SDLVideo", true, events.getClassLoader());
                for (String line : lines) {
                    String[] w = line.split(" ");
                    if (w[0].equals("wait")) Thread.sleep(Long.parseLong(w[1]));
                    else push(w);
                }
                Files.delete(input);
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                System.err.println("[test input] " + e);
                e.printStackTrace();
                try { Files.deleteIfExists(input); } catch (java.io.IOException ignored) {}
            }
        }
    }

    /** key scancode keycode down | move x y | button x y down */
    private static void push(String[] w) throws Exception {
        Class<?> type = Class.forName("org.lwjgl.sdl.SDL_Event", true, events.getClassLoader());
        Object event = type.getMethod("calloc").invoke(null);
        try {
            boolean down = w[w.length - 1].equals("1");
            switch (w[0]) {
                case "key" -> {
                    set(event, "type", down ? 0x300 : 0x301);
                    Object key = type.getMethod("key").invoke(event);
                    set(key, "windowID", window());
                    set(key, "scancode", Integer.parseInt(w[1]));
                    set(key, "key", Integer.parseInt(w[2]));
                    set(key, "down", down);
                }
                case "move" -> {
                    set(event, "type", 0x400);
                    Object motion = type.getMethod("motion").invoke(event);
                    set(motion, "windowID", window());
                    set(motion, "x", Float.parseFloat(w[1]));
                    set(motion, "y", Float.parseFloat(w[2]));
                }
                case "button" -> {
                    set(event, "type", down ? 0x401 : 0x402);
                    Object button = type.getMethod("button").invoke(event);
                    set(button, "windowID", window());
                    set(button, "button", (byte) 1);
                    set(button, "down", down);
                    set(button, "clicks", (byte) 1);
                    set(button, "x", Float.parseFloat(w[1]));
                    set(button, "y", Float.parseFloat(w[2]));
                }
                default -> throw new IllegalArgumentException(w[0]);
            }
            if (!(boolean) events.getMethod("SDL_PushEvent", type).invoke(null, event)) throw new IllegalStateException("SDL took no event");
        } finally {
            type.getMethod("free").invoke(event);
        }
    }

    /** The game's window. SDL can have hidden ones too. */
    private static int window() throws Exception {
        for (int id = 1; id < 100; id++) {
            long handle = (long) video.getMethod("SDL_GetWindowFromID", int.class).invoke(null, id);
            if (handle != 0 && ((long) video.getMethod("SDL_GetWindowFlags", long.class).invoke(null, handle) & 8) == 0) return id;
        }
        throw new IllegalStateException("no window");
    }

    private static void set(Object struct, String name, Object value) throws Exception {
        for (Method m : struct.getClass().getMethods())
            if (m.getName().equals(name) && m.getParameterCount() == 1 && !m.getParameterTypes()[0].getName().startsWith("java")) {
                m.invoke(struct, value);
                return;
            }
        throw new NoSuchMethodException(struct.getClass() + "." + name);
    }
}
