package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dao.Connectivity;
import dao.ConnectivityDao;

/**
 * Single source of truth for how a stored rule is interpreted.
 *
 * A Connectivity row stores checkbox state, whose meaning depends on the mode:
 *   ALLOWLIST: checked = allowed, unchecked = blocked
 *   DENYLIST:  checked = blocked, unchecked = allowed
 * An app with no row is treated as unchecked, so new/unconfigured apps are
 * blocked in Allowlist mode and allowed in Denylist mode.
 */
public final class RulePolicy {

    private static final String TAG = "RulePolicy";
    static final String PREFS = "SwitchStatus";
    private static final String KEY_ALLOWLIST_MODE = "allowlist_mode";
    private static final String KEY_DEFAULTS_MIGRATED = "unchecked_default_migrated";

    /** Checkbox state for apps without a stored rule. */
    public static final boolean DEFAULT_CHECKED = false;

    private RulePolicy() {}

    public static boolean isAllowlistMode(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ALLOWLIST_MODE, true);
    }

    public static void setAllowlistMode(Context context, boolean allowlist) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ALLOWLIST_MODE, allowlist).commit();
    }

    /** Whether traffic is allowed for the given checkbox state in the given mode. */
    public static boolean isAllowed(boolean checked, boolean allowlistMode) {
        return allowlistMode ? checked : !checked;
    }

    /**
     * Checkbox state of a stored rule on the given network.
     * A null rule means the app is unconfigured, which reads as unchecked.
     */
    public static boolean isCheckedOnNetwork(Connectivity rule, NetworkStateManager.NetworkType network) {
        if (rule == null) return DEFAULT_CHECKED;
        switch (network) {
            case WIFI:        return rule.isWifi();
            case MOBILE_DATA: return rule.isData();
            // Fall back to WiFi rules if LAN is not set
            case ETHERNET:    return rule.isLan() || rule.isWifi();
            case ROAMING:     return rule.isRoam();
            case VPN:         return rule.isVpn();
            case NONE:
            default:
                // Network type unknown: blocking everything would be too aggressive
                return rule.isWifi() || rule.isData();
        }
    }

    /** A rule that allows (or blocks) the package on every network in the current mode. */
    public static Connectivity ruleFor(Context context, String packageName, boolean allow) {
        boolean checked = isAllowlistMode(context) ? allow : !allow;
        return new Connectivity(packageName, checked, checked, checked, checked, checked);
    }

    /**
     * In earlier releases, apps without a rule were shown checked and allowed in Allowlist mode.
     * Existing installs get explicit "allowed" rows for those apps, so updating does not
     * suddenly cut them off; only apps installed afterwards get the new blocked default.
     * Denylist installs need nothing: the old default blocked every unconfigured app (a bug).
     */
    public static void migrateDefaultsIfNeeded(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_DEFAULTS_MIGRATED, false)) return;

        // The Apps DB is created on the first app-list load, so it only exists on upgrades
        boolean existingInstall = context.getDatabasePath(dao.AppsDatabase.DATABASE_NAME).exists();
        if (existingInstall && isAllowlistMode(context)) {
            ConnectivityDao dao = App.getInstance().getConnectivityDao();
            Set<String> configured = new HashSet<>();
            for (Connectivity rule : dao.getAllConnectivity()) {
                configured.add(rule.getPackageName());
            }
            List<ApplicationInfo> apps = context.getPackageManager().getInstalledApplications(0);
            int added = 0;
            for (ApplicationInfo app : apps) {
                if (!configured.contains(app.packageName)) {
                    dao.insertOrUpdateConnectivity(
                            new Connectivity(app.packageName, true, true, true, true, true));
                    added++;
                }
            }
            Log.i(TAG, "Preserved previous allow-by-default for " + added + " unconfigured apps");
        }
        prefs.edit().putBoolean(KEY_DEFAULTS_MIGRATED, true).apply();
    }
}
