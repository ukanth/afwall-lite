package com.portgenix.lightwall;

import static com.portgenix.lightwall.FirewallVpnService.isRunning;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import java.util.Collections;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;
import androidx.appcompat.widget.SearchView;
import android.widget.Button;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dao.AppDao;
import dao.Apps;
import dao.Connectivity;
import dao.ConnectivityDao;

public class MainActivity extends AppCompatActivity implements OnAppPermissionChangeListener, RadioGroup.OnCheckedChangeListener {

    private static final String TAG = "MainActivity";

    private ListView listView;
    private AppListAdapter listAdapter;
    private Toolbar toolbar;
    private RadioGroup appFilterGroup;
    private FloatingActionButton fabApply;
    private TextView statusBar;
    private View emptyState;
    private View loadingState;
    private com.google.android.material.progressindicator.LinearProgressIndicator loadingProgress;
    private TextView loadingText;

    private AppDao appDao;
    private ConnectivityDao connectivityDao;
    private SharedPreferences sharedPreferences;
    private NetworkStateManager networkStateManager;
    private PreferencesManager preferencesManager;

    private List<AppInfo> appInfoList = new ArrayList<>();
    private List<AppInfo> filteredAppList = new ArrayList<>();
    private Set<String> modifiedApps = new HashSet<>();
    private ExecutorService executorService;

    private boolean appsLoaded = false; // false until the first loadApps() finishes
    private int currentFilter = -1; // -1: All, 0: System, 1: User
    private int currentSortType = 0;  // 0=Name, 1=LastUpdate, 2=UID
    private String currentSearchQuery = ""; // active search query
    private boolean lastShowSystemAppsValue = true; // Track preference changes
    private boolean isAllowlistMode = true; // true = allowlist (default), false = denylist
    private View profileRow;
    private TextView profileRowText;
    // Profile the list was last loaded for; a change elsewhere (settings, manage screen) reloads
    private int seenRuleRevision = NotificationActionReceiver.savedRuleRevision;

    private void refreshNotificationEdits() {
        if (seenRuleRevision != NotificationActionReceiver.savedRuleRevision && modifiedApps.isEmpty()) {
            seenRuleRevision = NotificationActionReceiver.savedRuleRevision;
            loadApps();
        }
    }

    private long loadedProfileId = Long.MIN_VALUE;
    private String activeProfileName = "";

    // App lock / biometric authentication
    private View lockOverlay;
    private boolean isAuthenticated = false;
    static final String REVIEW_BLOCKS = "com.portgenix.lightwall.REVIEW_BLOCKS";
    private AlertDialog reviewDialog;

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private void openReviewIfRequested() {
        if (!REVIEW_BLOCKS.equals(getIntent().getAction())) return;
        getIntent().setAction(null);
        FirewallVpnService service = FirewallVpnService.getInstance();
        if (service == null) return;
        if (reviewDialog != null) reviewDialog.dismiss();
        List<BlockAlerts.Card> cards = service.blockAlerts().review();
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.block_review)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.view_app_logs, (dialog, which) ->
                        startActivity(new Intent(this, LogViewerActivity.class)));
        if (cards.isEmpty()) {
            builder.setMessage(R.string.block_empty);
        } else {
            String[] rows = new String[cards.size()];
            for (int i = 0; i < cards.size(); i++) {
                BlockAlerts.Card card = cards.get(i);
                rows[i] = getString(R.string.block_row, card.name, card.count);
            }
            builder.setItems(rows, (dialog, index) -> showBlockActions(service, cards.get(index)));
        }
        reviewDialog = builder.show();
    }

    private void showBlockActions(FirewallVpnService service, BlockAlerts.Card card) {
        Intent logs = new Intent(this, LogViewerActivity.class);
        if (!card.known()) {
            startActivity(logs);
            return;
        }
        logs.putExtra("filter_package", card.key);
        String[] labels = {getString(R.string.block_five), getString(R.string.block_allow_networks),
                getString(R.string.block_mute), getString(R.string.view_app_logs)};
        String[] actions = {"five", "allow", "mute"};
        reviewDialog = new AlertDialog.Builder(this)
                .setTitle(card.name + "\n" + card.key)
                .setItems(labels, (dialog, index) -> {
                    if (index == 3) {
                        startActivity(logs);
                    } else if (FirewallVpnService.getInstance() == service
                            && (!preferencesManager.isAppLockEnabled() || isAuthenticated)) {
                        service.blockAlerts().apply(card.target(actions[index]), service, true);
                        listView.removeCallbacks(temporaryTick);
                        temporaryTick.run();
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    // The service re-applies rules on its own (network change, new app): keep the status current
    private final BroadcastReceiver firewallStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateStatusBar();
            refreshListAdapter();
            invalidateOptionsMenu();
            refreshNotificationEdits();
            updateProfileRow(); // the profile may have been switched by automation
        }
    };

    private final ActivityResultLauncher<Intent> vpnConsentLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) launchFirewallService();
                else onVpnConsentRefused();
            });

    private final ActivityResultLauncher<String> exportRulesLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"),
                    uri -> { if (uri != null) exportRules(uri); });

    private final ActivityResultLauncher<String[]> importRulesLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(),
                    uri -> { if (uri != null) importRules(uri); });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initializeViews();
        setupToolbar();
        setupDatabase();
        setupWindowInsets();

        // Show lock overlay immediately if app lock is enabled (prevents content flash)
        if (preferencesManager.isAppLockEnabled()) {
            showLockOverlay();
        }

        setupListeners();
        setupBackPressedHandler();
        updateHeaderIconsVisibility();
        
        // Defer app loading to allow UI to render first
        // This significantly improves perceived startup time
        // Use post() instead of postDelayed() to ensure layout is complete before setRefreshing()
        listView.post(this::loadApps);

        // Request notification permission on Android 13+
        checkAndRequestPermissions();

        // Initial status update
        updateStatusBar();
    }

    private void initializeViews() {
        toolbar = findViewById(R.id.main_toolbar);
        listView = findViewById(R.id.listview);
        appFilterGroup = findViewById(R.id.appFilterGroup);
        fabApply = findViewById(R.id.fab_apply);
        statusBar = findViewById(R.id.status_bar);
        statusBar.setOnClickListener(v -> startActivity(new Intent(this, FirewallHealthActivity.class)));
        profileRow = findViewById(R.id.profile_row);
        profileRowText = findViewById(R.id.profile_row_text);
        profileRow.setOnClickListener(v -> showProfileMenu());
        emptyState = findViewById(R.id.empty_state);
        loadingState = findViewById(R.id.loading_state);
        loadingProgress = findViewById(R.id.loading_progress);
        loadingText = findViewById(R.id.loading_text);
        lockOverlay = findViewById(R.id.lock_overlay);

        executorService = Executors.newSingleThreadExecutor();

        // Setup unlock button
        View btnUnlock = findViewById(R.id.btn_unlock);
        if (btnUnlock != null) {
            btnUnlock.setOnClickListener(v -> showBiometricPrompt());
        }
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
    }

    /**
     * Handle window insets programmatically instead of fitsSystemWindows="true".
     * This avoids OEM-specific quirks with inset dispatch (e.g., some Motorola ROMs)
     * that can cause layout gaps.
     */
    private void setupWindowInsets() {
        View mainLayout = findViewById(R.id.mainlayout);
        ViewCompat.setOnApplyWindowInsetsListener(mainLayout, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void setupDatabase() {
        appDao = App.getInstance().getAppDao();
        connectivityDao = App.getInstance().getConnectivityDao();
        sharedPreferences = getSharedPreferences("SwitchStatus", MODE_PRIVATE);
        networkStateManager = new NetworkStateManager(this);
        preferencesManager = new PreferencesManager(this);
        
        // Initialize tracking values
        lastShowSystemAppsValue = sharedPreferences.getBoolean("show_system_apps", true);
        isAllowlistMode = sharedPreferences.getBoolean("allowlist_mode", true);
    }

    private void updateHeaderIconsVisibility() {
        // Update header icons based on settings
        ImageView imgLan = findViewById(R.id.img_lan);
        ImageView imgRoam = findViewById(R.id.img_roam);
        ImageView imgVpn = findViewById(R.id.img_vpn);

        if (preferencesManager.isLanEnabled()) {
            if (imgLan != null) imgLan.setVisibility(View.VISIBLE);
        } else {
            if (imgLan != null) imgLan.setVisibility(View.GONE);
        }

        if (preferencesManager.isRoamEnabled()) {
            if (imgRoam != null) imgRoam.setVisibility(View.VISIBLE);
        } else {
            if (imgRoam != null) imgRoam.setVisibility(View.GONE);
        }

        // VPN removed for now
        if (imgVpn != null) imgVpn.setVisibility(View.GONE);
        
        // Update filter options visibility based on preferences
        updateFilterOptionsVisibility();
    }
    
    private void updateFilterOptionsVisibility() {
        boolean showFilterOptions = sharedPreferences.getBoolean("show_filter_options", true);
        boolean showSystemApps = sharedPreferences.getBoolean("show_system_apps", true);

        // Hide/show entire filter options section
        View filterSection = findViewById(R.id.filerOption);
        if (filterSection != null) {
            filterSection.setVisibility(showFilterOptions ? View.VISIBLE : View.GONE);

            // If filter section is hidden, make sure we show all apps
            if (!showFilterOptions) {
                currentFilter = -1;
                refreshFilteredList();
            }
        }

        // If filter options are shown, manage individual filter visibility
        if (showFilterOptions) {
            // Hide/show System filter option based on preference
            RadioButton systemFilter = findViewById(R.id.rpkg_sys);
            if (systemFilter != null) {
                systemFilter.setVisibility(showSystemApps ? View.VISIBLE : View.GONE);

                // If System filter is selected but now hidden, switch to All
                if (!showSystemApps && systemFilter.isChecked()) {
                    RadioButton allFilter = findViewById(R.id.rpkg_all);
                    if (allFilter != null) {
                        allFilter.setChecked(true);
                    }
                }
            }
        }
    }

    private void setupListeners() {
        // Filter radio group listener
        if (appFilterGroup != null) {
            appFilterGroup.setOnCheckedChangeListener(this);
        }

        // FAB click listener - Apply all changes (with confirmation #6)
        if (fabApply != null) {
            fabApply.setOnClickListener(v -> showApplyConfirmation());
        }

        // Network type icon click listeners - toggle ALL checkboxes
        View wifiIcon = findViewById(R.id.img_wifi);
        if (wifiIcon != null) wifiIcon.setOnClickListener(v -> toggleAllAppsForNetwork("wifi"));
        
        View dataIcon = findViewById(R.id.img_3g);
        if (dataIcon != null) dataIcon.setOnClickListener(v -> toggleAllAppsForNetwork("data"));

        View lanIcon = findViewById(R.id.img_lan);
        if (lanIcon != null) lanIcon.setOnClickListener(v -> toggleAllAppsForNetwork("lan"));

        View roamIcon = findViewById(R.id.img_roam);
        if (roamIcon != null) roamIcon.setOnClickListener(v -> toggleAllAppsForNetwork("roam"));

        // Long-press on app row (#5)
        setupBulkSelection();
    }

    /** Long-press starts multi-select; the action bar applies one decision to every selected app. */
    private void setupBulkSelection() {
        listView.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE_MODAL);
        listView.setMultiChoiceModeListener(new AbsListView.MultiChoiceModeListener() {
            @Override
            public void onItemCheckedStateChanged(android.view.ActionMode mode, int position, long id, boolean checked) {
                int count = listView.getCheckedItemCount();
                mode.setTitle(getString(R.string.bulk_selected_count, count));
                List<AppInfo> selected = count == 1 ? getCheckedApps() : java.util.Collections.emptyList();
                mode.getMenu().findItem(R.id.bulk_temporary).setVisible(selected.size() == 1
                        && selected.get(0).getUid() != android.os.Process.myUid());
                mode.getMenu().findItem(R.id.bulk_details).setVisible(count == 1);
                refreshListAdapter();
            }

            @Override
            public boolean onCreateActionMode(android.view.ActionMode mode, Menu menu) {
                mode.getMenuInflater().inflate(R.menu.menu_bulk, menu);
                return true;
            }

            @Override
            public boolean onPrepareActionMode(android.view.ActionMode mode, Menu menu) {
                return false;
            }

            @Override
            public boolean onActionItemClicked(android.view.ActionMode mode, MenuItem item) {
                int itemId = item.getItemId();
                if (itemId == R.id.bulk_select_all) {
                    for (int i = 0; i < filteredAppList.size(); i++) listView.setItemChecked(i, true);
                    return true;
                }
                List<AppInfo> selected = getCheckedApps();
                if (itemId == R.id.bulk_temporary && selected.size() == 1) {
                    mode.finish();
                    showTemporaryAccess(selected.get(0));
                    return true;
                }
                if (itemId == R.id.bulk_allow || itemId == R.id.bulk_block) {
                    for (AppInfo app : selected) setAllNetworks(app, itemId == R.id.bulk_allow);
                    refreshListAdapter();
                    updateFabVisibility();
                    mode.finish();
                    return true;
                } else if (itemId == R.id.bulk_details && selected.size() == 1) {
                    mode.finish();
                    showAppContextMenu(selected.get(0));
                    return true;
                }
                return false;
            }

            @Override
            public void onDestroyActionMode(android.view.ActionMode mode) {
                refreshListAdapter();
            }
        });
    }

    private List<AppInfo> getCheckedApps() {
        List<AppInfo> result = new ArrayList<>();
        android.util.SparseBooleanArray checked = listView.getCheckedItemPositions();
        for (int i = 0; i < checked.size(); i++) {
            int position = checked.keyAt(i);
            if (checked.valueAt(i) && position < filteredAppList.size()) {
                result.add(filteredAppList.get(position));
            }
        }
        return result;
    }

    /** Allow or block on every network; the checkbox meaning depends on the mode. */
    private void setAllNetworks(AppInfo app, boolean allow) {
        boolean checked = isAllowlistMode == allow;
        app.setWifiEnabled(checked);
        app.setDataEnabled(checked);
        app.setLanEnabled(checked);
        app.setRoamEnabled(checked);
        app.setVpnEnabled(checked);
        modifiedApps.add(app.getPackageName());
    }

    /**
     * Update the status bar (#1) and toolbar subtitle (#8)
     */
    /**
     * Shows the active profile under the status bar when profiles are enabled. If the active
     * profile (or the mode) changed outside this screen, reload the list for the new rules.
     */
    private void updateProfileRow() {
        executorService.execute(() -> {
            boolean enabled = ProfileManager.isEnabled(this);
            dao.Profile active = enabled ? ProfileManager.ensureDefault(this) : null;
            long activeId = ProfileManager.getActiveId(this);
            boolean allowlist = RulePolicy.isAllowlistMode(this);
            runOnUiThread(() -> {
                profileRow.setVisibility(enabled ? View.VISIBLE : View.GONE);
                if (active != null) {
                    activeProfileName = active.name;
                    profileRowText.setText(getString(R.string.profile_row_label, active.name));
                }
                boolean changed = loadedProfileId != Long.MIN_VALUE
                        && (activeId != loadedProfileId || allowlist != isAllowlistMode);
                // Edits made under another profile must not be applied to this one
                boolean staleEdits = loadedProfileId > 0 && activeId != loadedProfileId
                        && !modifiedApps.isEmpty();
                loadedProfileId = activeId;
                if (staleEdits) {
                    synchronized (modifiedApps) {
                        modifiedApps.clear();
                    }
                    updateFabVisibility();
                    Toast.makeText(this, R.string.profile_changed_edits_discarded,
                            Toast.LENGTH_LONG).show();
                }
                if (changed && modifiedApps.isEmpty()) onProfileChanged();
            });
        });
    }

    /** Rules and mode were replaced: refresh everything that shows them. */
    private void onProfileChanged() {
        isAllowlistMode = RulePolicy.isAllowlistMode(this);
        invalidateOptionsMenu();
        updateStatusBar();
        loadApps();
    }

    private void showProfileMenu() {
        executorService.execute(() -> {
            List<dao.Profile> profiles = ProfileManager.list();
            long activeId = ProfileManager.getActiveId(this);
            boolean activeAllowlist = RulePolicy.isAllowlistMode(this);
            runOnUiThread(() -> {
                android.widget.PopupMenu menu = new android.widget.PopupMenu(this, profileRow);
                for (int i = 0; i < profiles.size(); i++) {
                    dao.Profile p = profiles.get(i);
                    boolean allowlist = p.id == activeId ? activeAllowlist : p.allowlist;
                    menu.getMenu().add(0, i, i, getString(R.string.profile_menu_item, p.name,
                                    getString(allowlist ? R.string.allowlist : R.string.denylist)))
                            .setCheckable(true).setChecked(p.id == activeId);
                }
                menu.getMenu().setGroupCheckable(0, true, true);
                menu.getMenu().add(1, profiles.size(), profiles.size(), R.string.profiles_manage_ellipsis);
                menu.setOnMenuItemClickListener(item -> {
                    if (item.getGroupId() == 1) {
                        startActivity(new Intent(this, ProfilesActivity.class));
                    } else {
                        dao.Profile target = profiles.get(item.getItemId());
                        if (target.id != activeId) requestProfileSwitch(target);
                    }
                    return true;
                });
                menu.show();
            });
        });
    }

    /** Unsaved checkbox edits belong to the current profile: apply or drop them first. */
    private void requestProfileSwitch(dao.Profile target) {
        if (modifiedApps.isEmpty()) {
            switchProfile(target);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_switch_unsaved_title)
                .setMessage(getString(R.string.profile_switch_unsaved_message,
                        activeProfileName, target.name))
                .setPositiveButton(R.string.profile_switch_apply, (d, w) -> {
                    saveAllChanges(); // queued on executorService, so it lands before the switch
                    switchProfile(target);
                })
                .setNeutralButton(R.string.profile_switch_discard, (d, w) -> {
                    synchronized (modifiedApps) {
                        modifiedApps.clear();
                    }
                    updateFabVisibility();
                    switchProfile(target);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void switchProfile(dao.Profile target) {
        executorService.execute(() -> {
            ProfileManager.switchTo(this, target.id);
            runOnUiThread(() -> {
                loadedProfileId = target.id;
                activeProfileName = target.name;
                profileRowText.setText(getString(R.string.profile_row_label, target.name));
                onProfileChanged();
                Toast.makeText(this, getString(R.string.profile_switched, target.name),
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void updateStatusBar() {
        if (statusBar == null) return;

        if (isRunning()) {
            String networkName = networkStateManager.getNetworkTypeString();
            String modeLabel = isAllowlistMode
                ? getString(R.string.status_mode_allowlist)
                : getString(R.string.status_mode_denylist);
            statusBar.setText(getString(R.string.status_active_network, networkName) + " \u00B7 " + modeLabel);
            statusBar.setBackgroundColor(getColor(R.color.status_active_bg));
            statusBar.setTextColor(getColor(R.color.status_active_text));
        } else {
            statusBar.setText(R.string.status_off);
            statusBar.setBackgroundColor(getColor(R.color.status_off_bg));
            statusBar.setTextColor(getColor(R.color.status_off_text));
        }
    }

    /**
     * Show confirmation dialog before applying rules (#6)
     */
    private void showApplyConfirmation() {
        int count;
        synchronized (modifiedApps) {
            count = modifiedApps.size();
        }
        if (count == 0) {
            Toast.makeText(this, R.string.no_changes_to_save, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.confirm_apply_title)
            .setMessage(getString(R.string.confirm_apply_message, count))
            .setPositiveButton(R.string.apply, (d, w) -> saveAllChanges())
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    /**
     * Show context menu on long-press (#5)
     */
    private void showTemporaryAccess(AppInfo app) {
        FirewallVpnService service = FirewallVpnService.getInstance();
        if (service == null) {
            android.widget.Toast.makeText(this, R.string.temporary_start, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        int uid = app.getUid();
        String title = getString(R.string.temporary_title, app.getAppName());
        String[] actions = {getString(R.string.temporary_allow), getString(R.string.temporary_block),
                getString(R.string.temporary_end)};
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(service.temporary.get(uid) == null ? java.util.Arrays.copyOf(actions, 2) : actions,
                        (dialog, action) -> {
                    if (service != FirewallVpnService.getInstance()) return;
                    if (action == 2) {
                        service.setTemporary(uid, null);
                        refreshListAdapter();
                        return;
                    }
                    new AlertDialog.Builder(this).setTitle(actions[action])
                            .setItems(R.array.temporary_durations, (picker, index) -> {
                                if (service != FirewallVpnService.getInstance()) return;
                                service.setTemporary(uid, new TemporaryRules.Rule(action == 0,
                                        TemporaryRules.Duration.values()[index], android.os.SystemClock.elapsedRealtime()));
                                listView.removeCallbacks(temporaryTick);
                                temporaryTick.run();
                            }).show();
                }).show();
    }

    private final Runnable temporaryTick = new Runnable() {
        @Override public void run() {
            FirewallVpnService service = FirewallVpnService.getInstance();
            refreshListAdapter();
            if (service != null && service.temporary.size() > 0) listView.postDelayed(this, 15000);
        }
    };

    private void showAppContextMenu(AppInfo app) {
        String[] items = {
            getString(R.string.allow_all_networks),
            getString(R.string.block_all_networks),
            getString(R.string.view_app_logs),
            getString(R.string.app_info),
            getString(BlockAlerts.muted(this, app.getPackageName()) ? R.string.block_unmute_app : R.string.block_mute_app)
        };
        new AlertDialog.Builder(this)
            .setTitle(app.getAppName())
            .setItems(items, (dialog, which) -> {
                switch (which) {
                    case 0: // Allow all
                        setAllNetworks(app, true);
                        refreshListAdapter();
                        updateFabVisibility();
                        break;
                    case 1: // Block all
                        setAllNetworks(app, false);
                        refreshListAdapter();
                        updateFabVisibility();
                        break;
                    case 2: // View logs
                        Intent logIntent = new Intent(this, LogViewerActivity.class);
                        logIntent.putExtra("filter_package", app.getPackageName());
                        startActivity(logIntent);
                        break;
                    case 4:
                        String pkg = app.getPackageName();
                        BlockAlerts.setMuted(this, pkg, !BlockAlerts.muted(this, pkg));
                        break;
                    case 3: // App info
                        try {
                            Intent infoIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            infoIntent.setData(Uri.parse("package:" + app.getPackageName()));
                            startActivity(infoIntent);
                        } catch (Exception e) {
                            // Ignore
                        }
                        break;
                }
            })
            .show();
    }

    private void refreshListAdapter() {
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    /**
     * Update empty state visibility (#9)
     */
    private void updateEmptyState() {
        if (emptyState == null) return;
        if (!appsLoaded) {
            // Still loading: an empty list here doesn't mean "no apps"
            loadingState.setVisibility(View.VISIBLE);
            emptyState.setVisibility(View.GONE);
            listView.setVisibility(View.GONE);
            return;
        }
        loadingState.setVisibility(View.GONE);
        if (filteredAppList.isEmpty()) {
            emptyState.setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
        } else {
            emptyState.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Toggle all checkboxes for a specific network type
     * If any are unchecked, check all. If all are checked, uncheck all.
     */
    private void toggleAllAppsForNetwork(String networkType) {
        // Determine if we should check or uncheck all
        boolean shouldCheck = false;

        // Check if any app is currently unchecked for this network type
        for (AppInfo app : filteredAppList) {
            boolean isChecked = false;
            switch (networkType.toLowerCase()) {
                case "wifi":
                    isChecked = app.isWifiEnabled();
                    break;
                case "data":
                    isChecked = app.isDataEnabled();
                    break;
                case "lan":
                    isChecked = app.isLanEnabled();
                    break;
                case "roam":
                    isChecked = app.isRoamEnabled();
                    break;
                case "vpn":
                    isChecked = app.isVpnEnabled();
                    break;
            }

            if (!isChecked) {
                shouldCheck = true;
                break;
            }
        }

        // Toggle all apps
        for (AppInfo app : filteredAppList) {
            switch (networkType.toLowerCase()) {
                case "wifi":
                    app.setWifiEnabled(shouldCheck);
                    break;
                case "data":
                    app.setDataEnabled(shouldCheck);
                    break;
                case "lan":
                    app.setLanEnabled(shouldCheck);
                    break;
                case "roam":
                    app.setRoamEnabled(shouldCheck);
                    break;
                case "vpn":
                    app.setVpnEnabled(shouldCheck);
                    break;
            }
            modifiedApps.add(app.getPackageName());
        }

        // Refresh the list view
        if (listAdapter == null) {
            listAdapter = new AppListAdapter(this, filteredAppList, this);
            listAdapter.setSelectionChecker(listView::isItemChecked);
            listView.setAdapter(listAdapter);
        } else {
            listAdapter.notifyDataSetChanged();
        }

        String message = shouldCheck 
            ? getString(R.string.enabled_all_for, networkType) 
            : getString(R.string.disabled_all_for, networkType);
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();

        // Show FAB to allow user to save changes
        updateFabVisibility();
    }

    private void loadApps() {
        executorService.execute(() -> {
            try {
                loadAppsInBackground();
            } catch (Exception e) {
                Log.e(TAG, "Failed to load apps", e);
                // Don't leave the loading view up forever
                runOnUiThread(() -> {
                    appsLoaded = true;
                    updateEmptyState();
                });
            }
        });
    }

    private void loadAppsInBackground() {
        PackageManager packageManager = getPackageManager();
        // GET_PERMISSIONS needed to filter out apps that can never reach the network
        // (matches AFWall+ behavior of hiding apps without INTERNET permission)
        List<PackageInfo> packageInfos = packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS);
        List<AppInfo> newAppList = new ArrayList<>();

        // PERF: Single batch load of ALL connectivity rules
        List<Connectivity> allConnectivity = connectivityDao.getAllConnectivity();
        java.util.Map<String, Connectivity> connectivityMap = new java.util.HashMap<>(allConnectivity.size());
        for (Connectivity conn : allConnectivity) {
            connectivityMap.put(conn.getPackageName(), conn);
        }

        boolean showSystemApps = sharedPreferences.getBoolean("show_system_apps", true);

        // PERF: Batch-load all existing package names from DB in one query
        // This replaces N individual getAppCount() queries
        java.util.Set<String> existingPackages = new java.util.HashSet<>(appDao.getAllPackageNames());
        List<Apps> appsToInsert = new ArrayList<>();

        // Group packages by UID — packages sharing a sharedUserId get a single row.
        // LinkedHashMap preserves first-seen insertion order for stable display.
        java.util.LinkedHashMap<Integer, AppInfo> uidMap = new java.util.LinkedHashMap<>();

        final int total = packageInfos.size();
        int scanned = 0;
        int lastPercent = -1;

        for (PackageInfo packageInfo : packageInfos) {
            // Report progress only on the first load, and only when the percentage changes
            scanned++;
            int percent = scanned * 100 / total;
            if (!appsLoaded && percent != lastPercent) {
                lastPercent = percent;
                final int done = scanned;
                runOnUiThread(() -> updateLoadingProgress(done, total));
            }
            ApplicationInfo appInfo = packageInfo.applicationInfo;
            if (appInfo == null || !hasInternetPermission(packageInfo)) {
                continue;
            }
            try {
                if (!showSystemApps && (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    continue;
                }

                String packageName = appInfo.packageName;
                String appName = appInfo.loadLabel(packageManager).toString();
                int appId = appInfo.uid;

                // Always track all packages in the DB — needed by FirewallVpnService
                if (!existingPackages.contains(packageName)) {
                    appsToInsert.add(new Apps(packageName, appId, appName, System.currentTimeMillis()));
                    existingPackages.add(packageName);
                }

                Connectivity conn = connectivityMap.get(packageName);
                // No DB entry: unchecked (blocked in Allowlist, allowed in Denylist)
                boolean def   = RulePolicy.DEFAULT_CHECKED;
                boolean wifi  = conn != null ? conn.isWifi()  : def;
                boolean data  = conn != null ? conn.isData()  : def;
                boolean vpn   = conn != null ? conn.isVpn()   : def;
                boolean lan   = conn != null ? conn.isLan()   : def;
                boolean roam  = conn != null ? conn.isRoam()  : def;
                long    upd   = packageInfo.lastUpdateTime; // when Android last installed/updated the app

                AppInfo existing = uidMap.get(appId);
                if (existing != null) {
                    // --- Merge into the existing entry for this UID ---
                    existing.addSharedPackage(packageName);
                    // Keep the first app's name; the second line shows all packages.
                    // Take most-permissive rule across all siblings
                    existing.setWifiEnabled(existing.isWifiEnabled() || wifi);
                    existing.setDataEnabled(existing.isDataEnabled() || data);
                    existing.setVpnEnabled(existing.isVpnEnabled()   || vpn);
                    existing.setLanEnabled(existing.isLanEnabled()   || lan);
                    existing.setRoamEnabled(existing.isRoamEnabled() || roam);
                    if (upd > existing.getLastUpdateTime()) existing.setLastUpdateTime(upd);
                } else {
                    // --- First package for this UID ---
                    AppInfo app = new AppInfo(packageName, appName, appId, null);
                    app.setSystemApp((appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
                    app.addSharedPackage(packageName);
                    app.setWifiEnabled(wifi);
                    app.setDataEnabled(data);
                    app.setVpnEnabled(vpn);
                    app.setLanEnabled(lan);
                    app.setRoamEnabled(roam);
                    app.setLastUpdateTime(upd);
                    uidMap.put(appId, app);
                }
            } catch (Exception e) {
                // Skip this app if there's an error
            }
        }

        newAppList.addAll(uidMap.values());
        
        // Batch insert new apps to database in a single transaction
        if (!appsToInsert.isEmpty()) {
            appDao.insertAll(appsToInsert);
        }

        // Default sort: alphabetical by app name
        Collections.sort(newAppList, (a, b) -> a.getAppName().compareToIgnoreCase(b.getAppName()));

        // Update UI on main thread
        runOnUiThread(() -> {
            appInfoList.clear();
            appInfoList.addAll(newAppList);
            appsLoaded = true;
            applyFilter(currentFilter);
            updateHeaderIconsVisibility();
        });
    }

    private void updateLoadingProgress(int done, int total) {
        if (appsLoaded || loadingProgress == null) return;
        loadingProgress.setIndeterminate(false);
        loadingProgress.setMax(total);
        loadingProgress.setProgress(done);
        loadingText.setText(getString(R.string.loading_apps_progress, done, total));
    }

    /** True if the package declares android.permission.INTERNET. */
    static boolean hasInternetPermission(PackageInfo packageInfo) {
        String[] permissions = packageInfo.requestedPermissions;
        if (permissions == null) {
            return false;
        }
        for (String permission : permissions) {
            if (android.Manifest.permission.INTERNET.equals(permission)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Apps matching the given category filter. Shared by applyFilter() and
     * filterAppsByName() so search stays scoped to the selected category.
     * @param filter -1: All, 0: System, 1: User
     */
    private List<AppInfo> getCategoryScopedApps(int filter) {
        List<AppInfo> scoped = new ArrayList<>();

        if (filter == -1) {
            scoped.addAll(appInfoList);
        } else {
            for (AppInfo app : appInfoList) {
                if (getAppType(app) == filter) {
                    scoped.add(app);
                }
            }
        }
        return scoped;
    }

    /**
     * Apply filter to app list
     * @param filter -1: All, 0: System, 1: User
     */
    private void applyFilter(int filter) {
        filteredAppList.clear();
        filteredAppList.addAll(getCategoryScopedApps(filter));

        // Apply current sort then grouping
        applySortToList(filteredAppList);

        if (listAdapter == null) {
            listAdapter = new AppListAdapter(this, filteredAppList, this);
            listAdapter.setSelectionChecker(listView::isItemChecked);
            listView.setAdapter(listAdapter);
        } else {
            listAdapter.notifyDataSetChanged();
        }
        updateEmptyState();
        updateFilterCounts();
    }

    /**
     * Sort a list in-place by currentSortType, then group selected apps above
     * unselected ones (in allowlist mode) for clarity.
     */
    private void applySortToList(List<AppInfo> list) {
        // Primary sort
        switch (currentSortType) {
            case 1: // Last update (newest first)
                Collections.sort(list, (a, b) ->
                    Long.compare(b.getLastUpdateTime(), a.getLastUpdateTime()));
                break;
            case 2: // UID (lowest first)
                Collections.sort(list, (a, b) ->
                    Integer.compare(a.getAppId(), b.getAppId()));
                break;
            default: // 0 = Name (alphabetical)
                Collections.sort(list, (a, b) ->
                    a.getAppName().compareToIgnoreCase(b.getAppName()));
                break;
        }

        // Secondary grouping: in allowlist mode, fully-allowed apps float to top;
        // in denylist mode, fully-blocked apps float to top.
        Collections.sort(list, (a, b) -> {
            boolean aActive = isAllowlistMode ? isAnyEnabled(a) : !isAnyEnabled(a);
            boolean bActive = isAllowlistMode ? isAnyEnabled(b) : !isAnyEnabled(b);
            if (aActive == bActive) return 0;
            return aActive ? -1 : 1;
        });
    }

    /** Returns true if the app has at least one network type enabled. */
    private boolean isAnyEnabled(AppInfo app) {
        return app.isWifiEnabled() || app.isDataEnabled() ||
               app.isLanEnabled() || app.isRoamEnabled();
    }

    /**
     * Update filter radio button labels with app counts (#3)
     */
    private void updateFilterCounts() {
        int allCount = 0, systemCount = 0, userCount = 0;

        for (AppInfo app : appInfoList) {
            allCount++;
            if (getAppType(app) == 0) systemCount++;
            else userCount++;
        }

        RadioButton rbAll = findViewById(R.id.rpkg_all);
        RadioButton rbSystem = findViewById(R.id.rpkg_sys);
        RadioButton rbUser = findViewById(R.id.rpkg_user);

        if (rbAll != null) rbAll.setText(getString(R.string.filter_all_count, allCount));
        if (rbSystem != null) rbSystem.setText(getString(R.string.filter_system_count, systemCount));
        if (rbUser != null) rbUser.setText(getString(R.string.filter_user_count, userCount));
    }

    /**
     * Get app type: 0 = System, 1 = User
     */
    private int getAppType(AppInfo app) {
        // PERF: Use cached isSystem flag instead of IPC to PackageManager
        if (app.isSystemApp()) {
            return 0; // System
        }
        return 1; // User
    }

    @Override
    public void onCheckedChanged(RadioGroup group, int checkedId) {
        if (checkedId == R.id.rpkg_all) {
            currentFilter = -1;
        } else if (checkedId == R.id.rpkg_sys) {
            currentFilter = 0;
        } else if (checkedId == R.id.rpkg_user) {
            currentFilter = 1;
        } else {
            return;
        }
        refreshFilteredList();
    }

    /**
     * Re-applies the current category filter, plus the active search query on
     * top of it if one is in progress (so switching categories mid-search stays
     * scoped to both, instead of the search silently getting dropped).
     */
    private void refreshFilteredList() {
        if (!currentSearchQuery.isEmpty()) {
            filterAppsByName(currentSearchQuery);
        } else {
            applyFilter(currentFilter);
        }
    }

    @Override
    public void onPermissionChanged(AppInfo appInfo) {
        // Track modified apps for batch save
        synchronized (modifiedApps) {
            modifiedApps.add(appInfo.getPackageName());
        }
        // Show FAB when there are pending changes
        updateFabVisibility();
    }

    private void updateFabVisibility() {
        if (fabApply != null) {
            if (modifiedApps.isEmpty()) {
                fabApply.hide();
            } else {
                fabApply.show();
            }
        }
    }

    private void saveAllChanges() {
        if (modifiedApps.isEmpty()) {
            Toast.makeText(this, R.string.no_changes_to_save, Toast.LENGTH_SHORT).show();
            return;
        }

        // Create a copy to avoid ConcurrentModificationException
        final Set<String> appsToSave;
        synchronized (modifiedApps) {
            appsToSave = new HashSet<>(modifiedApps);
            modifiedApps.clear();
        }

        // Hide FAB immediately
        if (fabApply != null) {
            fabApply.hide();
        }

        // Snapshot on the UI thread, which owns appInfoList
        java.util.Map<String, AppInfo> byPackage = new java.util.HashMap<>();
        for (AppInfo a : appInfoList) {
            byPackage.put(a.getPackageName(), a);
        }
        List<Connectivity> rules = new ArrayList<>();
        for (String packageName : appsToSave) {
            AppInfo app = byPackage.get(packageName);
            if (app == null) continue;
            // For shared-UID groups, write the same rule for every sibling
            // package so that FirewallVpnService always sees a consistent decision
            // regardless of which package name it looks up.
            List<String> targets = app.getSharedPackageNames().isEmpty()
                ? java.util.Collections.singletonList(app.getPackageName())
                : app.getSharedPackageNames();
            for (String pkg : targets) {
                rules.add(new Connectivity(pkg,
                    app.isWifiEnabled(),
                    app.isDataEnabled(),
                    app.isVpnEnabled(),
                    app.isLanEnabled(),
                    app.isRoamEnabled()));
            }
        }

        executorService.execute(() -> {
            // Single transaction instead of one per row
            connectivityDao.insertOrUpdateAll(rules);

            runOnUiThread(() -> {
                // Show "Rules applied" if firewall is running, "Rules saved" if not
                String message = isRunning() 
                    ? getString(R.string.rules_applied) 
                    : getString(R.string.rules_saved);
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();

                refreshVpnIfRunning();
            });
        });
    }

    private void refreshVpnIfRunning() {
        if (isRunning()) {
            Intent refreshIntent = new Intent(this, FirewallVpnService.class);
            refreshIntent.setAction(FirewallVpnService.ACTION_REFRESH_RULES);
            startService(refreshIntent);
        }
    }


    /** Turns the firewall on, asking for Android's VPN consent first if it is missing. */
    private void enableFirewall() {
        Intent consentScreen = VpnService.prepare(this);
        if (consentScreen == null) {
            launchFirewallService();
        } else {
            vpnConsentLauncher.launch(consentScreen);
        }
    }

    private void launchFirewallService() {
        startService(new Intent(this, FirewallVpnService.class));
        scheduleVpnStateRefresh();
    }

    private void onVpnConsentRefused() {
        Toast.makeText(this, R.string.firewall_disabled, Toast.LENGTH_SHORT).show();
        updateStatusBar();
        invalidateOptionsMenu();
    }

    /**
     * Poll for VPN service to become running, then update UI.
     * The service starts asynchronously so isRunning() may not be true yet.
     */
    private void scheduleVpnStateRefresh() {
        Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(new Runnable() {
            private int retries = 0;
            @Override
            public void run() {
                if (isRunning()) {
                    updateStatusBar();
                    invalidateOptionsMenu();
                    Toast.makeText(MainActivity.this, R.string.firewall_enabled, Toast.LENGTH_SHORT).show();
                } else if (retries < 10) {
                    retries++;
                    handler.postDelayed(this, 300);
                } else {
                    // Timed out waiting for VPN
                    updateStatusBar();
                    invalidateOptionsMenu();
                }
            }
        }, 300);
    }



    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.menu_main, menu);
        
        // Setup search in action bar
        MenuItem searchItem = menu.findItem(R.id.menu_search);
        if (searchItem != null) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                searchView.setQueryHint(getString(R.string.search_apps));
                // Prevent the suggestions dropdown from appearing over the list
                searchView.setSuggestionsAdapter(null);

                searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        filterAppsByName(query);
                        return true;
                    }

                    @Override
                    public boolean onQueryTextChange(String newText) {
                        // Only act when the SearchView is expanded and focused;
                        // dismissing the keyboard without closing the SearchView
                        // should keep search results visible.
                        if (!newText.isEmpty() || searchView.hasFocus()) {
                            filterAppsByName(newText);
                        }
                        return true;
                    }
                });

                // Reset filter when the SearchView is explicitly closed/collapsed
                searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
                    @Override
                    public boolean onMenuItemActionExpand(MenuItem item) {
                        return true; // allow expand
                    }

                    @Override
                    public boolean onMenuItemActionCollapse(MenuItem item) {
                        filterAppsByName(""); // restore full filtered list
                        return true;
                    }
                });
            }
        }

        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        super.onPrepareOptionsMenu(menu);

        // invalidateOptionsMenu() re-inflates the menu with the XML default checked
        int[] sortItems = {R.id.sort_default, R.id.sort_lastupdate, R.id.sort_uid};
        MenuItem sortItem = menu.findItem(sortItems[currentSortType]);
        if (sortItem != null) sortItem.setChecked(true);

        // Update firewall toggle title
        MenuItem toggleItem = menu.findItem(R.id.menu_toggle);
        if (toggleItem != null) {
            if (isRunning()) {
                toggleItem.setTitle(R.string.disable_firewall);
            } else {
                toggleItem.setTitle(R.string.enable_firewall);
            }
        }
        
        // Update mode submenu checkmarks and parent icon
        MenuItem modeMenuItem = menu.findItem(R.id.menu_mode);
        MenuItem allowlistItem = menu.findItem(R.id.mode_allowlist);
        MenuItem denylistItem = menu.findItem(R.id.mode_denylist);
        if (allowlistItem != null && denylistItem != null) {
            if (isAllowlistMode) {
                allowlistItem.setChecked(true);
                if (modeMenuItem != null) {
                    modeMenuItem.setIcon(R.drawable.ic_allowlist);
                }
            } else {
                denylistItem.setChecked(true);
                if (modeMenuItem != null) {
                    modeMenuItem.setIcon(R.drawable.ic_denylist);
                }
            }
        }

        return true;
    }

    private void filterAppsByName(String query) {
        currentSearchQuery = (query != null) ? query.trim() : "";
        if (currentSearchQuery.isEmpty()) {
            applyFilter(currentFilter);
            return;
        }

        // Search within the currently selected category (All/System/User)
        List<AppInfo> searchResults = new ArrayList<>();
        String lowerQuery = currentSearchQuery.toLowerCase();

        for (AppInfo app : getCategoryScopedApps(currentFilter)) {
            if (app.getAppName().toLowerCase().contains(lowerQuery) ||
                String.valueOf(app.getAppId()).contains(lowerQuery)) {
                searchResults.add(app);
                continue;
            }
            // Search all package names in the UID group (covers shared-UID merges)
            boolean pkgMatch = false;
            for (String pkg : app.getSharedPackageNames()) {
                if (pkg.toLowerCase().contains(lowerQuery)) {
                    pkgMatch = true;
                    break;
                }
            }
            if (pkgMatch) searchResults.add(app);
        }

        filteredAppList.clear();
        filteredAppList.addAll(searchResults);
        applySortToList(filteredAppList);
        if (listAdapter == null) {
            listAdapter = new AppListAdapter(this, filteredAppList, this);
            listAdapter.setSelectionChecker(listView::isItemChecked);
            listView.setAdapter(listAdapter);
        } else {
            listAdapter.notifyDataSetChanged();
        }
        updateEmptyState();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int selectedItem = item.getItemId();

        if (selectedItem == R.id.menu_toggle) {
            toggleFirewall();
            return true;
        } else if (selectedItem == R.id.mode_allowlist) {
            if (!isAllowlistMode) {
                item.setChecked(true);
                toggleMode();
            }
            return true;
        } else if (selectedItem == R.id.mode_denylist) {
            if (isAllowlistMode) {
                item.setChecked(true);
                toggleMode();
            }
            return true;
        } else if (selectedItem == R.id.menu_refresh) {
            loadApps();
            return true;
        } else if (selectedItem == R.id.menu_log) {
            Intent intent = new Intent(this, LogViewerActivity.class);
            startActivity(intent);
            return true;
        } else if (selectedItem == R.id.menu_health) {
            startActivity(new Intent(this, FirewallHealthActivity.class));
            return true;
        } else if (selectedItem == R.id.menu_statistics) {
            startActivity(new Intent(this, StatisticsActivity.class));
            return true;
        } else if (selectedItem == R.id.menu_preference) {
            Intent intent = new Intent(this, SettingsActivityNew.class);
            startActivity(intent);
            return true;
        } else if (selectedItem == R.id.menu_help) {
            showHelp();
            return true;
        } else if (selectedItem == R.id.menu_export_rules) {
            String date = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                    .format(new java.util.Date());
            exportRulesLauncher.launch("firewall-rules-" + date + ".json");
            return true;
        } else if (selectedItem == R.id.menu_import_rules) {
            importRulesLauncher.launch(new String[]{"application/json", "text/plain", "application/octet-stream"});
            return true;
        } else if (selectedItem == R.id.menu_exit) {
            finish();
            return true;
        } else if (selectedItem == R.id.sort_default) {
            item.setChecked(true);
            sortApps(0);
            return true;
        } else if (selectedItem == R.id.sort_lastupdate) {
            item.setChecked(true);
            sortApps(1);
            return true;
        } else if (selectedItem == R.id.sort_uid) {
            item.setChecked(true);
            sortApps(2);
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void sortApps(int sortType) {
        if (filteredAppList == null || filteredAppList.isEmpty()) {
            return;
        }

        currentSortType = sortType;

        String sortTypeName;
        switch (sortType) {
            case 1:  sortTypeName = getString(R.string.sort_last_updated); break;
            case 2:  sortTypeName = getString(R.string.sort_uid); break;
            default: sortTypeName = getString(R.string.sort_name); break;
        }

        applySortToList(filteredAppList);

        // Refresh the adapter to update the UI
        if (listAdapter == null) {
            listAdapter = new AppListAdapter(this, filteredAppList, this);
            listAdapter.setSelectionChecker(listView::isItemChecked);
            listView.setAdapter(listAdapter);
        } else {
            listAdapter.notifyDataSetChanged();
        }
        Toast.makeText(this, getString(R.string.sorted_by, sortTypeName), Toast.LENGTH_SHORT).show();
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.help_title)
                .setMessage(androidx.core.text.HtmlCompat.fromHtml(getString(R.string.help_text),
                        androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void exportRules(Uri uri) {
        executorService.execute(() -> {
            boolean ok;
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new java.io.IOException("No output stream");
                out.write(RulesBackup.export(this).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ok = true;
            } catch (Exception e) {
                Log.e(TAG, "Rules export failed", e);
                ok = false;
            }
            boolean success = ok;
            runOnUiThread(() -> Toast.makeText(this,
                    success ? R.string.rules_export_done : R.string.rules_export_failed,
                    Toast.LENGTH_SHORT).show());
        });
    }

    private void importRules(Uri uri) {
        executorService.execute(() -> {
            RulesBackup.Backup backup;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("No input stream");
                java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    buffer.write(chunk, 0, n);
                    if (buffer.size() > 4 * 1024 * 1024) throw new java.io.IOException("File too large");
                }
                backup = RulesBackup.parse(buffer.toString("UTF-8"));
            } catch (Exception e) {
                Log.e(TAG, "Rules import failed", e);
                runOnUiThread(() -> Toast.makeText(this, R.string.rules_import_invalid, Toast.LENGTH_LONG).show());
                return;
            }
            runOnUiThread(() -> confirmImport(backup));
        });
    }

    private void confirmImport(RulesBackup.Backup backup) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.rules_import_title)
                .setMessage(backup.profiles != null
                        ? getString(R.string.rules_import_confirm_profiles, backup.profiles.length())
                        : profileRow.getVisibility() == View.VISIBLE
                        // No profiles in the file: only the active profile's rules are replaced
                        ? getString(R.string.rules_import_confirm_active, activeProfileName, backup.rules.size())
                        : getString(R.string.rules_import_confirm, backup.rules.size()))
                .setPositiveButton(R.string.rules_import_replace, (d, w) -> executorService.execute(() -> {
                    try {
                        RulesBackup.apply(this, backup);
                    } catch (org.json.JSONException e) {
                        Log.e(TAG, "Rules import failed", e);
                        runOnUiThread(() -> Toast.makeText(this, R.string.rules_import_invalid,
                                Toast.LENGTH_LONG).show());
                        return;
                    }
                    runOnUiThread(() -> {
                        loadedProfileId = Long.MIN_VALUE; // reloaded below, not again by the row
                        updateProfileRow();
                        synchronized (modifiedApps) {
                            modifiedApps.clear();
                        }
                        updateFabVisibility();
                        isAllowlistMode = RulePolicy.isAllowlistMode(this);
                        invalidateOptionsMenu();
                        updateStatusBar();
                        loadApps();
                        refreshVpnIfRunning();
                        Toast.makeText(this, R.string.rules_import_done, Toast.LENGTH_SHORT).show();
                    });
                }))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
    
    private void toggleMode() {
        isAllowlistMode = !isAllowlistMode;
        
        // Save preference
        sharedPreferences.edit().putBoolean("allowlist_mode", isAllowlistMode).apply();
        
        // Update menu and status bar
        invalidateOptionsMenu();
        updateStatusBar();
        
        // Show message
        String modeText = isAllowlistMode ? getString(R.string.allowlist) : getString(R.string.denylist);
        String explanation = isAllowlistMode 
            ? getString(R.string.allowlist_explanation)
            : getString(R.string.denylist_explanation);
        
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.mode_changed, modeText))
                .setMessage(getString(R.string.mode_reapply_message, explanation))
                .setPositiveButton(R.string.apply_now, (dialog, which) -> {
                    // The mode itself is a rule change: rebuild the VPN even if no app row was edited
                    if (modifiedApps.isEmpty()) {
                        refreshVpnIfRunning();
                    } else {
                        saveAllChanges();
                    }
                })
                .setNeutralButton(R.string.mode_keep_access, (dialog, which) -> keepAccessAcrossModeSwitch())
                .setNegativeButton(R.string.later, null)
                .show();
    }

    /**
     * LW-014: a stored checkbox means "allowed" in one mode and "blocked" in the other, so
     * switching modes flips every app's access. Inverting every app's checkboxes (and writing
     * a row for unconfigured apps) keeps each app's current access under the new mode.
     */
    private void keepAccessAcrossModeSwitch() {
        for (AppInfo app : appInfoList) {
            app.setWifiEnabled(!app.isWifiEnabled());
            app.setDataEnabled(!app.isDataEnabled());
            app.setLanEnabled(!app.isLanEnabled());
            app.setRoamEnabled(!app.isRoamEnabled());
            app.setVpnEnabled(!app.isVpnEnabled());
            modifiedApps.add(app.getPackageName());
        }
        refreshListAdapter();
        saveAllChanges();
    }

    private void showThemeSelector() {
        ThemeManager themeManager = new ThemeManager(this);
        int currentTheme = themeManager.getThemeMode();

        String[] themes = {
            getString(R.string.theme_light), 
            getString(R.string.theme_dark), 
            getString(R.string.theme_system)
        };
        int checkedItem = currentTheme;

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.select_theme)
                .setSingleChoiceItems(themes, checkedItem, (dialog, which) -> {
                    themeManager.setThemeMode(which);
                    dialog.dismiss();
                    
                    // Recreate activity to apply new theme
                    recreate();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void toggleFirewall() {
        if (isRunning()) {
            // Stop VPN service
            Intent stopIntent = new Intent(this, FirewallVpnService.class);
            stopIntent.setAction(FirewallVpnService.ACTION_STOP_VPN);
            startService(stopIntent);

            // Also stop the service completely
            stopService(new Intent(this, FirewallVpnService.class));

            Toast.makeText(this, R.string.firewall_disabled, Toast.LENGTH_SHORT).show();
        } else {
            // Start VPN
            enableFirewall();
        }

        // Delay menu/status refresh to allow service state to update
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            invalidateOptionsMenu();
            updateStatusBar();
        }, 500);
    }

    /**
     * Warn user about unsaved changes on back press (#2).
     * Uses OnBackPressedDispatcher instead of onBackPressed() override, since
     * onBackPressed() is never called for predictive back gestures (Android 13+,
     * default for targetSdk 36).
     */
    private void setupBackPressedHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                int count;
                synchronized (modifiedApps) {
                    count = modifiedApps.size();
                }
                if (count > 0) {
                    new AlertDialog.Builder(MainActivity.this)
                        .setTitle(R.string.unsaved_changes_title)
                        .setMessage(getString(R.string.unsaved_changes_message, count))
                        .setPositiveButton(R.string.discard, (d, w) -> {
                            modifiedApps.clear();
                            finish();
                        })
                        .setNegativeButton(R.string.keep_editing, null)
                        .show();
                } else {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executorService != null) {
            executorService.shutdown();
        }
        if (listAdapter != null) {
            listAdapter.shutdown();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        
        // Check app lock
        if (preferencesManager.isAppLockEnabled() && !isAuthenticated) {
            showLockOverlay();
            showBiometricPrompt();
            return;
        }
        
        openReviewIfRequested();
        refreshNotificationEdits();
        // Always update status bar on resume
        updateStatusBar();
        updateProfileRow();
        
        // Check if show_system_apps preference changed
        boolean currentShowSystemApps = sharedPreferences.getBoolean("show_system_apps", true);
        if (currentShowSystemApps != lastShowSystemAppsValue) {
            lastShowSystemAppsValue = currentShowSystemApps;
            updateFilterOptionsVisibility(); // Update filter visibility
            
            // Only reload if there are no unsaved changes
            if (modifiedApps.isEmpty()) {
                loadApps(); // Reload apps with new filter
            } else {
                // If there are unsaved changes, just reapply the filter
                applyFilter(currentFilter);
            }
        } else {
            updateHeaderIconsVisibility();
            updateFilterOptionsVisibility(); // Always update in case we're returning from settings
            
            // Don't reload data if there are unsaved changes - this prevents losing user's modifications
            if (modifiedApps.isEmpty()) {
                if (listAdapter != null) {
                    listAdapter.notifyDataSetChanged();
                }
            } else {
                // Keep showing unsaved changes
                if (listAdapter != null) {
                    listAdapter.notifyDataSetChanged();
                }
                updateFabVisibility(); // Ensure FAB is visible
            }
        }
    }

    /**
     * Show the lock overlay, blocking all UI interaction until authenticated.
     */
    private void showLockOverlay() {
        if (lockOverlay != null) {
            lockOverlay.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Hide the lock overlay after successful authentication.
     */
    private void hideLockOverlay() {
        if (lockOverlay != null) {
            lockOverlay.setVisibility(View.GONE);
        }
    }

    /**
     * Show biometric / device credential authentication prompt.
     */
    private void showBiometricPrompt() {
        BiometricManager biometricManager = BiometricManager.from(this);
        int canAuthenticate = biometricManager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);

        if (canAuthenticate != BiometricManager.BIOMETRIC_SUCCESS) {
            // Device has no security set up — skip lock gracefully
            isAuthenticated = true;
            hideLockOverlay();
            openReviewIfRequested();
            return;
        }

        BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.biometric_prompt_title))
                .setSubtitle(getString(R.string.biometric_prompt_subtitle))
                .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build();

        BiometricPrompt biometricPrompt = new BiometricPrompt(this,
                ContextCompat.getMainExecutor(this),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                        super.onAuthenticationSucceeded(result);
                        isAuthenticated = true;
                        hideLockOverlay();
                        openReviewIfRequested();
                        // Resume normal flow
                        updateStatusBar();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                        super.onAuthenticationError(errorCode, errString);
                        if (errorCode == BiometricPrompt.ERROR_USER_CANCELED
                                || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                                || errorCode == BiometricPrompt.ERROR_CANCELED) {
                            // User cancelled — keep overlay visible, don't close
                            // They can tap "Unlock" to try again
                        } else {
                            Toast.makeText(MainActivity.this,
                                    getString(R.string.biometric_auth_error, errString),
                                    Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        super.onAuthenticationFailed();
                        // Biometric didn't match — prompt stays open for retry
                    }
                });

        biometricPrompt.authenticate(promptInfo);
    }

    @Override
    protected void onStart() {
        super.onStart();
        listView.post(temporaryTick);
        FirewallRecovery.restoreIfNeeded(this);
        LocalBroadcastManager.getInstance(this).registerReceiver(firewallStateReceiver,
                new IntentFilter(FirewallVpnService.ACTION_STATE_CHANGED));
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (reviewDialog != null) reviewDialog.dismiss();
        listView.removeCallbacks(temporaryTick);
        LocalBroadcastManager.getInstance(this).unregisterReceiver(firewallStateReceiver);
        // Reset authentication when user leaves the app
        if (preferencesManager != null && preferencesManager.isAppLockEnabled()) {
            isAuthenticated = false;
        }
    }

    /**
     * Check and request necessary permissions for Android 13+
     */
    private void checkAndRequestPermissions() {
        if (PermissionHelper.shouldRequestNotificationPermission(this)) {
            PermissionHelper.requestNotificationPermission(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == PermissionHelper.NOTIFICATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, R.string.notification_permission_granted, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_LONG).show();
            }
        }
    }
}
