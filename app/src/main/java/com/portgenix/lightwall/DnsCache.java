package com.portgenix.lightwall;

import android.os.Handler;
import android.os.Looper;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Async reverse-DNS resolver with an in-memory LRU-ish cache.
 *
 * Usage:
 *   DnsCache.getInstance().resolve("1.2.3.4", hostname -> {
 *       // runs on main thread
 *       textView.setText(hostname); // e.g. "example.com" or "1.2.3.4" if unresolvable
 *   });
 *
 * The cache prevents re-doing expensive InetAddress.getByName() calls
 * for the same IP while the user scrolls through logs.
 */
public class DnsCache {

    /** Callback delivered on the main thread. */
    public interface ResolveCallback {
        void onResolved(String hostname);
    }

    // Sentinel: lookup attempted but no hostname found
    private static final String UNRESOLVABLE = "";
    private static final int MAX_MATCHING_IPS = 500;

    private static volatile DnsCache instance;

    private final Map<String, String> cache = new ConcurrentHashMap<>();
    // IPs currently being looked up — prevents duplicate parallel lookups
    private final Map<String, Boolean> inFlight = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static DnsCache getInstance() {
        if (instance == null) {
            synchronized (DnsCache.class) {
                if (instance == null) {
                    instance = new DnsCache();
                }
            }
        }
        return instance;
    }

    private DnsCache() {}

    /**
     * Resolve an IP to a hostname asynchronously.
     *
     * - If already cached, the callback fires synchronously on the calling thread.
     * - Otherwise the lookup happens on a background thread and the callback fires
     *   on the main thread when done.
     *
     * @param ip       A bare IPv4 or IPv6 address (e.g. "142.250.80.46", "2404:6800::bc"),
     *                 also used as the cache key, so no port suffix
     * @param callback Receives the hostname (or the original IP if unresolvable)
     */
    public void resolve(String ip, ResolveCallback callback) {
        if (ip == null || ip.isEmpty()) {
            callback.onResolved(ip);
            return;
        }

        // Fast path: already cached
        String cached = cache.get(ip);
        if (cached != null) {
            callback.onResolved(cached.isEmpty() ? ip : cached);
            return;
        }

        if (!worthResolving(ip)) {
            cache.put(ip, UNRESOLVABLE);
            callback.onResolved(ip);
            return;
        }

        // Already in-flight — just skip so we don't pile up duplicate lookups.
        // The RecyclerView will rebind the cell on the next refresh / scroll.
        if (inFlight.containsKey(ip)) {
            callback.onResolved(ip); // show raw IP for now
            return;
        }

        inFlight.put(ip, true);

        executor.execute(() -> {
            String hostname = null;
            try {
                InetAddress addr = InetAddress.getByName(ip);
                String resolved = addr.getHostName(); // does reverse DNS
                if (resolved != null && !resolved.equals(ip)) {
                    hostname = resolved;
                }
            } catch (Exception ignored) {
                // unresolvable — leave as null
            }

            final String result = hostname;
            cache.put(ip, result != null ? result : UNRESOLVABLE);
            inFlight.remove(ip);

            // Deliver to caller on main thread
            final String display = result != null ? result : ip;
            mainHandler.post(() -> callback.onResolved(display));
        });

        // While the lookup is pending, show the raw IP
        callback.onResolved(ip);
    }

    /**
     * False for addresses that never have a public PTR record (multicast such as ff02::16,
     * link-local, loopback, unspecified) and for anything that is not an IP literal, so
     * getByName() below can never trigger a forward lookup.
     */
    static boolean worthResolving(String ip) {
        if (!ip.matches("[0-9a-fA-F:.]+")) return false;
        try {
            InetAddress addr = InetAddress.getByName(ip); // literal: parsed, not looked up
            return !(addr.isMulticastAddress() || addr.isLinkLocalAddress()
                    || addr.isLoopbackAddress() || addr.isAnyLocalAddress());
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * IPs whose cached hostname contains {@code query} (case-insensitive), so log searches
     * can match hostnames the DB doesn't store. Capped to stay under SQLite's variable limit.
     */
    public List<String> ipsMatching(String query) {
        List<String> ips = new ArrayList<>();
        if (query == null || query.isEmpty()) return ips;
        String lower = query.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> e : cache.entrySet()) {
            if (e.getValue().toLowerCase(Locale.ROOT).contains(lower)) {
                ips.add(e.getKey());
                if (ips.size() >= MAX_MATCHING_IPS) break;
            }
        }
        return ips;
    }

    /** Clear the cache (e.g. on network change). */
    public void clear() {
        cache.clear();
    }
}
