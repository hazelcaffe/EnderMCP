package io.github.hazelcaffe.endermcp.safety;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Answers one question, in one place: may the AI act right now? Checked before every action and on every task tick. */
public final class ControlGate {
    private volatile boolean paused;
    private ServerAllowlist servers = new ServerAllowlist(java.util.List.of());
    /** Where the current connection was actually opened to. ServerData keeps the old address after a server transfer. */
    private String connectedAddress;
    private ServerData connectedData;

    public void setServers(ServerAllowlist servers) { this.servers = servers; }

    /** Called when a connection to a multiplayer server starts, with the real target. */
    public void onConnecting(ServerAddress address, ServerData data) {
        connectedAddress = address.getHost().contains(":") ? "[" + address.getHost() + "]:" + address.getPort()
                : address.getHost() + ":" + address.getPort();
        connectedData = data;
    }

    public boolean isPaused() { return paused; }

    public void setPaused(boolean paused) { this.paused = paused; }

    /** Returns null if the AI may see this world, otherwise the reason. */
    public String worldProblem(Minecraft mc) {
        if (mc.level == null || mc.player == null)
            return "No world is open. Ask the player to open a world, then try again.";
        if (mc.hasSingleplayerServer()) return null;
        ServerData data = mc.getCurrentServer();
        String shown = data == null ? "this server" : "'" + data.ip + "'";
        boolean known = data != null && !data.isRealm() && data == connectedData && servers.allows(connectedAddress);
        if (known) return null;
        if (data != null && data == connectedData && connectedAddress != null) shown = "'" + connectedAddress + "'";
        return "AI control is off on multiplayer servers until the player allows " + shown
                + ". Only they can do that, by adding the address to multiplayerServers in config/" + EnderMcp.MOD_ID
                + "/config.json and rejoining. They should check the server's rules first.";
    }

    /** Returns null if the AI may act, otherwise the reason. */
    public String actionProblem(Minecraft mc) {
        if (paused) return "AI control is paused by the player. Only they can turn it back on, by pressing the resume key in the game. Ask them.";
        return worldProblem(mc);
    }
}
