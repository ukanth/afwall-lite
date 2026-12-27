package com.portgenix.lightwall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.util.concurrent.Executors;

import dao.Profile;

/**
 * Runs a saved Tasker action. Ignored unless automation is enabled and the action
 * carries this install's token, so a forged broadcast from another app does nothing.
 */
public class TaskerFireReceiver extends BroadcastReceiver {

    private static final String TAG = "TaskerFireReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!TaskerPlugin.ACTION_FIRE_SETTING.equals(intent.getAction())) return;
        Context app = context.getApplicationContext();
        // The broadcast is exported, so the extras are untrusted: a malformed or custom
        // Parcelable would throw while unparceling and crash the app.
        final Bundle bundle;
        final String token;
        final String action;
        final String profile;
        try {
            bundle = intent.getBundleExtra(TaskerPlugin.EXTRA_BUNDLE);
            if (bundle == null) return;
            token = bundle.getString(TaskerPlugin.KEY_TOKEN);
            action = bundle.getString(TaskerPlugin.KEY_ACTION, "");
            profile = bundle.getString(TaskerPlugin.KEY_PROFILE);
        } catch (RuntimeException e) {
            Log.w(TAG, "Ignoring malformed Tasker bundle");
            return;
        }
        if (!AutomationManager.isEnabled(app)) {
            Log.w(TAG, "Automation is off; ignoring Tasker action");
            return;
        }
        if (!AutomationManager.isValidToken(app, token)) {
            Log.w(TAG, "Rejected Tasker action with an invalid token");
            return;
        }

        Log.i(TAG, "Tasker action: " + action);
        switch (action) {
            case TaskerPlugin.ACTION_ON:
                turnOn(app);
                break;
            case TaskerPlugin.ACTION_OFF:
                if (FirewallVpnService.isRunning()) {
                    app.startService(new Intent(app, FirewallVpnService.class)
                            .setAction(FirewallVpnService.ACTION_STOP_VPN));
                }
                break;
            case TaskerPlugin.ACTION_PROFILE:
                switchProfile(app, profile, goAsync());
                break;
            default:
                Log.w(TAG, "Unknown Tasker action " + action);
        }
    }

    private static void turnOn(Context context) {
        if (FirewallVpnService.isRunning()) return;
        NotificationHelper notifications = new NotificationHelper(context);
        if (VpnService.prepare(context) != null) {
            // VPN consent can only be given from an activity
            notifications.notifyVpnRequiresPermission();
            return;
        }
        try {
            ContextCompat.startForegroundService(context, new Intent(context, FirewallVpnService.class));
        } catch (Exception e) {
            // Android 12+ may refuse a foreground service start from the background
            Log.w(TAG, "Background start refused; asking the user", e);
            notifications.notifyAutomationStartBlocked();
        }
    }

    private static void switchProfile(Context context, String name, PendingResult result) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                if (name == null || !ProfileManager.isEnabled(context)) {
                    Log.w(TAG, "Profiles are off; cannot switch to " + name);
                    return;
                }
                ProfileManager.ensureDefault(context);
                for (Profile p : ProfileManager.list()) {
                    if (p.name.equalsIgnoreCase(name)) {
                        ProfileManager.switchTo(context, p.id);
                        return;
                    }
                }
                Log.w(TAG, "No profile named " + name);
            } finally {
                result.finish();
            }
        });
    }
}
