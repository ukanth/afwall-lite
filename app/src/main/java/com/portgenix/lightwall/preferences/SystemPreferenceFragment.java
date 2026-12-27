package com.portgenix.lightwall.preferences;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.portgenix.lightwall.AutomationManager;
import com.portgenix.lightwall.R;

public class SystemPreferenceFragment extends PreferenceFragmentCompat {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Use custom SharedPreferences file name
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setSharedPreferencesName("SwitchStatus");
        
        setPreferencesFromResource(R.xml.system_preferences, rootKey);

        SwitchPreferenceCompat automation = findPreference(AutomationManager.PREF_ENABLED);
        Preference resetKey = findPreference("automation_reset_key");
        if (automation == null || resetKey == null) return;

        automation.setOnPreferenceChangeListener((pref, value) -> {
            if ((Boolean) value) AutomationManager.getToken(requireContext());
            return true;
        });

        resetKey.setOnPreferenceClickListener(pref -> {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.pref_automation_reset_title)
                    .setMessage(R.string.automation_reset_message)
                    .setPositiveButton(R.string.automation_reset_confirm, (d, w) -> {
                        AutomationManager.resetToken(requireContext());
                        Toast.makeText(requireContext(), R.string.automation_reset_done,
                                Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        // The plugin config screen can turn automation on while this screen is open
        SwitchPreferenceCompat automation = findPreference(AutomationManager.PREF_ENABLED);
        if (automation != null) automation.setChecked(AutomationManager.isEnabled(requireContext()));
    }
}
