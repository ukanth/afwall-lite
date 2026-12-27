package com.portgenix.lightwall;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dao.AppLogSummary;
import dao.LogDao;
import dao.LogEntry;
import dao.LogStats;

public class LogViewerActivity extends AppCompatActivity implements GroupedLogAdapter.OnAppClickListener {

    private RecyclerView recyclerView;
    private LogAdapter detailedAdapter;
    private GroupedLogAdapter groupedAdapter;
    private SwipeRefreshLayout swipeRefreshLayout;
    private MaterialToolbar toolbar;
    private TextView statsText;

    private LogDao logDao;
    private ExecutorService executorService;

    private String currentSearchQuery = "";
    private static final long SEARCH_DEBOUNCE_MS = 300;
    private final Runnable searchRunnable = this::loadLogs;

    // Filters; 0 / "" mean "any". Network values are NetworkStateManager.NetworkType names.
    private static final long[] TIME_WINDOWS_MS = {0, 60 * 60 * 1000L, 24 * 60 * 60 * 1000L,
            7 * 24 * 60 * 60 * 1000L};
    private static final int[] TIME_LABELS = {R.string.log_filter_time_any,
            R.string.log_filter_last_hour, R.string.log_filter_last_day, R.string.log_filter_last_week};
    private static final String[] PROTOCOLS = {"", "TCP", "UDP", "ICMP"};
    private static final String[] NETWORKS = {"", "WIFI", "MOBILE_DATA", "ROAMING", "ETHERNET", "VPN"};
    private static final int[] NETWORK_LABELS = {R.string.log_filter_network_any,
            R.string.network_wifi, R.string.network_mobile_data, R.string.network_mobile_roaming,
            R.string.network_ethernet_lan, R.string.network_vpn_external};
    private int timeFilter = 0;
    private int protocolFilter = 0;
    private int networkFilter = 0;
    private Chip timeChip;
    private Chip protocolChip;
    private Chip networkChip;
    private android.content.res.ColorStateList chipDefaultColor;
    private android.content.res.ColorStateList chipActiveColor;
    private View emptyState;
    private TextView emptyText;
    private View clearFiltersButton;
    private MenuItem searchMenuItem;
    private boolean isGroupedView = true; // Start with grouped view

    private Handler autoRefreshHandler;
    private Runnable autoRefreshRunnable;
    private boolean autoRefreshEnabled = true;

    private final ActivityResultLauncher<String> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"),
                    uri -> { if (uri != null) writeLogsCsv(uri); });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log_viewer);

        initializeViews();
        setupToolbar();
        setupRecyclerView();
        setupFilterChips();
        setupAutoRefresh();
        loadLogs();

        // Handle intent filters
        handleIntentFilters();
    }

    private void initializeViews() {
        toolbar = findViewById(R.id.log_toolbar);
        SystemBarInsets.apply(((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        recyclerView = findViewById(R.id.log_recycler_view);
        swipeRefreshLayout = findViewById(R.id.log_swipe_refresh);
        statsText = findViewById(R.id.log_stats_text);
        findViewById(R.id.log_stats_card).setOnClickListener(
                v -> startActivity(new Intent(this, StatisticsActivity.class)));
        timeChip = findViewById(R.id.chip_filter_time);
        protocolChip = findViewById(R.id.chip_filter_protocol);
        networkChip = findViewById(R.id.chip_filter_network);
        emptyState = findViewById(R.id.log_empty_state);
        emptyText = findViewById(R.id.log_empty_text);
        clearFiltersButton = findViewById(R.id.log_clear_filters);
        clearFiltersButton.setOnClickListener(v -> clearFilters());

        logDao = App.getInstance().getLogDao();
        executorService = Executors.newSingleThreadExecutor();
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
    }

    private void setupRecyclerView() {
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        
        // Initialize both adapters
        detailedAdapter = new LogAdapter(new ArrayList<>());
        groupedAdapter = new GroupedLogAdapter(this, new ArrayList<>(), this);
        
        // Start with grouped view
        recyclerView.setAdapter(groupedAdapter);

        swipeRefreshLayout.setOnRefreshListener(this::loadLogs);
    }

    private void setupAutoRefresh() {
        autoRefreshHandler = new Handler(Looper.getMainLooper());
        autoRefreshRunnable = new Runnable() {
            @Override
            public void run() {
                if (autoRefreshEnabled) {
                    loadLogs();
                    autoRefreshHandler.postDelayed(this, 5000); // Refresh every 5 seconds
                }
            }
        };
        autoRefreshHandler.postDelayed(autoRefreshRunnable, 5000);
    }

    private void handleIntentFilters() {
        if (getIntent() != null) {
            String filterPackage = getIntent().getStringExtra("filter_package");

            if (filterPackage != null) {
                currentSearchQuery = filterPackage;
            }
        }
    }

    private void setupFilterChips() {
        String[] timeLabels = labels(TIME_LABELS);
        String[] protocolLabels = PROTOCOLS.clone();
        protocolLabels[0] = getString(R.string.log_filter_protocol_any);
        String[] networkLabels = labels(NETWORK_LABELS);

        timeChip.setOnClickListener(v -> showFilterMenu(timeChip, timeLabels, timeFilter, i -> timeFilter = i));
        protocolChip.setOnClickListener(v -> showFilterMenu(protocolChip, protocolLabels, protocolFilter, i -> protocolFilter = i));
        networkChip.setOnClickListener(v -> showFilterMenu(networkChip, networkLabels, networkFilter, i -> networkFilter = i));
        timeChip.setOnCloseIconClickListener(v -> selectFilter(timeChip, timeLabels, 0, i -> timeFilter = i));
        protocolChip.setOnCloseIconClickListener(v -> selectFilter(protocolChip, protocolLabels, 0, i -> protocolFilter = i));
        networkChip.setOnCloseIconClickListener(v -> selectFilter(networkChip, networkLabels, 0, i -> networkFilter = i));
        chipDefaultColor = timeChip.getChipBackgroundColor();
        chipActiveColor = android.content.res.ColorStateList.valueOf(
                com.google.android.material.color.MaterialColors.getColor(timeChip,
                        com.google.android.material.R.attr.colorSecondary) & 0x40FFFFFF);
        for (Chip chip : new Chip[]{timeChip, protocolChip, networkChip}) {
            chip.setCheckable(false);
            chip.setCloseIconVisible(false);
        }
    }

    private String[] labels(int[] resIds) {
        String[] labels = new String[resIds.length];
        for (int i = 0; i < resIds.length; i++) labels[i] = getString(resIds[i]);
        return labels;
    }

    private void showFilterMenu(Chip chip, String[] labels, int current,
                                java.util.function.IntConsumer setter) {
        android.widget.PopupMenu menu = new android.widget.PopupMenu(this, chip);
        for (int i = 0; i < labels.length; i++) {
            menu.getMenu().add(0, i, i, labels[i]).setCheckable(true).setChecked(i == current);
        }
        menu.getMenu().setGroupCheckable(0, true, true);
        menu.setOnMenuItemClickListener(item -> {
            selectFilter(chip, labels, item.getItemId(), setter);
            return true;
        });
        menu.show();
    }

    /** Index 0 is "any": the chip then shows no close icon and is not highlighted. */
    private void selectFilter(Chip chip, String[] labels, int index,
                              java.util.function.IntConsumer setter) {
        setter.accept(index);
        chip.setText(labels[index]);
        chip.setCloseIconVisible(index != 0);
        chip.setChipBackgroundColor(index != 0 ? chipActiveColor : chipDefaultColor);
        loadLogs();
    }

    private void loadLogs() {
        swipeRefreshLayout.setRefreshing(true);

        long window = TIME_WINDOWS_MS[timeFilter];
        long since = window == 0 ? 0 : System.currentTimeMillis() - window;
        String protocol = PROTOCOLS[protocolFilter];
        String network = NETWORKS[networkFilter];
        String query = currentSearchQuery.trim();
        List<String> hostIps = DnsCache.getInstance().ipsMatching(query);
        boolean grouped = isGroupedView;

        executorService.execute(() -> {
            LogStats stats = logDao.getFilteredStats(since, protocol, network, query, hostIps);
            if (grouped) {
                List<AppLogSummary> summaries =
                        logDao.getFilteredGroupedLogs(since, protocol, network, query, hostIps, 1000);
                runOnUiThread(() -> {
                    groupedAdapter.updateData(summaries);
                    updateEmptyState(summaries.isEmpty());
                    statsText.setText(getString(R.string.stats_grouped_format,
                            summaries.size(), stats.blocked, formatBytes(stats.bytes)));
                    swipeRefreshLayout.setRefreshing(false);
                });
            } else {
                List<LogEntry> logs =
                        logDao.getFilteredLogs(since, protocol, network, query, hostIps, 1000);
                runOnUiThread(() -> {
                    detailedAdapter.updateLogs(logs);
                    updateEmptyState(logs.isEmpty());
                    statsText.setText(getString(R.string.stats_detailed_format,
                            stats.total, stats.blocked, formatBytes(stats.bytes)));
                    swipeRefreshLayout.setRefreshing(false);
                });
            }
        });
    }

    private boolean hasActiveFilters() {
        return timeFilter != 0 || protocolFilter != 0 || networkFilter != 0
                || !currentSearchQuery.trim().isEmpty();
    }

    private void updateEmptyState(boolean empty) {
        boolean filtered = hasActiveFilters();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        emptyText.setText(filtered ? R.string.log_empty_filtered : R.string.log_empty_none);
        clearFiltersButton.setVisibility(filtered ? View.VISIBLE : View.GONE);
    }

    private void clearFilters() {
        timeFilter = protocolFilter = networkFilter = 0;
        for (Chip chip : new Chip[]{timeChip, protocolChip, networkChip}) {
            chip.setCloseIconVisible(false);
            chip.setChipBackgroundColor(chipDefaultColor);
        }
        timeChip.setText(R.string.log_filter_time_any);
        protocolChip.setText(R.string.log_filter_protocol_any);
        networkChip.setText(R.string.log_filter_network_any);
        currentSearchQuery = "";
        if (searchMenuItem != null && searchMenuItem.isActionViewExpanded()) {
            searchMenuItem.collapseActionView();
        }
        autoRefreshHandler.removeCallbacks(searchRunnable);
        loadLogs();
    }

    private void scheduleSearch(String query) {
        currentSearchQuery = query != null ? query : "";
        autoRefreshHandler.removeCallbacks(searchRunnable);
        autoRefreshHandler.postDelayed(searchRunnable, SEARCH_DEBOUNCE_MS);
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp - 1);
        return String.format("%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.menu_log_viewer, menu);

        MenuItem searchItem = menu.findItem(R.id.action_search_logs);
        searchMenuItem = searchItem;
        if (searchItem != null) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        scheduleSearch(query);
                        return true;
                    }

                    @Override
                    public boolean onQueryTextChange(String newText) {
                        scheduleSearch(newText);
                        return true;
                    }
                });
            }
        }

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        } else if (item.getItemId() == R.id.action_clear_logs) {
            showClearLogsDialog();
            return true;
        } else if (item.getItemId() == R.id.action_export_logs) {
            exportLogs();
            return true;
        } else if (item.getItemId() == R.id.action_toggle_auto_refresh) {
            toggleAutoRefresh();
            return true;
        } else if (item.getItemId() == R.id.action_toggle_view) {
            toggleView();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showClearLogsDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_logs_title)
                .setMessage(R.string.clear_logs_message)
                .setPositiveButton(R.string.clear, (dialog, which) -> clearLogs())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void clearLogs() {
        executorService.execute(() -> {
            logDao.deleteAllLogs();
            runOnUiThread(() -> {
                if (isGroupedView) {
                    groupedAdapter.updateData(new ArrayList<>());
                } else {
                    detailedAdapter.clearLogs();
                }
                updateEmptyState(true);
                statsText.setText(isGroupedView
                        ? getString(R.string.stats_grouped_format, 0, 0, formatBytes(0))
                        : getString(R.string.stats_detailed_format, 0, 0, formatBytes(0)));
            });
        });
    }

    private void exportLogs() {
        String date = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                .format(new java.util.Date());
        exportLauncher.launch("firewall-logs-" + date + ".csv");
    }

    private void writeLogsCsv(android.net.Uri uri) {
        executorService.execute(() -> {
            int count = -1;
            try (java.io.OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
                if (os == null) throw new java.io.IOException("No output stream");
                java.io.Writer out = new java.io.BufferedWriter(
                        new java.io.OutputStreamWriter(os, java.nio.charset.StandardCharsets.UTF_8));
                java.text.SimpleDateFormat iso =
                        new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", java.util.Locale.US);
                out.write("time,action,app,package,uid,protocol,source,source_port,destination,destination_port,network\n");
                List<LogEntry> logs = logDao.getAllLogs();
                for (LogEntry e : logs) {
                    out.write(csv(iso.format(new java.util.Date(e.getTimestamp()))) + ','
                            + csv(e.getAction()) + ',' + csv(e.getAppName()) + ','
                            + csv(e.getPackageName()) + ',' + e.getUid() + ','
                            + csv(e.getProtocol()) + ',' + csv(e.getSourceIp()) + ','
                            + e.getSourcePort() + ',' + csv(e.getDestinationIp()) + ','
                            + e.getDestinationPort() + ',' + csv(e.getNetworkType()) + '\n');
                }
                out.flush();
                count = logs.size();
            } catch (Exception e) {
                android.util.Log.e("LogViewerActivity", "Log export failed", e);
            }
            int exported = count;
            runOnUiThread(() -> android.widget.Toast.makeText(this,
                    exported >= 0 ? getString(R.string.logs_export_done, exported)
                                  : getString(R.string.logs_export_failed),
                    android.widget.Toast.LENGTH_SHORT).show());
        });
    }

    /** RFC 4180 field; also defuses spreadsheet formula injection from app names. */
    static String csv(String value) {
        if (value == null) return "";
        if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) value = "'" + value;
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }

    private void toggleAutoRefresh() {
        autoRefreshEnabled = !autoRefreshEnabled;
        if (autoRefreshEnabled) {
            autoRefreshHandler.postDelayed(autoRefreshRunnable, 5000);
        }
    }

    private void toggleView() {
        isGroupedView = !isGroupedView;
        
        if (isGroupedView) {
            recyclerView.setAdapter(groupedAdapter);
        } else {
            recyclerView.setAdapter(detailedAdapter);
        }
        
        loadLogs();
    }

    @Override
    public void onAppClick(AppLogSummary summary) {
        // Launch detailed log activity for this app
        Intent intent = new Intent(this, DetailedLogActivity.class);
        intent.putExtra(DetailedLogActivity.EXTRA_PACKAGE_NAME, summary.getPackageName());
        intent.putExtra(DetailedLogActivity.EXTRA_APP_NAME, summary.getAppName());
        intent.putExtra(DetailedLogActivity.EXTRA_UID, summary.getUid());
        startActivity(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        autoRefreshHandler.removeCallbacks(autoRefreshRunnable);
        autoRefreshHandler.removeCallbacks(searchRunnable);
        if (executorService != null) {
            executorService.shutdown();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        autoRefreshEnabled = false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        autoRefreshEnabled = true;
        loadLogs();
        autoRefreshHandler.postDelayed(autoRefreshRunnable, 5000);
    }
}
