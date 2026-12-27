package com.portgenix.lightwall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;

/**
 * Listens for new app installs (PACKAGE_ADDED) and notifies the user
 * so they can immediately decide whether the app should be allowed or
 * denied network access. Registered at runtime by FirewallVpnService.
 */
public class NewAppReceiver extends BroadcastReceiver {

    private static final String TAG = "NewAppReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;

        // Only care about PACKAGE_ADDED, not PACKAGE_REPLACED (updates)
        if (!Intent.ACTION_PACKAGE_ADDED.equals(intent.getAction())) return;
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;

        Uri data = intent.getData();
        if (data == null) return;

        String packageName = data.getSchemeSpecificPart();
        if (packageName == null || packageName.isEmpty()) return;

        // Check if new-app notifications are enabled
        SharedPreferences prefs = context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("notify_new_app", true)) return;

        // Resolve the app name
        PackageManager pm = context.getPackageManager();
        String appName;
        boolean isSystemApp = false;
        try {
            ApplicationInfo appInfo = pm.getApplicationInfo(packageName, 0);
            appName = appInfo.loadLabel(pm).toString();
            isSystemApp = (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            appName = packageName;
        }

        // Skip system app installs (side-loaded system updates etc.)
        if (isSystemApp) return;

        Log.i(TAG, "New app installed: " + appName + " (" + packageName + ")");

        NotificationHelper notificationHelper = new NotificationHelper(context);
        notificationHelper.notifyNewAppInstalled(appName, packageName);
    }
}
