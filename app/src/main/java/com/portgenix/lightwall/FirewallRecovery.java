package com.portgenix.lightwall;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.core.content.ContextCompat;

/**
 * Brings the firewall back after the app crashes. START_STICKY alone is not enough: some
 * vendors (e.g. MIUI) never restart the service, which leaves blocked apps with network access.
 *
 * Remembers whether the user left the firewall on, retries from alarms after a crash, and
 * restarts it when the app is next opened. Only applies to the current boot; starting after a
 * reboot is up to the "Start on Boot" setting.
 */
public final class FirewallRecovery {

    private static final String TAG = "FirewallRecovery";
    private static final String PREFS = "firewall_recovery";
    private static final String KEY_WANTED_BOOT = "wanted_boot";
    private static final String KEY_WINDOW_START = "crash_window_start";
    private static final String KEY_CRASHES = "crash_count";

    // Several tries: the crashed process lingers while the system's crash dialog is open, so
    // an early alarm can be lost with it
    private static final int[] RETRY_SECONDS = {3, 15, 30, 60, 120, 300, 900};

    static final int MAX_CRASHES = 3;
    static final long CRASH_WINDOW_MS = 10 * 60 * 1000L;

    private FirewallRecovery() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static int bootCount(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    /** Records that the firewall was started, or deliberately stopped. */
    public static void setWanted(Context context, boolean wanted) {
        SharedPreferences.Editor editor = prefs(context).edit();
        if (wanted) editor.putInt(KEY_WANTED_BOOT, bootCount(context));
        else editor.remove(KEY_WANTED_BOOT);
        editor.commit();
        cancelRetries(context); // running or not wanted: either way there is nothing to retry
    }

    static boolean isWanted(Context context) {
        return prefs(context).getInt(KEY_WANTED_BOOT, -1) == bootCount(context);
    }

    /** Schedules a restart when the app crashes; the usual crash handling still runs. */
    public static void installCrashHandler(Context context) {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                onCrash(context);
            } catch (Throwable t) {
                Log.e(TAG, "Could not schedule firewall restart", t);
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private static void onCrash(Context context) {
        if (!isWanted(context)) return;

        SharedPreferences prefs = prefs(context);
        long now = System.currentTimeMillis();
        long windowStart = prefs.getLong(KEY_WINDOW_START, 0);
        boolean newWindow = isNewCrashWindow(windowStart, now);
        int crashes = newWindow ? 1 : prefs.getInt(KEY_CRASHES, 0) + 1;
        prefs.edit()
                .putLong(KEY_WINDOW_START, newWindow ? now : windowStart)
                .putInt(KEY_CRASHES, crashes)
                .commit();

        if (crashes > MAX_CRASHES) {
            Log.w(TAG, "Repeated crashes; not restarting the firewall");
            setWanted(context, false);
            new NotificationHelper(context).notifyVpnStartFailed(
                    context.getString(R.string.firewall_crash_loop_reason));
            return;
        }

        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        for (int i = 0; i < RETRY_SECONDS.length; i++) {
            alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + RETRY_SECONDS[i] * 1000L,
                    retryIntent(context, i, PendingIntent.FLAG_UPDATE_CURRENT));
        }
        Log.i(TAG, "Crashed with the firewall on; restart scheduled");
    }

    /** A clock moved backwards also starts a new window. */
    static boolean isNewCrashWindow(long windowStart, long now) {
        return now < windowStart || now - windowStart > CRASH_WINDOW_MS;
    }

    private static PendingIntent retryIntent(Context context, int index, int flag) {
        return PendingIntent.getBroadcast(context, index,
                new Intent(context, FirewallRestartReceiver.class),
                flag | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void cancelRetries(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        for (int i = 0; i < RETRY_SECONDS.length; i++) {
            PendingIntent pending = retryIntent(context, i, PendingIntent.FLAG_NO_CREATE);
            if (pending != null) {
                alarms.cancel(pending);
                pending.cancel();
            }
        }
    }

    /** Starts the firewall if it should be running and is not. */
    public static void restoreIfNeeded(Context context) {
        if (FirewallVpnService.isRunning() || !isWanted(context)) return;

        NotificationHelper notifications = new NotificationHelper(context);
        if (VpnService.prepare(context) != null) {
            // VPN consent can only be given from an activity
            setWanted(context, false);
            notifications.notifyVpnRequiresPermission();
            return;
        }
        try {
            ContextCompat.startForegroundService(context, new Intent(context, FirewallVpnService.class));
            Log.i(TAG, "Restarting the firewall");
        } catch (Exception e) {
            // Background start refused: later retries, or opening the app, may still succeed
            Log.w(TAG, "Firewall restart refused", e);
            notifications.notifyVpnStartFailed(String.valueOf(e.getMessage()));
        }
    }
}
