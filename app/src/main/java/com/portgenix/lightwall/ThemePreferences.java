package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Manages theme preferences for the app
 */
public class ThemePreferences {
    private static final String PREFS_NAME = "theme_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";

    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_SYSTEM = 2;

    private final SharedPreferences preferences;

    public ThemePreferences(Context context) {
        preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Save theme mode preference
     */
    public void setThemeMode(int mode) {
        preferences.edit().putInt(KEY_THEME_MODE, mode).apply();
        applyTheme(mode);
    }

    /**
     * Get saved theme mode
     */
    public int getThemeMode() {
        return preferences.getInt(KEY_THEME_MODE, THEME_SYSTEM);
    }

    /**
     * Apply the theme based on mode
     */
    public static void applyTheme(int mode) {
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
    public static String getThemeModeName(Context context, int mode) {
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
}
