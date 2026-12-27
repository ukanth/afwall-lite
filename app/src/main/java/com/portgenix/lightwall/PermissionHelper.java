package com.portgenix.lightwall;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/**
 * Helper class for handling runtime permissions across different Android versions
 */
public class PermissionHelper {

    public static final int NOTIFICATION_PERMISSION_REQUEST_CODE = 100;

    /**
     * Check if notification permission is granted (Android 13+)
     */
    public static boolean isNotificationPermissionGranted(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        // Pre-Android 13, notifications don't require runtime permission
        return true;
    }

    /**
     * Check if notification permission should be requested
     */
    public static boolean shouldRequestNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return !isNotificationPermissionGranted(context);
        }
        return false;
    }

    /**
     * Request notification permission (Android 13+)
     */
    public static void requestNotificationPermission(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(activity,
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                NOTIFICATION_PERMISSION_REQUEST_CODE);
        }
    }

    /**
     * Check if we should show rationale for notification permission
     */
    public static boolean shouldShowNotificationPermissionRationale(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ActivityCompat.shouldShowRequestPermissionRationale(activity,
                Manifest.permission.POST_NOTIFICATIONS);
        }
        return false;
    }

    /**
     * Check if phone state permission is granted
     */
    public static boolean isPhoneStatePermissionGranted(Context context) {
        return ContextCompat.checkSelfPermission(context,
            Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Check if exact alarm permission is granted (Android 12+)
     */
    public static boolean canScheduleExactAlarms(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            android.app.AlarmManager alarmManager =
                (android.app.AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                return alarmManager.canScheduleExactAlarms();
            }
        }
        return true;
    }

    /**
     * Check if foreground service permission is granted (Android 14+)
     */
    public static boolean isForegroundServicePermissionGranted(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return ContextCompat.checkSelfPermission(context,
                Manifest.permission.FOREGROUND_SERVICE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context,
                Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /**
     * Get all required permissions that are missing
     */
    public static String[] getMissingPermissions(Context context) {
        java.util.List<String> missing = new java.util.ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!isNotificationPermissionGranted(context)) {
                missing.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }

        if (!isPhoneStatePermissionGranted(context)) {
            missing.add(Manifest.permission.READ_PHONE_STATE);
        }

        return missing.toArray(new String[0]);
    }

    /**
     * Check if all required permissions are granted
     */
    public static boolean hasAllRequiredPermissions(Context context) {
        return getMissingPermissions(context).length == 0;
    }
}
