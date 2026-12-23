package io.github.hazelcaffle.mcmcp.safety;

import io.github.hazelcaffle.mcmcp.McMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundSetCommandBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetCommandMinecartPacket;
import net.minecraft.network.protocol.game.ServerboundSetJigsawBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetStructureBlockPacket;

/**
 * Marks the time during which the AI's clicks and key presses are being handled. While it is open, commands, chat,
 * command block edits and links are stopped at the point where they would leave the client.
 *
 * <p>Without this, the screen tools could get around the command approval: by clicking a link in a book that runs a
 * command, by using a mod's button, or by typing into a screen that isn't known to be a command box.
 */
public final class AiScope {
    private static int depth;
    private static int heldTicks;
    private static String blocked;

    private AiScope() {}

    public interface Action { void run() throws Exception; }

    /** Runs a click or key press for the AI. Returns what was blocked, or null. Client thread only. */
    public static String run(Action action) throws Exception {
        depth++;
        blocked = null;
        try {
            action.run();
            return blocked;
        } finally {
            depth--;
        }
    }

    /** Keeps the scope open for a few ticks, for key bindings that Minecraft or a mod handles on a later tick. */
    public static void hold(int ticks) { heldTicks = Math.max(heldTicks, ticks); }

    public static void tick() { if (heldTicks > 0) heldTicks--; }

    /** Whether the AI's input is being handled right now. */
    public static boolean isOpen() {
        return (depth > 0 || heldTicks > 0) && Minecraft.getInstance().isSameThread();
    }

    private static boolean block(String what) {
        blocked = what;
        McMcp.LOG.warn("Blocked during an AI click or key press: {}", what);
        return true;
    }

    /** Called for commands before anything else sees them, including other mods' client-side commands. */
    public static boolean shouldBlockCommand(String command) {
        return isOpen() && block("a command (/" + clip(command) + "). Use run_command instead");
    }

    /** Called for every packet, in case a mod sends a command packet directly. */
    public static boolean shouldBlockPacket(Packet<?> packet) {
        if (!isOpen()) return false;
        return switch (packet) {
            case ServerboundChatCommandPacket p -> shouldBlockCommand(p.command());
            case ServerboundChatCommandSignedPacket p -> shouldBlockCommand(p.command());
            case ServerboundChatPacket p -> block("a chat message. Use send_chat instead");
            case ServerboundSetCommandBlockPacket p -> block("a command block edit. Ask the player to do it");
            case ServerboundSetCommandMinecartPacket p -> block("a command block minecart edit. Ask the player to do it");
            case ServerboundSetStructureBlockPacket p -> block("a structure block edit. Ask the player to do it");
            case ServerboundSetJigsawBlockPacket p -> block("a jigsaw block edit. Ask the player to do it");
            default -> false;
        };
    }

    public static boolean shouldBlockLink() {
        return isOpen() && block("opening a link or file outside the game. Give the link to the player instead");
    }

    private static String clip(String s) { return s.length() <= 80 ? s : s.substring(0, 77) + "..."; }
}
