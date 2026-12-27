package com.portgenix.lightwall;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;

public class Settings extends AppCompatActivity {

    private MaterialSwitch switchVPN;
    private MaterialSwitch switchLAN;
    private MaterialSwitch switchRoam;
    private MaterialSwitch switchNotifyBlocks;
    private MaterialSwitch switchNotifyAlerts;
    private MaterialSwitch switchStartOnBoot;
    private MaterialSwitch switchShowUid;
    private MaterialSwitch switchShowSystemApps;
    private SharedPreferences sharedPreferences;
    private NotificationHelper notificationHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.settings);

        MaterialToolbar toolbar = findViewById(R.id.settings_toolbar);
        SystemBarInsets.apply(((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        setSupportActionBar(toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }

        initializeViews();
        loadSettings();
        setupListeners();
    }

    private void initializeViews() {
        switchVPN = findViewById(R.id.switch_vpn);  // May be null if hidden in layout
        switchLAN = findViewById(R.id.switch_lan);
        switchRoam = findViewById(R.id.switch_roam);
        switchNotifyBlocks = findViewById(R.id.switch_notify_blocks);
        switchNotifyAlerts = findViewById(R.id.switch_notify_alerts);
        switchStartOnBoot = findViewById(R.id.switch_start_on_boot);
        switchShowUid = findViewById(R.id.switch_show_uid);
        switchShowSystemApps = findViewById(R.id.switch_show_system_apps);
        sharedPreferences = getSharedPreferences("SwitchStatus", MODE_PRIVATE);
        notificationHelper = new NotificationHelper(this);
    }

    private void loadSettings() {
        boolean switchVPNStatus = sharedPreferences.getBoolean("switch_vpn", false);
        boolean switchLANStatus = sharedPreferences.getBoolean("switch_lan", false);
        boolean switchRoamStatus = sharedPreferences.getBoolean("switch_roam", false);

        if (switchVPN != null) {
            switchVPN.setChecked(switchVPNStatus);
        }
        switchLAN.setChecked(switchLANStatus);
        switchRoam.setChecked(switchRoamStatus);

        switchNotifyBlocks.setChecked(notificationHelper.isBlockNotificationsEnabled());
        switchNotifyAlerts.setChecked(notificationHelper.isAlertNotificationsEnabled());
        switchStartOnBoot.setChecked(sharedPreferences.getBoolean("start_on_boot", false));
        switchShowUid.setChecked(sharedPreferences.getBoolean("show_uid", false));
        switchShowSystemApps.setChecked(sharedPreferences.getBoolean("show_system_apps", true));
    }

    private void setupListeners() {
        if (switchVPN != null) {
            switchVPN.setOnCheckedChangeListener((buttonView, isChecked) -> {
                updateSwitchStatus("switch_vpn", isChecked);
            });
        }

        switchLAN.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateSwitchStatus("switch_lan", isChecked);
        });

        switchRoam.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateSwitchStatus("switch_roam", isChecked);
        });

        switchNotifyBlocks.setOnCheckedChangeListener((buttonView, isChecked) -> {
            notificationHelper.setBlockNotificationsEnabled(isChecked);
        });

        switchNotifyAlerts.setOnCheckedChangeListener((buttonView, isChecked) -> {
            notificationHelper.setAlertNotificationsEnabled(isChecked);
        });

        switchStartOnBoot.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateSwitchStatus("start_on_boot", isChecked);
        });

        switchShowUid.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateSwitchStatus("show_uid", isChecked);
        });

        switchShowSystemApps.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateSwitchStatus("show_system_apps", isChecked);
        });
    }

    private void updateSwitchStatus(String switchKey, boolean isChecked) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putBoolean(switchKey, isChecked);
        editor.apply();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
