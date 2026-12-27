package com.portgenix.lightwall;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;

public class NotificationHelper {

    // Channel IDs — Note: once a channel is created with a given importance,
    // the user controls it. We use a new ID for the silent block channel
    // so the change takes effect without the user re-installing.
    static final String CHANNEL_ID_BLOCKS = "LW_Blocks_Silent_v2";
    private static final String CHANNEL_ID_ALERTS = "AFWall_Alerts_Channel";
    private static final String CHANNEL_ID_SERVICE = "AFWall_Service_Channel";

    private static final int NOTIFICATION_ID_BLOCK = 2000;
    private static final int NOTIFICATION_ID_ALERT = 3000;

    public static final String ACTION_ALLOW_APP = "com.portgenix.lightwall.ACTION_ALLOW_APP";
    public static final String ACTION_DENY_APP = "com.portgenix.lightwall.ACTION_DENY_APP";
    public static final String EXTRA_PACKAGE_NAME = "extra_package_name";

    private static final int NOTIFICATION_ID_NEW_APP = 4000;

    private final Context context;
    private final NotificationManager notificationManager;
    private final SharedPreferences sharedPreferences;

    final BlockAlerts alerts;

    public NotificationHelper(Context context) {
        this.context = context.getApplicationContext();
        this.notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        this.sharedPreferences = context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE);
        alerts = new BlockAlerts(this.context);
        createNotificationChannels();
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Delete old noisy block channel if it exists
            notificationManager.deleteNotificationChannel("AFWall_Blocks_Channel");

            // Block Notifications Channel — SILENT (IMPORTANCE_LOW = no sound, no peek)
            NotificationChannel blockChannel = new NotificationChannel(
                    CHANNEL_ID_BLOCKS,
                    context.getString(R.string.notif_channel_blocks_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            blockChannel.setDescription(context.getString(R.string.notif_channel_blocks_description));
            blockChannel.enableVibration(false);
            blockChannel.setSound(null, null);
            blockChannel.setShowBadge(true);
            notificationManager.createNotificationChannel(blockChannel);

            // Alert Notifications Channel — kept at HIGH for genuine alerts
            NotificationChannel alertChannel = new NotificationChannel(
                    CHANNEL_ID_ALERTS,
                    context.getString(R.string.notif_channel_alerts_name),
                    NotificationManager.IMPORTANCE_HIGH
            );
            alertChannel.setDescription(context.getString(R.string.notif_channel_alerts_description));
            alertChannel.enableVibration(true);
            alertChannel.setShowBadge(true);
            notificationManager.createNotificationChannel(alertChannel);

            // Service Channel — low priority, ongoing
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID_SERVICE,
                    context.getString(R.string.notif_channel_service_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            serviceChannel.setDescription(context.getString(R.string.notif_channel_service_description));
            notificationManager.createNotificationChannel(serviceChannel);
        }
    }

    public boolean isBlockNotificationsEnabled() {
        return sharedPreferences.getBoolean("notify_blocks", true);
    }

    public boolean isAlertNotificationsEnabled() {
        return sharedPreferences.getBoolean("notify_alerts", true);
    }

    public void setBlockNotificationsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean("notify_blocks", enabled).apply();

    }

    public void setAlertNotificationsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean("notify_alerts", enabled).apply();
    }

    public void notifyAppBlocked(String appName, String packageName, int uid, String networkType,
                                 String protocol, String destination) {
        if (isBlockNotificationsEnabled()) {
            alerts.record(appName, packageName, uid, networkType, protocol + " · " + destination);
        }
    }

    /**
     * Show notification for suspicious activity
     */
    public void notifySuspiciousActivity(String appName, String packageName, String reason) {
        if (!isAlertNotificationsEnabled()) {
            return;
        }

        Intent intent = new Intent(context, LogViewerActivity.class);
        intent.putExtra("filter_package", packageName);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
                .setSmallIcon(R.drawable.ic_vpn)
                .setContentTitle(context.getString(R.string.notif_suspicious_activity_title))
                .setContentText(appName + " — " + reason)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.notif_suspicious_activity_text,
                                appName, reason)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ALARM);

        notificationManager.notify(NOTIFICATION_ID_ALERT, builder.build());
    }

    /**
     * Show summary notification for multiple blocks
     */
    public void notifyBlockSummary(int blockedCount, long timeWindowMinutes) {
        if (!isBlockNotificationsEnabled() || blockedCount == 0) {
            return;
        }

        Intent intent = new Intent(context, LogViewerActivity.class);
        intent.putExtra("filter_action", "BLOCKED");
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_BLOCKS)
                .setSmallIcon(R.drawable.ic_block)
                .setContentTitle(context.getString(R.string.notif_firewall_summary_title))
                .setContentText(context.getString(R.string.notif_block_summary_text,
                        blockedCount, timeWindowMinutes))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS);

        notificationManager.notify(NOTIFICATION_ID_BLOCK + 999, builder.build());
    }

    /**
     * Show notification when VPN is connected/disconnected
     */
    public void notifyVpnStateChanged(boolean connected) {
        if (connected) {
            notificationManager.cancel(NOTIFICATION_ID_ALERT + 1);
            return;
        }
        if (!isAlertNotificationsEnabled()) {
            return;
        }

        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
                .setSmallIcon(R.drawable.ic_block)
                .setContentTitle(context.getString(R.string.notif_firewall_stopped))
                .setContentText(context.getString(R.string.notif_firewall_stopped_text))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE);

        notificationManager.notify(NOTIFICATION_ID_ALERT + 1, builder.build());
    }

    /**
     * Clear all block notifications and reset counters
     */
    public void clearBlockNotifications() {
        notificationManager.cancel(NOTIFICATION_ID_BLOCK);
        notificationManager.cancel(NOTIFICATION_ID_BLOCK + 999);
        alerts.clear();
    }

    /**
     * Clear all notifications
     */
    public void clearAllNotifications() {
        notificationManager.cancelAll();
    }

    /**
     * Get total blocked count (for use by VPN persistent notification)
     */
    public int getTotalBlockedCount() {
        return alerts.total;
    }

    /**
     * Notify user that VPN permission is required on boot
     */
    public void notifyVpnRequiresPermission() {
        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
                .setSmallIcon(R.drawable.ic_vpn)
                .setContentTitle(context.getString(R.string.notif_firewall_setup_title))
                .setContentText(context.getString(R.string.notif_firewall_setup_text))
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.notif_firewall_setup_detailed)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ALARM);

        notificationManager.notify(NOTIFICATION_ID_ALERT + 2, builder.build());
    }

    /**
     * A Tasker action asked to turn the firewall on but Android refused a background start.
     * Tapping the notification starts the service directly (a notification tap may).
     */
    public void notifyAutomationStartBlocked() {
        Intent start = new Intent(context, FirewallVpnService.class);
        PendingIntent pendingIntent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? PendingIntent.getForegroundService(context, 0, start,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
                : PendingIntent.getService(context, 0, start,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
                .setSmallIcon(R.drawable.ic_vpn)
                .setContentTitle(context.getString(R.string.tasker_start_blocked_title))
                .setContentText(context.getString(R.string.tasker_start_blocked_text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION);

        notificationManager.notify(NOTIFICATION_ID_ALERT + 4, builder.build());
    }

    /**
     * Notify user that VPN failed to start on boot
     */
    public void notifyVpnStartFailed(String reason) {
        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
                .setSmallIcon(R.drawable.ic_block)
                .setContentTitle(context.getString(R.string.notif_firewall_failed_title))
                .setContentText(context.getString(R.string.notif_firewall_failed_text))
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.notif_firewall_failed_detailed, reason)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ERROR);

        notificationManager.notify(NOTIFICATION_ID_ALERT + 3, builder.build());
    }

    /** The firewall is running after all: the failure notice no longer applies. */
    public void cancelVpnStartFailed() {
        notificationManager.cancel(NOTIFICATION_ID_ALERT + 3);
    }

    /**
     * Show notification when a new app is installed.
     * Provides "Allow" and "Deny" action buttons so the user can
     * immediately decide network access for the new app.
     */
    public void notifyNewAppInstalled(String appName, String packageName) {
        // Content tap opens the main activity
        Intent mainIntent = new Intent(context, MainActivity.class);
        mainIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPI = PendingIntent.getActivity(context, 0, mainIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        // Action: Allow this app on all networks
        Intent allowIntent = new Intent(context, NotificationActionReceiver.class);
        allowIntent.setAction(ACTION_ALLOW_APP);
        allowIntent.putExtra(EXTRA_PACKAGE_NAME, packageName);
        // Use unique request code so multiple new-app notifications don't collide
        PendingIntent allowPI = PendingIntent.getBroadcast(context,
                ("new_allow_" + packageName).hashCode(), allowIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        // Action: Deny (block) this app on all networks
        Intent denyIntent = new Intent(context, NotificationActionReceiver.class);
        denyIntent.setAction(ACTION_DENY_APP);
        denyIntent.putExtra(EXTRA_PACKAGE_NAME, packageName);
        PendingIntent denyPI = PendingIntent.getBroadcast(context,
                ("new_deny_" + packageName).hashCode(), denyIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
                .setSmallIcon(R.drawable.ic_vpn)
                .setContentTitle(context.getString(R.string.notif_new_app_title))
                .setContentText(context.getString(R.string.notif_new_app_text, appName))
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.notif_new_app_detail, appName, packageName)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(contentPI)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .addAction(R.drawable.ic_vpn,
                        context.getString(R.string.notif_new_app_allow), allowPI)
                .addAction(R.drawable.ic_block,
                        context.getString(R.string.notif_new_app_deny), denyPI);

        // Use package hashCode so each new app gets its own notification
        notificationManager.notify(NOTIFICATION_ID_NEW_APP + Math.abs(packageName.hashCode() % 500), builder.build());
    }
}
