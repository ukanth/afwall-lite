package com.portgenix.lightwall;

import android.content.Context;
import android.content.Intent;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

/** Play flavor: optional donations through Google Play Billing. */
public final class Donations {
    private static DonationBilling billing;

    private Donations() {}

    static void init(Context context) {
        billing = new DonationBilling(context);
    }

    static DonationBilling getBilling() {
        return billing;
    }

    public static void addPreference(PreferenceFragmentCompat fragment) {
        Preference donate = new Preference(fragment.requireContext());
        donate.setKey("donate");
        donate.setTitle(R.string.donate_title);
        donate.setSummary(R.string.donate_preference_summary);
        donate.setOnPreferenceClickListener(pref -> {
            fragment.startActivity(new Intent(fragment.requireContext(), DonateActivity.class));
            return true;
        });
        fragment.getPreferenceScreen().addPreference(donate);
    }
}
