package io.github.hazelcaffe.endermcp.safety;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundSetCommandBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetCommandMinecartPacket;
import net.minecraft.network.protocol.game.ServerboundSetJigsawBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetStructureBlockPacket;

import java.util.Set;

/**
 * Marks the time during which the AI's clicks and key presses are being handled. While it is open, commands, chat,
 * command block edits and links are stopped at the point where they would leave the client.
 *
 * <p>Without this, the screen tools could get around the command approval: by clicking a link in a book that runs a
 * command, by using a mod's button, or by typing into a screen that isn't known to be a command box.
 */
public final class AiScope {
    /** What Axiom sends instead of /gamemode, /time, /gamerule and /tp when its editor opens or one uses its buttons. */
    private static final Set<String> LIKE_COMMANDS = Set.of("axiom:set_gamemode", "axiom:set_world_time", "axiom:set_world_property", "axiom:teleport");

    private static int depth;
    private static int heldTicks;
    private static String blocked;
    private static String blockedLate;

    private AiScope() {}

    public interface Action { void run() throws Exception; }

    /** Runs a click or key press for the AI. Returns what was blocked, or null. Client thread only. */
    public static String run(Action action) throws Exception {
        String outer = blocked;
        depth++;
        blocked = null;
        try {
            action.run();
            return blocked;
        } finally {
            depth--;
            // One action can happen inside another. The outer one has to hear about both.
            if (blocked == null) blocked = outer;
            if (depth == 0) blocked = null;
        }
    }

    /** Keeps the scope open for a few ticks, for key bindings that Minecraft or a mod handles on a later tick. */
    public static void hold(int ticks) {
        heldTicks = Math.max(heldTicks, ticks);
        blockedLate = null;
    }

    /** What was blocked on the ticks after a key press, or null. Asking clears it. */
    public static String takeBlockedLate() {
        String late = blockedLate;
        blockedLate = null;
        return late;
    }

    public static void tick() { if (heldTicks > 0) heldTicks--; }

    /** Whether an input that is being handled right now was made by the AI. Otherwise it is the player's own. */
    public static boolean isActing() { return depth > 0 && Minecraft.getInstance().isSameThread(); }

    /**
     * Whether something that happens right now could be caused by the AI's input. The chat screen is an exception while a
     * key is held, because the AI can't use it. So the player can still send messages and commands then.
     */
    public static boolean isOpen() {
        return isActing() || heldTicks > 0 && Minecraft.getInstance().isSameThread() && !(Minecraft.getInstance().screen instanceof ChatScreen);
    }

    private static boolean block(String what) {
        if (depth > 0) blocked = what;
        else blockedLate = what;
        EnderMcp.LOG.warn("Blocked during an AI click or key press: {}", what);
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
            case ServerboundCustomPayloadPacket p when LIKE_COMMANDS.contains(channel(p)) -> block("a change that normally takes a command (" + channel(p) + "). Ask the player to do it, or use run_command");
            default -> false;
        };
    }

    private static String channel(ServerboundCustomPayloadPacket p) { return p.payload().type().id().toString(); }

    public static boolean shouldBlockLink() {
        return isOpen() && block("opening a link or file outside the game. Give the link to the player instead");
    }

    private static String clip(String s) { return s.length() <= 80 ? s : s.substring(0, 77) + "..."; }
}
