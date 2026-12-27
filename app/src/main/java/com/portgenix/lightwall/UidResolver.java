package com.portgenix.lightwall;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UidResolver - Identifies which app owns a network connection
 *
 * Uses ConnectivityManager.getConnectionOwnerUid() on Android 10+ (API 29+)
 * This is the ONLY reliable way to identify app UIDs without root access on modern Android.
 * Only the active VPN app may call it, and only while the socket still exists, so callers
 * resolve before resetting a blocked connection.
 */
public class UidResolver {
    private static final String TAG = "UidResolver";

    // Cache UIDs to reduce ConnectivityManager queries (a binder call each)
    private static final long UID_CACHE_TIMEOUT_MS = 30000; // 30 seconds
    private static final int MAX_CACHE_SIZE = 1024;
    private final Map<ConnectionKey, CachedUid> uidCache = new ConcurrentHashMap<>();

    private final ConnectivityManager connectivityManager;

    public UidResolver(Context context) {
        this.connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.w(TAG, "UID resolution not available on Android < 10 (API < 29)");
        }
    }

    /**
     * Get the UID of the app that owns a TCP/UDP connection.
     * @return UID or Process.INVALID_UID if unknown
     */
    public int getUid(int protocol, InetAddress sourceAddr, int sourcePort,
                      InetAddress destAddr, int destPort) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || connectivityManager == null
                || sourceAddr == null || destAddr == null) {
            return Process.INVALID_UID;
        }
        if (protocol != BlockedPacket.PROTO_TCP && protocol != BlockedPacket.PROTO_UDP) {
            return Process.INVALID_UID;
        }

        ConnectionKey key = new ConnectionKey(protocol, sourceAddr, sourcePort, destAddr, destPort);
        CachedUid cached = uidCache.get(key);
        if (cached != null && !cached.isExpired()) {
            return cached.uid;
        }

        try {
            int uid = connectivityManager.getConnectionOwnerUid(protocol,
                    new InetSocketAddress(sourceAddr, sourcePort),
                    new InetSocketAddress(destAddr, destPort));
            if (uid != Process.INVALID_UID) {
                if (uidCache.size() >= MAX_CACHE_SIZE) cleanupCache();
                uidCache.put(key, new CachedUid(uid));
            }
            return uid;
        } catch (Exception e) {
            if (BuildConfig.DEBUG) Log.d(TAG, "Error resolving UID: " + e.getMessage());
            return Process.INVALID_UID;
        }
    }

    /**
     * Clean up expired cache entries
     */
    public void cleanupCache() {
        uidCache.entrySet().removeIf(entry -> entry.getValue().isExpired());
        // Still full of live entries (connection flood): start over rather than grow
        if (uidCache.size() >= MAX_CACHE_SIZE) uidCache.clear();
    }

    /**
     * Clear all cached UIDs
     */
    public void clearCache() {
        uidCache.clear();
    }

    // Connection key for caching
    private static final class ConnectionKey {
        final int protocol;
        final InetAddress sourceAddr;
        final int sourcePort;
        final InetAddress destAddr;
        final int destPort;
        final int hashCode;

        ConnectionKey(int protocol, InetAddress sourceAddr, int sourcePort, InetAddress destAddr, int destPort) {
            this.protocol = protocol;
            this.sourceAddr = sourceAddr;
            this.sourcePort = sourcePort;
            this.destAddr = destAddr;
            this.destPort = destPort;

            int result = protocol;
            result = 31 * result + sourceAddr.hashCode();
            result = 31 * result + sourcePort;
            result = 31 * result + destAddr.hashCode();
            result = 31 * result + destPort;
            this.hashCode = result;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ConnectionKey)) return false;
            ConnectionKey that = (ConnectionKey) o;
            return protocol == that.protocol &&
                   sourcePort == that.sourcePort &&
                   destPort == that.destPort &&
                   sourceAddr.equals(that.sourceAddr) &&
                   destAddr.equals(that.destAddr);
        }

        @Override
        public int hashCode() {
            return hashCode;
        }
    }

    // Cached UID with expiration
    private static final class CachedUid {
        final int uid;
        final long timestamp;

        CachedUid(int uid) {
            this.uid = uid;
            this.timestamp = System.currentTimeMillis();
        }

        boolean isExpired() {
            return System.currentTimeMillis() - timestamp > UID_CACHE_TIMEOUT_MS;
        }
    }
}
