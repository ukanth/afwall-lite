package com.portgenix.lightwall;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

import dao.ConnectivityDao;

/**
 * Handles notification action buttons (e.g. "Allow" from a block notification).
 * Allows the user to quickly permit a blocked app without opening the app.
 */
public class NotificationActionReceiver extends BroadcastReceiver {

    // Main-thread only. Refresh an existing activity after a background rule edit.
    static int savedRuleRevision;
    static final String PAUSE_ALERTS = "com.portgenix.lightwall.PAUSE_ALERTS";
    static final String END_TEMPORARY = "com.portgenix.lightwall.END_TEMPORARY";
    private static final String TAG = "NotifActionReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;

        if (PAUSE_ALERTS.equals(intent.getAction())) {
            FirewallVpnService service = FirewallVpnService.getInstance();
            if (service != null) service.blockAlerts().setPaused(intent.getBooleanExtra("pause", false));
            return;
        }

        if (BlockAlerts.ACTION.equals(intent.getAction())) {
            FirewallVpnService service = FirewallVpnService.getInstance();
            if (service != null) service.blockAlerts().handle(intent.getData(), service);
            return;
        }

        if (END_TEMPORARY.equals(intent.getAction())) {
            FirewallVpnService service = FirewallVpnService.getInstance();
            if (service != null) service.endTemporary();
            return;
        }

        String packageName = intent.getStringExtra(NotificationHelper.EXTRA_PACKAGE_NAME);
        if (packageName == null || packageName.isEmpty()) return;

        String action = intent.getAction();

        if (NotificationHelper.ACTION_ALLOW_APP.equals(action)) {
            handleAllow(context, packageName);
        } else if (NotificationHelper.ACTION_DENY_APP.equals(action)) {
            handleDeny(context, packageName);
        }
    }

    private void handleAllow(Context context, String packageName) {
        Log.i(TAG, "Quick-allow from notification: " + packageName);

        ConnectivityDao dao = App.getInstance().getConnectivityDao();
        dao.insertOrUpdateConnectivity(RulePolicy.ruleFor(context, packageName, true));

        savedRuleRevision++;
        dismissNotifications(context, packageName);
        refreshVpnIfRunning(context);

        Toast.makeText(context,
                context.getString(R.string.notif_app_allowed, packageName),
                Toast.LENGTH_SHORT).show();
    }

    private void handleDeny(Context context, String packageName) {
        Log.i(TAG, "Quick-deny from notification: " + packageName);

        ConnectivityDao dao = App.getInstance().getConnectivityDao();
        dao.insertOrUpdateConnectivity(RulePolicy.ruleFor(context, packageName, false));

        savedRuleRevision++;
        dismissNotifications(context, packageName);
        refreshVpnIfRunning(context);

        Toast.makeText(context,
                context.getString(R.string.notif_app_denied, packageName),
                Toast.LENGTH_SHORT).show();
    }

    private void dismissNotifications(Context context, String packageName) {
        NotificationManager nm = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(packageName, 2000); // NOTIFICATION_ID_BLOCK
            // Also dismiss the new-app notification for this package
            nm.cancel(4000 + Math.abs(packageName.hashCode() % 500));
        }
    }

    private void refreshVpnIfRunning(Context context) {
        if (FirewallVpnService.isRunning()) {
            Intent refreshIntent = new Intent(context, FirewallVpnService.class);
            refreshIntent.setAction(FirewallVpnService.ACTION_REFRESH_RULES);
            context.startService(refreshIntent);

            FirewallVpnService svc = FirewallVpnService.getInstance();
            if (svc != null) {
                svc.refreshPersistentNotification();
            }
        }
    }
}
