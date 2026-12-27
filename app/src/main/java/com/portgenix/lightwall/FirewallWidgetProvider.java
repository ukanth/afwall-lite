package com.portgenix.lightwall;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.util.Log;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;

/** 1x1 home screen widget: shows whether the firewall is on and toggles it. */
public class FirewallWidgetProvider extends AppWidgetProvider {

    private static final String TAG = "FirewallWidget";
    private static final String ACTION_TOGGLE = "com.portgenix.lightwall.WIDGET_TOGGLE";

    /** Redraw every placed widget, e.g. after the firewall starts or stops. */
    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, FirewallWidgetProvider.class));
        if (ids.length > 0) update(context, manager, ids);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        update(context, manager, appWidgetIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (!ACTION_TOGGLE.equals(intent.getAction())) return;

        if (FirewallVpnService.isRunning()) {
            context.startService(new Intent(context, FirewallVpnService.class)
                    .setAction(FirewallVpnService.ACTION_STOP_VPN));
        } else if (VpnService.prepare(context) == null) {
            try {
                // A widget tap lets the app start a foreground service from the background
                ContextCompat.startForegroundService(context, new Intent(context, FirewallVpnService.class));
            } catch (Exception e) {
                Log.w(TAG, "Could not start firewall from widget", e);
                openApp(context);
            }
        } else {
            // VPN consent can only be given from an activity
            openApp(context);
        }
    }

    private static void openApp(Context context) {
        try {
            context.startActivity(new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Log.w(TAG, "Could not open app from widget", e);
        }
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        boolean running = FirewallVpnService.isRunning();
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_firewall);
        views.setImageViewResource(R.id.widget_icon, running ? R.drawable.ic_vpn : R.drawable.ic_block);
        // 1x1: mode, and the active profile on a second line when profiles are on
        views.setTextViewText(R.id.widget_label, running
                ? ProfileManager.statusLabel(context, "\n")
                : context.getString(R.string.status_off));
        views.setContentDescription(R.id.widget_root, context.getString(running
                ? R.string.notif_firewall_active : R.string.notif_firewall_stopped));

        Intent toggle = new Intent(context, FirewallWidgetProvider.class).setAction(ACTION_TOGGLE);
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getBroadcast(context, 0, toggle,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        manager.updateAppWidget(ids, views);
    }
}
