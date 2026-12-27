package com.portgenix.lightwall;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.util.Log;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dao.LogDao;
import dao.LogEntry;

/**
 * ConnectionLogger - Records blocked connection attempts
 *
 * The VPN reader resolves the owning UID (it must, before resetting the connection) and
 * hands the attempt here; naming the app, the DB insert and the notification happen on a
 * single background thread.
 */
public class ConnectionLogger {
    private static final String TAG = "ConnectionLogger";

    public static final String PREF_LOG_RETENTION_DAYS = "log_retention_days";
    private static final int DEFAULT_RETENTION_DAYS = 7;
    private static final long CLEANUP_INTERVAL_MS = 60 * 60 * 1000L;

    // At most one entry per app + destination per window: a blocked app retrying the
    // same host would otherwise flood the DB
    private static final long DEDUPE_WINDOW_MS = 5000;
    private static final int MAX_DEDUPE_ENTRIES = 2048;

    private final Context context;
    private final LogDao logDao;
    private final PackageManager packageManager;
    private final NotificationHelper notificationHelper;
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();

    private final Map<Integer, String[]> uidNames = new ConcurrentHashMap<>();
    private final Map<String, Long> recentlyLogged = new ConcurrentHashMap<>();
    private long lastCleanup = 0;

    private volatile String networkType = NetworkStateManager.NetworkType.NONE.toString();

    public ConnectionLogger(Context context, NotificationHelper notificationHelper) {
        this.context = context.getApplicationContext();
        this.logDao = App.getInstance().getLogDao();
        this.packageManager = context.getPackageManager();
        this.notificationHelper = notificationHelper;
    }

    /** Network the current rules were applied for; recorded with each entry. */
    public void setNetworkType(NetworkStateManager.NetworkType type) {
        networkType = type.toString();
    }

    /** Record a blocked attempt. Cheap for the caller: all work is queued. */
    public void logBlocked(BlockedPacket packet, int uid) {
        final String network = networkType;
        final long now = System.currentTimeMillis();
        try {
            executorService.execute(() -> record(packet, uid, network, now));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // Shutting down
        }
    }

    private void record(BlockedPacket packet, int uid, String network, long timestamp) {
        try {
            String destAddr = hostAddress(packet.destination());
            String dedupeKey = uid + "|" + packet.protocol + "|" + destAddr + ":" + packet.destPort;
            Long last = recentlyLogged.get(dedupeKey);
            if (last != null && timestamp - last < DEDUPE_WINDOW_MS) return;
            if (recentlyLogged.size() >= MAX_DEDUPE_ENTRIES) {
                recentlyLogged.entrySet().removeIf(e -> timestamp - e.getValue() >= DEDUPE_WINDOW_MS);
                if (recentlyLogged.size() >= MAX_DEDUPE_ENTRIES) recentlyLogged.clear();
            }
            recentlyLogged.put(dedupeKey, timestamp);

            String[] names = namesFor(uid, packet.protocol);
            String packageName = names[0];
            String appName = names[1];
            String protocolName = packet.protocolName();

            logDao.insertLog(new LogEntry(
                    timestamp,
                    packageName,
                    appName,
                    uid,
                    "BLOCKED",
                    network,
                    protocolName,
                    hostAddress(packet.source()),
                    destAddr,
                    packet.sourcePort,
                    packet.destPort,
                    0 // bytes transferred unknown
            ));

            if (notificationHelper != null) {
                notificationHelper.notifyAppBlocked(appName, packageName, uid, network,
                        protocolName, (destAddr.contains(":") ? "[" + destAddr + "]" : destAddr) + ":" + packet.destPort);
            }

            if (timestamp - lastCleanup > CLEANUP_INTERVAL_MS) {
                lastCleanup = timestamp;
                deleteExpiredLogs();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error logging connection", e);
        }
    }

    /** {packageName, display name} for a UID, cached after the first lookup. */
    private String[] namesFor(int uid, int protocol) {
        if (uid == Process.INVALID_UID || uid < 0) {
            // getConnectionOwnerUid() is TCP/UDP only, so ICMP can never be attributed:
            // an API limitation, not a resolution failure
            // Its own package so it groups apart from failed TCP/UDP lookups
            if (protocol == BlockedPacket.PROTO_ICMP || protocol == BlockedPacket.PROTO_ICMPV6) {
                return new String[]{"icmp", context.getString(R.string.uid_name_unknown_icmp)};
            }
            return new String[]{"unknown", context.getString(R.string.uid_name_unknown_format, uid)};
        }
        String[] cached = uidNames.get(uid);
        if (cached != null) return cached;

        String[] names;
        String[] packages = packageManager.getPackagesForUid(uid);
        if (packages != null && packages.length > 0) {
            String label = packages[0];
            try {
                ApplicationInfo info = packageManager.getApplicationInfo(packages[0], 0);
                label = info.loadLabel(packageManager).toString();
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            names = new String[]{packages[0], label};
        } else if (uid == 0) {
            names = new String[]{"root", context.getString(R.string.uid_name_root)};
        } else if (uid == Process.SYSTEM_UID) {
            names = new String[]{"android.system", context.getString(R.string.uid_name_system)};
        } else if (uid < Process.FIRST_APPLICATION_UID) {
            names = new String[]{"system.uid." + uid, context.getString(R.string.uid_name_system_format, uid)};
        } else {
            names = new String[]{"unknown", context.getString(R.string.uid_name_unknown_format, uid)};
        }
        uidNames.put(uid, names);
        return names;
    }

    private void deleteExpiredLogs() {
        int days = getRetentionDays(context);
        if (days <= 0) return; // keep forever
        int deleted = logDao.deleteOldLogs(System.currentTimeMillis() - days * 24L * 60 * 60 * 1000);
        if (deleted > 0 && BuildConfig.DEBUG) Log.d(TAG, "Cleaned " + deleted + " old log entries");
    }

    public static int getRetentionDays(Context context) {
        String value = context.getSharedPreferences(RulePolicy.PREFS, Context.MODE_PRIVATE)
                .getString(PREF_LOG_RETENTION_DAYS, String.valueOf(DEFAULT_RETENTION_DAYS));
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return DEFAULT_RETENTION_DAYS;
        }
    }

    private static String hostAddress(java.net.InetAddress address) {
        return address != null ? address.getHostAddress() : "?";
    }

    /**
     * Forget cached app names (UIDs are reused after uninstall/reinstall)
     */
    public void refreshUidCache() {
        uidNames.clear();
    }

    /**
     * Shutdown executor
     */
    public void shutdown() {
        executorService.shutdown();
    }
}
