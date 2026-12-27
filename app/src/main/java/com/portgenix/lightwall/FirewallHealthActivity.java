package com.portgenix.lightwall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.google.android.material.appbar.MaterialToolbar;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FirewallHealthActivity extends AppCompatActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private int generation;
    private final BroadcastReceiver updates = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_firewall_health);
        MaterialToolbar toolbar = findViewById(R.id.health_toolbar);
        SystemBarInsets.apply(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> finish());
        findViewById(R.id.health_run).setOnClickListener(v -> refresh());
        findViewById(R.id.health_today).setOnClickListener(v ->
                startActivity(new Intent(this, StatisticsActivity.class)));
        Intent battery = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        View link = findViewById(R.id.health_battery_link);
        if (battery.resolveActivity(getPackageManager()) == null) link.setVisibility(View.GONE);
        else link.setOnClickListener(v -> startActivity(battery));
    }

    @Override protected void onStart() {
        super.onStart();
        LocalBroadcastManager.getInstance(this).registerReceiver(updates,
                new IntentFilter(FirewallVpnService.ACTION_STATE_CHANGED));
        refresh();
    }

    @Override protected void onStop() {
        generation++;
        LocalBroadcastManager.getInstance(this).unregisterReceiver(updates);
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void refresh() {
        int request = ++generation;
        FirewallVpnService service = FirewallVpnService.getInstance();
        findViewById(R.id.health_run).setEnabled(false);
        text(R.id.health_checked, getString(R.string.health_checking));
        worker.execute(() -> {
            try {
                Report report = new Report(service);
                runOnUiThread(() -> {
                    if (generation != request) return;
                    if (service != FirewallVpnService.getInstance()) {
                        refresh();
                        return;
                    }
                    render(report);
                    findViewById(R.id.health_run).setEnabled(true);
                });
            } catch (RuntimeException error) {
                android.util.Log.w("FirewallHealth", "Diagnostics unavailable", error);
                runOnUiThread(() -> {
                    if (generation != request) return;
                    findViewById(R.id.health_banner).setBackgroundColor(getColor(R.color.status_off_bg));
                    text(R.id.health_state, getString(R.string.health_unavailable));
                    text(R.id.health_status, getString(R.string.health_read_error));
                    text(R.id.health_checked, getString(R.string.health_unavailable));
                    findViewById(R.id.health_run).setEnabled(true);
                });
            }
        });
    }

    private final class Report {
        final FirewallHealth vpn;
        final FirewallHealth.State state;
        final String selection, applied;
        final boolean wanted, consent, matches, exempt, boot;
        final int today, allowed, blocked;

        Report(FirewallVpnService service) {
            Context context = getApplicationContext();
            Set<Integer> uids = new HashSet<>();
            for (PackageInfo info : getPackageManager().getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
                if (info.applicationInfo != null && MainActivity.hasInternetPermission(info)
                        && info.applicationInfo.uid != android.os.Process.myUid()) {
                    uids.add(info.applicationInfo.uid);
                }
            }
            Calendar start = Calendar.getInstance();
            start.set(Calendar.HOUR_OF_DAY, 0);
            start.set(Calendar.MINUTE, 0);
            start.set(Calendar.SECOND, 0);
            start.set(Calendar.MILLISECOND, 0);
            today = App.getInstance().getLogDao().countBlockedSince(start.getTimeInMillis());
            exempt = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
            boot = getSharedPreferences("SwitchStatus", MODE_PRIVATE).getBoolean("start_on_boot", false);
            wanted = FirewallRecovery.isWanted(context);
            consent = VpnService.prepare(context) == null;
            vpn = service == null ? null : service.snapshot();
            NetworkStateManager manager = new NetworkStateManager(context);
            NetworkStateManager.NetworkType network = manager.getCurrentNetworkType();
            String status = ProfileManager.statusLabel(context, " · ");
            selection = manager.getNetworkTypeString(network) + " · " + status;
            boolean sameProfile = vpn != null && vpn.profileId == ProfileManager.getActiveId(context)
                    && vpn.allowlist == RulePolicy.isAllowlistMode(context);
            applied = vpn == null || vpn.network == null ? null
                    : manager.getNetworkTypeString(vpn.network) + " · " + (sameProfile ? status : vpn.status);
            matches = sameProfile
                    && (network == NetworkStateManager.NetworkType.NONE || network == vpn.network);
            state = FirewallHealth.state(vpn, wanted, consent, matches);
            allowed = vpn == null ? 0 : vpn.countAllowed(uids);
            blocked = uids.size() - allowed;
        }
    }

    private void text(int id, String value) {
        ((TextView) findViewById(id)).setText(value);
    }

    private void label(int id, int resource) { text(id, getString(resource)); }

    private void render(Report r) {
        FirewallHealth vpn = r.vpn;
        boolean open = vpn != null && vpn.open;
        boolean applied = open && r.applied != null && !vpn.refreshFailed;
        int title, hint = 0;
        int color = R.color.status_off_bg;
        switch (r.state) {
            case ACTIVE:
                title = R.string.health_active;
                color = R.color.status_active_bg;
                break;
            case OFF:
                title = R.string.health_off;
                hint = R.string.health_off_hint;
                break;
            case INTERRUPTED:
                title = R.string.health_interrupted;
                hint = R.string.health_interrupted_hint;
                break;
            case STARTING:
                title = R.string.health_starting;
                color = R.color.health_warning;
                break;
            default:
                title = R.string.health_check;
                hint = R.string.health_check_hint;
                color = R.color.health_warning;
        }
        findViewById(R.id.health_banner).setBackgroundColor(getColor(color));
        label(R.id.health_state, title);
        text(R.id.health_status, r.selection);
        String detail = hint == 0 ? "" : getString(hint);
        if (r.applied != null && !r.selection.equals(r.applied)) {
            detail = getString(R.string.health_applied_to, r.applied) + "\n" + detail;
        }
        text(R.id.health_hint, detail.trim());
        findViewById(R.id.health_hint).setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        String dash = getString(R.string.health_unknown);
        text(R.id.health_allowed, applied ? String.valueOf(r.allowed) : dash);
        text(R.id.health_blocked, applied ? String.valueOf(r.blocked) : dash);
        text(R.id.health_temporary, applied ? String.valueOf(vpn.temporary) : dash);
        text(R.id.health_today, getString(R.string.health_today, r.today));
        label(R.id.health_vpn, open ? R.string.health_connected : R.string.health_closed);
        label(R.id.health_reader, vpn != null && vpn.reading ? R.string.health_running : R.string.health_stopped);
        label(R.id.health_routes, open ? R.string.health_configured : R.string.health_unknown);
        label(R.id.health_permission, r.consent ? R.string.health_granted : R.string.health_needed);
        label(R.id.health_rules, !open ? R.string.health_unknown : vpn.refreshFailed ? R.string.health_failed
                : !r.matches ? R.string.health_mismatch : R.string.health_applied);
        label(R.id.health_recovery, !r.wanted ? R.string.health_disabled : vpn == null ? R.string.health_pending
                : vpn.recoveryStart ? R.string.health_restarted : R.string.health_ready);
        label(R.id.health_boot, r.boot ? R.string.health_on : R.string.health_disabled);
        label(R.id.health_battery, r.exempt ? R.string.health_exempt : R.string.health_on);
        findViewById(R.id.health_battery_hint).setVisibility(r.exempt ? View.GONE : View.VISIBLE);
        text(R.id.health_checked, getString(R.string.health_checked,
                DateFormat.getTimeInstance(DateFormat.MEDIUM).format(new Date())));
    }
}
