package com.portgenix.lightwall;

import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

public class SettingsFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {

    private NotificationHelper notificationHelper;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Use custom SharedPreferences file name
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setSharedPreferencesName("SwitchStatus");
        
        setPreferencesFromResource(R.xml.preferences, rootKey);
        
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
        
        // Set theme preference summary
        ListPreference themePref = findPreference("app_theme");
        if (themePref != null) {
            themePref.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        getPreferenceScreen().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onPause() {
        super.onPause();
        getPreferenceScreen().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (key == null) return;
        
        switch (key) {
            case "app_theme":
                String theme = sharedPreferences.getString(key, "system");
                applyTheme(theme);
                break;
                
            case "notify_blocks":
                boolean notifyBlocks = sharedPreferences.getBoolean(key, true);
                notificationHelper.setBlockNotificationsEnabled(notifyBlocks);
                break;
                
            case "notify_alerts":
                boolean notifyAlerts = sharedPreferences.getBoolean(key, true);
                notificationHelper.setAlertNotificationsEnabled(notifyAlerts);
                break;
                
            case "switch_lan":
            case "switch_roam":
            case "switch_vpn":
            case "start_on_boot":
            case "show_uid":
            case "show_system_apps":
                // These are handled by SharedPreferences automatically
                break;
        }
    }
    
    private void applyTheme(String theme) {
        int mode;
        switch (theme) {
            case "light":
                mode = AppCompatDelegate.MODE_NIGHT_NO;
                break;
            case "dark":
                mode = AppCompatDelegate.MODE_NIGHT_YES;
                break;
            case "system":
            default:
                mode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
                break;
        }
        AppCompatDelegate.setDefaultNightMode(mode);
    }
}
