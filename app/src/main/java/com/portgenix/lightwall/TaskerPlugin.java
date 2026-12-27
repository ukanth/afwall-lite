package com.portgenix.lightwall;

import android.content.Context;
import android.os.Bundle;

/**
 * The Locale/Tasker plugin protocol (also used by MacroDroid, Automate and others) and the
 * contents of a saved action. The host stores the bundle and hands it back on every run.
 */
public final class TaskerPlugin {

    public static final String ACTION_EDIT_SETTING = "com.twofortyfouram.locale.intent.action.EDIT_SETTING";
    public static final String ACTION_FIRE_SETTING = "com.twofortyfouram.locale.intent.action.FIRE_SETTING";
    public static final String EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE";
    public static final String EXTRA_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB";

    static final String KEY_ACTION = "lw_action";
    static final String KEY_PROFILE = "lw_profile";
    static final String KEY_TOKEN = "lw_token";
    static final String KEY_VERSION = "lw_version";
    private static final int VERSION = 1;

    public static final String ACTION_ON = "on";
    public static final String ACTION_OFF = "off";
    /** Profiles are matched by name: ids change when a backup is imported. */
    public static final String ACTION_PROFILE = "profile";

    private TaskerPlugin() {}

    public static Bundle buildBundle(Context context, String action, String profileName) {
        Bundle bundle = new Bundle();
        bundle.putInt(KEY_VERSION, VERSION);
        bundle.putString(KEY_ACTION, action);
        if (profileName != null) bundle.putString(KEY_PROFILE, profileName);
        bundle.putString(KEY_TOKEN, AutomationManager.getToken(context));
        return bundle;
    }

    /** Short description Tasker shows for the saved action. */
    public static String blurb(Context context, String action, String profileName) {
        switch (action) {
            case ACTION_ON:  return context.getString(R.string.tasker_action_on);
            case ACTION_OFF: return context.getString(R.string.tasker_action_off);
            default:         return context.getString(R.string.tasker_action_profile_named, profileName);
        }
    }
}
