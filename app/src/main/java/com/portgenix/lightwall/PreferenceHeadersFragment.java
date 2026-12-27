package com.portgenix.lightwall;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class PreferenceHeadersFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, 
                            @Nullable ViewGroup container, 
                            @Nullable Bundle savedInstanceState) {
        RecyclerView recyclerView = new RecyclerView(requireContext());
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        
        List<PreferenceHeader> headers = createHeaders();
        PreferenceHeaderAdapter adapter = new PreferenceHeaderAdapter(headers, header -> {
            // Navigate to the fragment
            try {
                Fragment fragment = (Fragment) Class.forName(header.fragment).newInstance();
                requireActivity().getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.settings_container, fragment)
                        .addToBackStack(null)
                        .commit();
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        recyclerView.setAdapter(adapter);
        
        return recyclerView;
    }
    
    private List<PreferenceHeader> createHeaders() {
        List<PreferenceHeader> headers = new ArrayList<>();
        
        headers.add(new PreferenceHeader(
            getString(R.string.pref_header_ui_title),
            getString(R.string.pref_header_ui_summary),
            0,
            "com.portgenix.lightwall.preferences.UIPreferenceFragment"
        ));
        
        headers.add(new PreferenceHeader(
            getString(R.string.pref_header_rules_title),
            getString(R.string.pref_header_rules_summary),
            0,
            "com.portgenix.lightwall.preferences.RulesPreferenceFragment"
        ));
        
        headers.add(new PreferenceHeader(
            getString(R.string.pref_header_notifications_title),
            getString(R.string.pref_header_notifications_summary),
            0,
            "com.portgenix.lightwall.preferences.NotificationPreferenceFragment"
        ));
        
        headers.add(new PreferenceHeader(
            getString(R.string.pref_header_security_title),
            getString(R.string.pref_header_security_summary),
            0,
            "com.portgenix.lightwall.preferences.SecurityPreferenceFragment"
        ));
        
        headers.add(new PreferenceHeader(
            getString(R.string.pref_header_system_title),
            getString(R.string.pref_header_system_summary),
            0,
            "com.portgenix.lightwall.preferences.SystemPreferenceFragment"
        ));

        headers.add(new PreferenceHeader(
            getString(R.string.pref_category_about),
            getString(R.string.pref_version_title) + " " + BuildConfig.VERSION_NAME,
            0,
            "com.portgenix.lightwall.preferences.AboutPreferenceFragment"
        ));

        return headers;
    }
}
