package com.portgenix.lightwall;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dao.AppBlockCount;
import dao.LogDao;
import dao.StatBucket;

/**
 * Blocked-attempt statistics computed from the log DB: totals, the last 24 hours by hour,
 * the last 7 days by day, and the top apps / networks / protocols over 7 days.
 */
public class StatisticsActivity extends AppCompatActivity {

    private static final int TOP_APPS = 10;
    private static final long DAY_MS = 24 * 60 * 60 * 1000L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final NumberFormat numberFormat = NumberFormat.getIntegerInstance();
    private SwipeRefreshLayout swipeRefresh;

    /** Everything the screen shows, loaded off the main thread. */
    private static final class Stats {
        int today, week, all;
        int[] hourly = new int[24];
        String[] hourLabels = new String[24];
        int[] daily = new int[7];
        String[] dayLabels = new String[7];
        List<AppBlockCount> topApps;
        List<StatBucket> byNetwork;
        List<StatBucket> byProtocol;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_statistics);

        MaterialToolbar toolbar = findViewById(R.id.stats_toolbar);
        SystemBarInsets.apply(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        swipeRefresh = findViewById(R.id.stats_swipe_refresh);
        swipeRefresh.setOnRefreshListener(this::load);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    private void load() {
        swipeRefresh.setRefreshing(true);
        executor.execute(() -> {
            Stats stats = query(App.getInstance().getLogDao());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                show(stats);
                swipeRefresh.setRefreshing(false);
            });
        });
    }

    private Stats query(LogDao dao) {
        Stats stats = new Stats();
        long now = System.currentTimeMillis();

        Calendar startOfToday = Calendar.getInstance();
        startOfToday.set(Calendar.HOUR_OF_DAY, 0);
        startOfToday.set(Calendar.MINUTE, 0);
        startOfToday.set(Calendar.SECOND, 0);
        startOfToday.set(Calendar.MILLISECOND, 0);
        long weekStart = now - 7 * DAY_MS;

        stats.today = dao.countBlockedSince(startOfToday.getTimeInMillis());
        stats.week = dao.countBlockedSince(weekStart);
        stats.all = dao.countBlockedSince(0);

        // Hourly: the current hour and the 23 before it, keyed like the SQL strftime()
        Calendar hour = Calendar.getInstance();
        hour.set(Calendar.MINUTE, 0);
        hour.set(Calendar.SECOND, 0);
        hour.set(Calendar.MILLISECOND, 0);
        hour.add(Calendar.HOUR_OF_DAY, -23);
        fill(dao.getBlockedByTime("%Y-%m-%d %H", hour.getTimeInMillis()), hour,
                Calendar.HOUR_OF_DAY, new SimpleDateFormat("yyyy-MM-dd HH", Locale.US),
                new SimpleDateFormat("HH:00", Locale.getDefault()), stats.hourly, stats.hourLabels);

        // Daily: today and the 6 days before it
        Calendar day = (Calendar) startOfToday.clone();
        day.add(Calendar.DAY_OF_YEAR, -6);
        fill(dao.getBlockedByTime("%Y-%m-%d", day.getTimeInMillis()), day,
                Calendar.DAY_OF_YEAR, new SimpleDateFormat("yyyy-MM-dd", Locale.US),
                new SimpleDateFormat("EEE", Locale.getDefault()), stats.daily, stats.dayLabels);

        stats.topApps = dao.getTopBlockedApps(weekStart, TOP_APPS);
        stats.byNetwork = dao.getBlockedByNetwork(weekStart);
        stats.byProtocol = dao.getBlockedByProtocol(weekStart);
        return stats;
    }

    /** Spreads SQL buckets over consecutive calendar steps starting at {@code start}. */
    private static void fill(List<StatBucket> buckets, Calendar start, int field,
                             SimpleDateFormat keyFormat, SimpleDateFormat labelFormat,
                             int[] values, String[] labels) {
        Map<String, Integer> counts = new HashMap<>();
        for (StatBucket b : buckets) counts.put(b.bucket, b.count);
        Calendar c = (Calendar) start.clone();
        for (int i = 0; i < values.length; i++) {
            Integer count = counts.get(keyFormat.format(c.getTime()));
            values[i] = count != null ? count : 0;
            labels[i] = labelFormat.format(c.getTime());
            c.add(field, 1);
        }
    }

    private void show(Stats stats) {
        boolean empty = stats.all == 0;
        findViewById(R.id.stats_content).setVisibility(empty ? View.GONE : View.VISIBLE);
        findViewById(R.id.stats_empty).setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) return;

        ((TextView) findViewById(R.id.stats_today)).setText(numberFormat.format(stats.today));
        ((TextView) findViewById(R.id.stats_week)).setText(numberFormat.format(stats.week));
        ((TextView) findViewById(R.id.stats_all)).setText(numberFormat.format(stats.all));
        int retention = ConnectionLogger.getRetentionDays(this);
        ((TextView) findViewById(R.id.stats_all_label)).setText(retention > 0
                ? getString(R.string.stats_all_kept, retention)
                : getString(R.string.stats_all_time));

        ((BarChartView) findViewById(R.id.stats_hourly_chart))
                .setData(stats.hourly, stats.hourLabels, 6);
        ((BarChartView) findViewById(R.id.stats_daily_chart))
                .setData(stats.daily, stats.dayLabels, 1);

        LinearLayout topApps = findViewById(R.id.stats_top_apps);
        clearRows(topApps);
        int max = stats.topApps.isEmpty() ? 0 : stats.topApps.get(0).count;
        for (AppBlockCount app : stats.topApps) {
            View row = addRow(topApps, app.appName, app.count, max);
            Drawable icon = IconCache.getInstance(this).getIcon(app.packageName);
            ImageView iconView = row.findViewById(R.id.stat_icon);
            iconView.setImageDrawable(icon != null ? icon
                    : ContextCompat.getDrawable(this, R.drawable.ic_android));
            iconView.setVisibility(View.VISIBLE);
            row.setOnClickListener(v -> startActivity(new Intent(this, DetailedLogActivity.class)
                    .putExtra(DetailedLogActivity.EXTRA_PACKAGE_NAME, app.packageName)
                    .putExtra(DetailedLogActivity.EXTRA_APP_NAME, app.appName)
                    .putExtra(DetailedLogActivity.EXTRA_UID, app.uid)));
        }
        if (stats.topApps.isEmpty()) addNone(topApps);

        showBuckets(findViewById(R.id.stats_by_network), stats.byNetwork, true);
        showBuckets(findViewById(R.id.stats_by_protocol), stats.byProtocol, false);
    }

    private void showBuckets(LinearLayout container, List<StatBucket> buckets, boolean network) {
        clearRows(container);
        int max = buckets.isEmpty() ? 0 : buckets.get(0).count;
        for (StatBucket b : buckets) {
            addRow(container, network ? networkLabel(b.bucket) : b.bucket, b.count, max);
        }
        if (buckets.isEmpty()) addNone(container);
    }

    /** Removes everything after the card title (child 0). */
    private static void clearRows(LinearLayout container) {
        if (container.getChildCount() > 1) {
            container.removeViews(1, container.getChildCount() - 1);
        }
    }

    private View addRow(LinearLayout container, String label, int count, int max) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_stat_row, container, false);
        ((TextView) row.findViewById(R.id.stat_label)).setText(label);
        ((TextView) row.findViewById(R.id.stat_count)).setText(numberFormat.format(count));
        LinearProgressIndicator bar = row.findViewById(R.id.stat_bar);
        bar.setMax(Math.max(1, max));
        bar.setProgress(count);
        row.setContentDescription(label + ", " + numberFormat.format(count));
        container.addView(row);
        return row;
    }

    private void addNone(LinearLayout container) {
        TextView none = new TextView(this);
        none.setText(R.string.stats_none_in_period);
        none.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                container, android.R.attr.textColorSecondary));
        none.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, 0);
        container.addView(none);
    }

    private String networkLabel(String type) {
        if (type == null) return getString(R.string.uid_name_unknown);
        switch (type) {
            case "WIFI":        return getString(R.string.network_wifi);
            case "MOBILE_DATA": return getString(R.string.network_mobile_data);
            case "ROAMING":     return getString(R.string.network_mobile_roaming);
            case "ETHERNET":    return getString(R.string.network_ethernet_lan);
            case "VPN":         return getString(R.string.network_vpn_external);
            case "NONE":        return getString(R.string.network_no_connection);
            default:            return type;
        }
    }
}
