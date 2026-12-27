package com.portgenix.lightwall.preferences;

import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.portgenix.lightwall.NotificationHelper;
import com.portgenix.lightwall.R;

public class NotificationPreferenceFragment extends PreferenceFragmentCompat 
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private NotificationHelper notificationHelper;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Use custom SharedPreferences file name
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setSharedPreferencesName("SwitchStatus");
        
        setPreferencesFromResource(R.xml.notification_preferences, rootKey);
        
        notificationHelper = new NotificationHelper(requireContext());
        
        // Load notification preferences from NotificationHelper
        SwitchPreferenceCompat notifyBlocks = findPreference("notify_blocks");
        SwitchPreferenceCompat notifyAlerts = findPreference("notify_alerts");
        
        if (notifyBlocks != null) {
            notifyBlocks.setChecked(notificationHelper.isBlockNotificationsEnabled());
        }
        
        if (notifyAlerts != null) {
            notifyAlerts.setChecked(notificationHelper.isAlertNotificationsEnabled());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        getPreferenceScreen().getSharedPreferences()
                .registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onPause() {
        super.onPause();
        getPreferenceScreen().getSharedPreferences()
                .unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (key == null) return;
        
        switch (key) {
            case "notify_blocks":
                boolean notifyBlocks = sharedPreferences.getBoolean(key, true);
                notificationHelper.setBlockNotificationsEnabled(notifyBlocks);
                break;
                
            case "notify_alerts":
                boolean notifyAlerts = sharedPreferences.getBoolean(key, true);
                notificationHelper.setAlertNotificationsEnabled(notifyAlerts);
                break;
        }
    }
}
