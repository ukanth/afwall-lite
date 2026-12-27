package com.portgenix.lightwall.preferences;

import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.portgenix.lightwall.BuildConfig;
import com.portgenix.lightwall.Donations;
import com.portgenix.lightwall.R;

public class AboutPreferenceFragment extends PreferenceFragmentCompat {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.about_preferences, rootKey);

        Preference version = findPreference("version");
        if (version != null) {
            version.setSummary(BuildConfig.VERSION_NAME);
        }
        Donations.addPreference(this);
    }
}
