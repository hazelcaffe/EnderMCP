package io.github.hazelcaffe.endermcp.safety;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** The multiplayer servers on which the player has said AI control may run. */
public final class ServerAllowlist {
    private static final int DEFAULT_PORT = 25565;
    private final Set<String> servers;

    public ServerAllowlist(Collection<String> entries) {
        servers = entries.stream().filter(e -> e != null && !e.isBlank()).map(ServerAllowlist::normalize)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Exact match on host and port. No wildcards, and subdomains don't count. */
    public boolean allows(String address) {
        return address != null && !address.isBlank() && servers.contains(normalize(address));
    }

    static String normalize(String address) {
        String a = address.strip().toLowerCase(Locale.ROOT);
        String host = a;
        int port = DEFAULT_PORT;
        int colon = a.lastIndexOf(':');
        boolean bareIpv6 = colon >= 0 && a.indexOf(':') != colon && !a.startsWith("[");
        if (colon >= 0 && !bareIpv6 && !a.endsWith("]")) {
            host = a.substring(0, colon);
            try {
                port = Integer.parseInt(a.substring(colon + 1));
            } catch (NumberFormatException e) {
                return "invalid:" + a;
            }
        }
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host + "|" + port;
    }
}
