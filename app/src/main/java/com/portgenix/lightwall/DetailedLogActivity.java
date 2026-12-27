package com.portgenix.lightwall;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dao.LogDao;
import dao.LogEntry;

/**
 * Activity to show detailed logs for a specific app
 */
public class DetailedLogActivity extends AppCompatActivity {

    public static final String EXTRA_PACKAGE_NAME = "package_name";
    public static final String EXTRA_APP_NAME = "app_name";
    public static final String EXTRA_UID = "uid";

    private RecyclerView recyclerView;
    private LogAdapter adapter;
    private SwipeRefreshLayout swipeRefreshLayout;
    private MaterialToolbar toolbar;
    private TextView emptyText;

    private LogDao logDao;
    private ExecutorService executorService;

    private String packageName;
    private String appName;
    private int uid;

    private Handler autoRefreshHandler;
    private Runnable autoRefreshRunnable;
    private boolean autoRefreshEnabled = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detailed_log);

        // Get intent extras
        packageName = getIntent().getStringExtra(EXTRA_PACKAGE_NAME);
        appName = getIntent().getStringExtra(EXTRA_APP_NAME);
        uid = getIntent().getIntExtra(EXTRA_UID, -1);

        initializeViews();
        setupToolbar();
        setupRecyclerView();
        setupAutoRefresh();
        loadDetailedLogs();
    }

    private void initializeViews() {
        toolbar = findViewById(R.id.detailed_log_toolbar);
        SystemBarInsets.apply(((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        recyclerView = findViewById(R.id.detailed_log_recycler_view);
        swipeRefreshLayout = findViewById(R.id.detailed_log_swipe_refresh);
        emptyText = findViewById(R.id.empty_text);

        logDao = App.getInstance().getLogDao();
        executorService = Executors.newSingleThreadExecutor();
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
            
            // Set title to app name or package name
            String title = appName;
            if (title == null || title.isEmpty()) {
                title = packageName;
            }
            if (title == null || title.isEmpty()) {
                title = getString(R.string.uid_label_format, uid);
            }
            getSupportActionBar().setTitle(title);
            getSupportActionBar().setSubtitle(getString(R.string.connection_details));
        }
    }

    private void setupRecyclerView() {
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new LogAdapter(new ArrayList<>());
        recyclerView.setAdapter(adapter);

        swipeRefreshLayout.setOnRefreshListener(this::loadDetailedLogs);
    }

    private void setupAutoRefresh() {
        autoRefreshHandler = new Handler(Looper.getMainLooper());
        autoRefreshRunnable = new Runnable() {
            @Override
            public void run() {
                if (autoRefreshEnabled) {
                    loadDetailedLogs();
                    autoRefreshHandler.postDelayed(this, 5000); // Refresh every 5 seconds
                }
            }
        };
        autoRefreshHandler.postDelayed(autoRefreshRunnable, 5000);
    }

    private void loadDetailedLogs() {
        if (packageName == null || packageName.isEmpty()) {
            swipeRefreshLayout.setRefreshing(false);
            showEmptyState();
            return;
        }

        executorService.execute(() -> {
            try {
                List<LogEntry> logs = logDao.getLogsByPackage(packageName, 1000);
                
                runOnUiThread(() -> {
                    if (logs != null && !logs.isEmpty()) {
                        adapter.updateLogs(logs);
                        hideEmptyState();
                    } else {
                        showEmptyState();
                    }
                    swipeRefreshLayout.setRefreshing(false);
                });
            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() -> {
                    showEmptyState();
                    swipeRefreshLayout.setRefreshing(false);
                });
            }
        });
    }

    private void showEmptyState() {
        emptyText.setVisibility(View.VISIBLE);
        recyclerView.setVisibility(View.GONE);
    }

    private void hideEmptyState() {
        emptyText.setVisibility(View.GONE);
        recyclerView.setVisibility(View.VISIBLE);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        autoRefreshEnabled = false;
        if (autoRefreshHandler != null) {
            autoRefreshHandler.removeCallbacks(autoRefreshRunnable);
        }
        if (executorService != null) {
            executorService.shutdown();
        }
    }
}
