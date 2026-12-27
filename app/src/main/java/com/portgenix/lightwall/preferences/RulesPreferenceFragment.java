package com.portgenix.lightwall.preferences;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.portgenix.lightwall.DnsSetting;
import com.portgenix.lightwall.FirewallVpnService;
import com.portgenix.lightwall.ProfileManager;
import com.portgenix.lightwall.ProfilesActivity;
import com.portgenix.lightwall.R;

import java.util.concurrent.Executors;

import dao.Profile;

public class RulesPreferenceFragment extends PreferenceFragmentCompat {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Use custom SharedPreferences file name
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setSharedPreferencesName("SwitchStatus");

        setPreferencesFromResource(R.xml.rules_preferences, rootKey);

        setUpDns();

        SwitchPreferenceCompat profiles = findPreference(ProfileManager.PREF_ENABLED);
        Preference manage = findPreference("manage_profiles");
        if (profiles == null || manage == null) return;

        profiles.setOnPreferenceChangeListener((pref, value) -> {
            Context context = requireContext().getApplicationContext();
            if ((Boolean) value) {
                Executors.newSingleThreadExecutor().execute(() -> {
                    ProfileManager.ensureDefault(context);
                    // Runs after the preference is stored, so the label includes the profile
                    new android.os.Handler(android.os.Looper.getMainLooper())
                            .post(() -> ProfileManager.notifyStatusViews(context));
                });
                return true;
            }
            confirmDisable(profiles);
            return false; // turned off once the fallback to Default is done
        });

        manage.setOnPreferenceClickListener(pref -> {
            startActivity(new Intent(requireContext(), ProfilesActivity.class));
            return true;
        });
    }

    private void setUpDns() {
        ListPreference mode = findPreference(DnsSetting.PREF_MODE);
        EditTextPreference custom = findPreference(DnsSetting.PREF_CUSTOM);
        if (mode == null || custom == null) return;

        mode.setSummaryProvider(pref -> DnsSetting.MODE_NETWORK.equals(mode.getValue())
                ? getString(R.string.pref_dns_network_summary) : mode.getEntry());
        custom.setSummaryProvider(pref -> {
            String address = DnsSetting.normalize(custom.getText());
            return address != null ? address : getString(R.string.pref_dns_custom_unset);
        });
        custom.setVisible(DnsSetting.MODE_CUSTOM.equals(mode.getValue()));
        custom.setOnBindEditTextListener(field -> {
            field.setInputType(InputType.TYPE_CLASS_PHONE); // digits and dots
            field.setSingleLine();
            field.selectAll();
        });

        mode.setOnPreferenceChangeListener((pref, value) -> {
            boolean isCustom = DnsSetting.MODE_CUSTOM.equals(value);
            custom.setVisible(isCustom);
            if (isCustom && DnsSetting.normalize(custom.getText()) == null) {
                // Ignored while this list's own dialog is still closing, so wait for that
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (isResumed()) getPreferenceManager().showDialog(custom);
                });
            }
            applyOnceStored();
            return true;
        });
        custom.setOnPreferenceChangeListener((pref, value) -> {
            String address = DnsSetting.normalize((String) value);
            if (address == null) {
                Toast.makeText(requireContext(), R.string.pref_dns_custom_invalid, Toast.LENGTH_LONG).show();
                return false;
            }
            applyOnceStored();
            return true;
        });
    }

    /** Change listeners run before the value is stored, so let the running firewall reload after. */
    private void applyOnceStored() {
        Context context = requireContext().getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (!FirewallVpnService.isRunning()) return;
            context.startService(new Intent(context, FirewallVpnService.class)
                    .setAction(FirewallVpnService.ACTION_REFRESH_RULES));
        });
    }

    /** Turning profiles off falls back to Default; confirm when that changes the rules. */
    private void confirmDisable(SwitchPreferenceCompat profiles) {
        Context context = requireContext().getApplicationContext();
        Executors.newSingleThreadExecutor().execute(() -> {
            Profile active = ProfileManager.ensureDefault(context);
            Profile fallback = null;
            for (Profile p : ProfileManager.list()) {
                if (ProfileManager.isDefault(context, p)) fallback = p;
            }
            String defaultName = fallback != null ? fallback.name : "";
            boolean alreadyDefault = ProfileManager.isDefault(context, active);
            if (alreadyDefault) {
                ProfileManager.disable(context);
                if (isAdded()) requireActivity().runOnUiThread(() -> profiles.setChecked(false));
                return;
            }
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.profiles_disable_title)
                    .setMessage(getString(R.string.profiles_disable_message, defaultName))
                    .setPositiveButton(R.string.profiles_disable_confirm, (d, w) ->
                            Executors.newSingleThreadExecutor().execute(() -> {
                                ProfileManager.disable(context);
                                if (isAdded()) requireActivity().runOnUiThread(() -> profiles.setChecked(false));
                            }))
                    .setNegativeButton(R.string.cancel, null)
                    .show());
        });
    }
}
