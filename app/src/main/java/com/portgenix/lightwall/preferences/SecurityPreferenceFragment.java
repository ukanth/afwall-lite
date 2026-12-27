package com.portgenix.lightwall.preferences;

import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.portgenix.lightwall.R;

public class SecurityPreferenceFragment extends PreferenceFragmentCompat {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setSharedPreferencesName("SwitchStatus");

        setPreferencesFromResource(R.xml.security_preferences, rootKey);

        SwitchPreferenceCompat appLockPref = findPreference("app_lock_enabled");
        if (appLockPref != null) {
            appLockPref.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enabling = (boolean) newValue;
                if (enabling) {
                    return checkBiometricAvailability();
                }
                return true;
            });
            updateSummaryWithStatus(appLockPref);
        }
    }

    /**
     * Check if the device supports biometric or device credential authentication.
     * Returns true if authentication is available, false otherwise.
     */
    private boolean checkBiometricAvailability() {
        BiometricManager biometricManager = BiometricManager.from(requireContext());
        int canAuthenticate = biometricManager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);

        switch (canAuthenticate) {
            case BiometricManager.BIOMETRIC_SUCCESS:
                return true;

            case BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE:
                Toast.makeText(requireContext(),
                        R.string.pref_app_lock_no_hardware, Toast.LENGTH_LONG).show();
                return false;

            case BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE:
                Toast.makeText(requireContext(),
                        R.string.pref_app_lock_hw_unavailable, Toast.LENGTH_LONG).show();
                return false;

            case BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED:
                Toast.makeText(requireContext(),
                        R.string.pref_app_lock_none_enrolled, Toast.LENGTH_LONG).show();
                return false;

            default:
                Toast.makeText(requireContext(),
                        R.string.pref_app_lock_unavailable, Toast.LENGTH_LONG).show();
                return false;
        }
    }

    /**
     * Updates the summary to show current device authentication methods.
     */
    private void updateSummaryWithStatus(SwitchPreferenceCompat pref) {
        BiometricManager biometricManager = BiometricManager.from(requireContext());

        boolean hasBiometric = biometricManager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS;
        boolean hasCredential = biometricManager.canAuthenticate(
                BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS;

        if (hasBiometric && hasCredential) {
            pref.setSummary(R.string.pref_app_lock_summary_biometric_and_credential);
        } else if (hasBiometric) {
            pref.setSummary(R.string.pref_app_lock_summary_biometric);
        } else if (hasCredential) {
            pref.setSummary(R.string.pref_app_lock_summary_credential);
        } else {
            pref.setSummary(R.string.pref_app_lock_summary_unavailable);
        }
    }
}
