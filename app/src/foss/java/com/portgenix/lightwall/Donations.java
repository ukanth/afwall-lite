package com.portgenix.lightwall;

import android.content.Context;

import androidx.preference.PreferenceFragmentCompat;

/** FOSS flavor: no Google Play Billing, so there is nothing to set up or show. */
public final class Donations {
    private Donations() {}

    static void init(Context context) {}

    public static void addPreference(PreferenceFragmentCompat fragment) {}
}
