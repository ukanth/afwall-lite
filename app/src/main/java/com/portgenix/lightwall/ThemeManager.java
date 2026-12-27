package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Manages app theme preferences
 */
public class ThemeManager {
    
    private static final String PREFS_NAME = "SwitchStatus"; // Use same prefs as other settings
    private static final String KEY_THEME_MODE = "app_theme"; // New key for theme preference
    
    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_SYSTEM = 2;
    
    private final SharedPreferences prefs;
    private final Context context;
    
    public ThemeManager(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
    
    /**
     * Get current theme mode
     * @return THEME_LIGHT, THEME_DARK, or THEME_SYSTEM
     */
    public int getThemeMode() {
        // Read from new string-based preference, convert to int
        String themeStr = prefs.getString(KEY_THEME_MODE, "system");
        return convertThemeStringToInt(themeStr);
    }
    
    /**
     * Set theme mode
     * @param mode THEME_LIGHT, THEME_DARK, or THEME_SYSTEM
     */
    public void setThemeMode(int mode) {
        String themeStr = convertThemeIntToString(mode);
        prefs.edit().putString(KEY_THEME_MODE, themeStr).apply();
        applyTheme(mode);
    }
    
    /**
     * Apply the theme to the app
     */
    public void applyTheme() {
        applyTheme(getThemeMode());
    }
    
    /**
     * Apply specific theme mode
     * @param mode THEME_LIGHT, THEME_DARK, or THEME_SYSTEM
     */
    private void applyTheme(int mode) {
        switch (mode) {
            case THEME_LIGHT:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                break;
            case THEME_DARK:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                break;
            case THEME_SYSTEM:
            default:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;
        }
    }
    
    /**
     * Get theme mode name for display
     */
    public String getThemeModeName(int mode) {
        switch (mode) {
            case THEME_LIGHT:
                return context.getString(R.string.theme_name_light);
            case THEME_DARK:
                return context.getString(R.string.theme_name_dark);
            case THEME_SYSTEM:
            default:
                return context.getString(R.string.theme_name_system);
        }
    }
    
    /**
     * Convert theme string to int constant
     */
    private int convertThemeStringToInt(String theme) {
        switch (theme) {
            case "light":
                return THEME_LIGHT;
            case "dark":
                return THEME_DARK;
            case "system":
            default:
                return THEME_SYSTEM;
        }
    }
    
    /**
     * Convert theme int constant to string
     */
    private String convertThemeIntToString(int mode) {
        switch (mode) {
            case THEME_LIGHT:
                return "light";
            case THEME_DARK:
                return "dark";
            case THEME_SYSTEM:
            default:
                return "system";
        }
    }
}
