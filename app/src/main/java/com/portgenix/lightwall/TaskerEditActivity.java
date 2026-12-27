package com.portgenix.lightwall;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import dao.Profile;

/**
 * Tasker plugin config screen: the user picks an action, and the saved action carries this
 * install's automation token (see {@link TaskerFireReceiver}).
 */
public class TaskerEditActivity extends AppCompatActivity {

    private RadioGroup actions;
    private Spinner profileSpinner;
    private final List<String> profileNames = new ArrayList<>();
    private String initialProfile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tasker_edit);
        MaterialToolbar toolbar = findViewById(R.id.tasker_toolbar);
        SystemBarInsets.apply(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);

        actions = findViewById(R.id.tasker_actions);
        profileSpinner = findViewById(R.id.tasker_profile_spinner);
        actions.setOnCheckedChangeListener((group, id) -> updateProfileViews());

        // Editing an existing action: preselect what it does
        Bundle previous = getIntent().getBundleExtra(TaskerPlugin.EXTRA_BUNDLE);
        String previousAction = previous != null ? previous.getString(TaskerPlugin.KEY_ACTION) : null;
        initialProfile = previous != null ? previous.getString(TaskerPlugin.KEY_PROFILE) : null;
        actions.check(TaskerPlugin.ACTION_OFF.equals(previousAction) ? R.id.tasker_off
                : TaskerPlugin.ACTION_PROFILE.equals(previousAction) ? R.id.tasker_profile
                : R.id.tasker_on);

        findViewById(R.id.tasker_cancel).setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        findViewById(R.id.tasker_save).setOnClickListener(v -> save());
        findViewById(R.id.tasker_allow).setOnClickListener(v -> {
            AutomationManager.setEnabled(this, true);
            updateNotice();
        });

        updateNotice();
        loadProfiles();
    }

    /** Explains why the action can't run while automation is off. */
    private void updateNotice() {
        View notice = findViewById(R.id.tasker_notice);
        TextView text = findViewById(R.id.tasker_notice_text);
        boolean enabled = AutomationManager.isEnabled(this);
        notice.setVisibility(enabled ? View.GONE : View.VISIBLE);
        text.setText(R.string.tasker_automation_off);
        findViewById(R.id.tasker_save).setEnabled(enabled);
    }

    private void loadProfiles() {
        Executors.newSingleThreadExecutor().execute(() -> {
            List<String> names = new ArrayList<>();
            if (ProfileManager.isEnabled(this)) {
                ProfileManager.ensureDefault(this);
                for (Profile p : ProfileManager.list()) names.add(p.name);
            }
            runOnUiThread(() -> {
                profileNames.clear();
                profileNames.addAll(names);
                ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                        android.R.layout.simple_spinner_item, profileNames);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                profileSpinner.setAdapter(adapter);
                int index = initialProfile != null ? indexOfName(initialProfile) : -1;
                if (index >= 0) profileSpinner.setSelection(index);
                updateProfileViews();
            });
        });
    }

    private int indexOfName(String name) {
        for (int i = 0; i < profileNames.size(); i++) {
            if (profileNames.get(i).equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    private void updateProfileViews() {
        boolean profilesAvailable = !profileNames.isEmpty();
        findViewById(R.id.tasker_profile).setEnabled(profilesAvailable);
        findViewById(R.id.tasker_profiles_off).setVisibility(profilesAvailable ? View.GONE : View.VISIBLE);
        boolean profileChosen = actions.getCheckedRadioButtonId() == R.id.tasker_profile;
        profileSpinner.setVisibility(profilesAvailable && profileChosen ? View.VISIBLE : View.GONE);
        if (!profilesAvailable && profileChosen) actions.check(R.id.tasker_on);
    }

    private void save() {
        int checked = actions.getCheckedRadioButtonId();
        String action = checked == R.id.tasker_off ? TaskerPlugin.ACTION_OFF
                : checked == R.id.tasker_profile ? TaskerPlugin.ACTION_PROFILE
                : TaskerPlugin.ACTION_ON;
        String profile = TaskerPlugin.ACTION_PROFILE.equals(action)
                ? (String) profileSpinner.getSelectedItem() : null;
        if (TaskerPlugin.ACTION_PROFILE.equals(action) && profile == null) return;

        setResult(RESULT_OK, new Intent()
                .putExtra(TaskerPlugin.EXTRA_BUNDLE, TaskerPlugin.buildBundle(this, action, profile))
                .putExtra(TaskerPlugin.EXTRA_BLURB, TaskerPlugin.blurb(this, action, profile)));
        finish();
    }
}
