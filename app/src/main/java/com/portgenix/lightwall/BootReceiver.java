package com.portgenix.lightwall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.util.Log;

/**
 * BroadcastReceiver that starts the VPN service on device boot
 */
public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }

        String action = intent.getAction();
        Log.d(TAG, "Received broadcast: " + action);

        // Handle boot completed events
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) ||
            Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) ||
            "android.intent.action.QUICKBOOT_POWERON".equals(action)) {

            handleBootCompleted(context);
        }
    }

    private void handleBootCompleted(Context context) {
        // Check if start on boot is enabled
        SharedPreferences prefs = context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE);
        boolean startOnBoot = prefs.getBoolean("start_on_boot", false);

        Log.d(TAG, "Boot completed - StartOnBoot: " + startOnBoot);

        if (!startOnBoot) {
            Log.d(TAG, "Start on boot is disabled");
            return;
        }

        // Check if VPN permission is already granted
        Intent vpnIntent = VpnService.prepare(context);
        if (vpnIntent != null) {
            Log.w(TAG, "VPN permission not granted. Cannot start automatically.");
            Log.w(TAG, "User needs to start VPN manually first to grant permission.");

            // Show notification to user
            NotificationHelper notificationHelper = new NotificationHelper(context);
            notificationHelper.notifyVpnRequiresPermission();
            return;
        }

        // VPN permission already granted, start the service
        try {
            Intent serviceIntent = new Intent(context, FirewallVpnService.class);
            serviceIntent.setAction("ACTION_START_ON_BOOT");

            // For Android 14+, ensure foreground service type is set
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Service type is declared in manifest with foregroundServiceType
                context.startForegroundService(serviceIntent);
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent);
            } else {
                context.startService(serviceIntent);
            }

            Log.i(TAG, "VPN service started successfully on boot");

        } catch (Exception e) {
            Log.e(TAG, "Error starting VPN service on boot", e);

            // Notify user of the error
            NotificationHelper notificationHelper = new NotificationHelper(context);
            notificationHelper.notifyVpnStartFailed(context.getString(R.string.boot_start_failed_reason, e.getMessage()));
        }
    }
}
