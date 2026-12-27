package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which DNS servers blocked apps are given. Allowed apps bypass the VPN and always use the
 * network's own. IPv4 only, because the tunnel relays DNS over IPv4 only.
 */
public final class DnsSetting {

    public static final String PREF_MODE = "dns_mode";
    public static final String PREF_CUSTOM = "dns_custom";

    public static final String MODE_NETWORK = "network"; // default
    public static final String MODE_GOOGLE = "google";
    public static final String MODE_CUSTOM = "custom";

    static final String GOOGLE = "8.8.8.8";

    private DnsSetting() {}

    static List<String> servers(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(RulePolicy.PREFS, Context.MODE_PRIVATE);
        return choose(prefs.getString(PREF_MODE, MODE_NETWORK), prefs.getString(PREF_CUSTOM, null),
                new NetworkStateManager(context).getDnsServers());
    }

    /**
     * Never empty: without a DNS server Android would send blocked apps' lookups past the VPN.
     * A missing or invalid custom address counts as "network"; a network without a usable
     * server falls back to Google.
     */
    static List<String> choose(String mode, String custom, List<InetAddress> networkServers) {
        if (MODE_GOOGLE.equals(mode)) return Collections.singletonList(GOOGLE);
        if (MODE_CUSTOM.equals(mode)) {
            String address = normalize(custom);
            if (address != null) return Collections.singletonList(address);
        }
        List<String> servers = new ArrayList<>();
        for (InetAddress server : networkServers) {
            String address = server instanceof Inet4Address ? normalize(server.getHostAddress()) : null;
            if (address != null && !servers.contains(address)) servers.add(address);
        }
        return servers.isEmpty() ? Collections.singletonList(GOOGLE) : servers;
    }

    /** The trimmed address if it is an IPv4 address a DNS server can have, otherwise null. */
    public static String normalize(String input) {
        if (input == null) return null;
        String address = input.trim();
        String[] parts = address.split("\\.", -1);
        if (parts.length != 4) return null;
        int first = 0;
        for (int i = 0; i < 4; i++) {
            // No leading zeros: some parsers read them as octal
            if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return null;
            int value = Integer.parseInt(parts[i]);
            if (value > 255) return null;
            if (i == 0) first = value;
        }
        // "This network", loopback, multicast and reserved ranges
        if (first == 0 || first == 127 || first >= 224) return null;
        return address.equals(FirewallVpnService.TUNNEL_ADDRESS) ? null : address;
    }
}
