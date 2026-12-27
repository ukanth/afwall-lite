package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Manages app preferences and settings
 */
public class PreferencesManager {
    
    private static final String PREFS_NAME = "SwitchStatus";
    
    private static final String KEY_VPN_ENABLED = "switch_vpn";
    private static final String KEY_LAN_ENABLED = "switch_lan";
    private static final String KEY_ROAM_ENABLED = "switch_roam";
    private static final String KEY_START_ON_BOOT = "start_on_boot";
    private static final String KEY_APP_LOCK_ENABLED = "app_lock_enabled";
    
    private final SharedPreferences prefs;
    
    public PreferencesManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
    
    /**
     * Check if VPN filtering is enabled
     */
    public boolean isVpnEnabled() {
        return prefs.getBoolean(KEY_VPN_ENABLED, false);
    }
    
    /**
     * Check if LAN filtering is enabled
     */
    public boolean isLanEnabled() {
        return prefs.getBoolean(KEY_LAN_ENABLED, false);
    }
    
    /**
     * Check if Roaming filtering is enabled
     */
    public boolean isRoamEnabled() {
        return prefs.getBoolean(KEY_ROAM_ENABLED, false);
    }
    
    /**
     * Check if start on boot is enabled
     */
    public boolean isStartOnBootEnabled() {
        return prefs.getBoolean(KEY_START_ON_BOOT, false);
    }
    
    /**
     * Set VPN filtering enabled state
     */
    public void setVpnEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_VPN_ENABLED, enabled).apply();
    }
    
    /**
     * Set LAN filtering enabled state
     */
    public void setLanEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_LAN_ENABLED, enabled).apply();
    }
    
    /**
     * Set Roaming filtering enabled state
     */
    public void setRoamEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ROAM_ENABLED, enabled).apply();
    }
    
    /**
     * Set start on boot enabled state
     */
    public void setStartOnBootEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_START_ON_BOOT, enabled).apply();
    }

    /**
     * Check if app lock (biometric/device credential) is enabled
     */
    public boolean isAppLockEnabled() {
        return prefs.getBoolean(KEY_APP_LOCK_ENABLED, false);
    }

    /**
     * Set app lock enabled state
     */
    public void setAppLockEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply();
    }
}
