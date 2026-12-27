package com.portgenix.lightwall;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FirewallVpnService extends VpnService {

    private static final String TAG = "FirewallVpnService";
    private static final String CHANNEL_ID = "AFWall_VPN_Channel";
    private static final int NOTIFICATION_ID = 1;

    public static final String ACTION_STATE_CHANGED = "com.portgenix.lightwall.FIREWALL_STATE_CHANGED";
    public static final String ACTION_STOP_VPN = "com.portgenix.lightwall.STOP_VPN";
    public static final String ACTION_REFRESH_RULES = "com.portgenix.lightwall.REFRESH_RULES";

    static final String TUNNEL_ADDRESS = "10.0.0.2";

    // The service that is up, null while the firewall is off
    private static volatile FirewallVpnService instance;

    // Only touched under ruleLock, like the interface it serves
    private BlockingTunnel tunnel;
    private boolean refreshFailed;
    private boolean recoveryStart;

    // Only called by the dashboard worker. Never wait for ruleLock on the UI thread.
    FirewallHealth snapshot() {
        synchronized (ruleLock) {
            ParcelFileDescriptor fd = vpnInterface;
            boolean open = fd != null && fd.getFileDescriptor() != null && fd.getFileDescriptor().valid();
            boolean reading = tunnel != null && tunnel.isAlive();
            RoutingPlan plan = appliedPlan;
            return new FirewallHealth(open, reading, refreshFailed, recoveryStart,
                    plan == null ? null : plan.network, plan == null ? null : plan.status,
                    plan == null ? -1 : plan.profileId, plan != null && plan.allowlist,
                    plan == null ? java.util.Collections.emptySet() : plan.bypassUids,
                    plan == null ? 0 : plan.temporaryCount);
        }
    }

    private ParcelFileDescriptor vpnInterface;

    private NotificationHelper notificationHelper;

    BlockAlerts blockAlerts() { return notificationHelper.alerts; }
    private UidResolver uidResolver;
    private ConnectionLogger connectionLogger;

    // Per-network rules (WiFi/Mobile/Roaming/...) are baked into the VPN's per-app
    // routing at setup time, so the VPN must be rebuilt when the network type changes.
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private android.net.ConnectivityManager.NetworkCallback networkCallback;
    private volatile NetworkStateManager.NetworkType appliedNetworkType;
    // Last network reported to the UI, NONE included; only touched under ruleLock
    private NetworkStateManager.NetworkType announcedNetworkType;
    private final NewAppReceiver newAppReceiver = new NewAppReceiver();
    private android.content.BroadcastReceiver packageReceiver;
    private final Runnable packageChangeRefresh = () -> requestRuleRefresh(false);
    private final Runnable networkChangeCheck = () -> requestRuleRefresh(true);

    // Rebuilding the VPN (package query, DB read, Builder.establish() binder call) can take
    // seconds on a loaded device; the service shares the main thread with the UI, so rebuilds
    // run here, one at a time. ruleLock also lets stop/destroy wait for an in-flight rebuild.
    private final ExecutorService ruleExecutor = Executors.newSingleThreadExecutor();
    private final Object ruleLock = new Object();

    // The ongoing notification shows the blocked count; don't re-post it on every block
    private static final long PERSISTENT_NOTIFICATION_INTERVAL_MS = 5000;
    private boolean summaryPending;
    private long lastPersistentNotificationUpdate = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        recoveryStart = FirewallRecovery.isWanted(this);
        instance = this;

        // App names are resolved lazily by the logger: nothing here scans installed packages,
        // since onCreate runs on the main thread shared with the UI
        notificationHelper = new NotificationHelper(this);
        blockAlerts().start();
        uidResolver = new UidResolver(this);
        connectionLogger = new ConnectionLogger(this, notificationHelper);

        createNotificationChannel();
        
        // Start foreground with proper type for Android 14+ (API 34+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, createNotification(), 
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, createNotification());
        }

        // Notify VPN connected
        notificationHelper.notifyVpnStateChanged(true);

        registerNetworkCallback();
        registerPackageReceiver();
        android.content.IntentFilter screen = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        screen.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, screen);

        // Building the VPN is slow (package query, DB read, establish()); keep it off the
        // main thread shared with the UI, serialized with later rebuilds
        ruleExecutor.execute(() -> {
            synchronized (ruleLock) {
                if (instance != this) return;
                vpnInterface = establishInterface(computeRoutingPlan());
                if (vpnInterface == null) {
                    // e.g. VPN consent revoked, or another VPN app took over
                    FirewallRecovery.setWanted(this, false);
                    stopSelf();
                    return;
                }
                try
                {
                    startTunnel();
                    FirewallRecovery.setWanted(this, true);
                    notificationHelper.cancelVpnStartFailed();
                    broadcastState(true);
                    Log.i(TAG, "VPN Service Started");
                }
                catch (IOException e)
                {
                    Log.e(TAG, "Could not start the tunnel", e);
                    closeInterface();
                    stopSelf();
                }
            }
        });
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_channel_name),
                NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription(getString(R.string.vpn_channel_description));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    final TemporaryRules temporary = new TemporaryRules();
    private final android.app.AlarmManager.OnAlarmListener expiryAlarm = () -> expireTemporary(null);
    private final Runnable retryRefresh = () -> requestRuleRefresh(false);
    private final android.content.BroadcastReceiver screenReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            expireTemporary(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())
                    ? TemporaryRules.Duration.SCREEN_OFF : null);
        }
    };

    void setTemporary(int uid, TemporaryRules.Rule rule) {
        if (uid == android.os.Process.myUid()) return;
        temporary.put(uid, rule);
        temporaryChanged();
    }

    void endTemporary() {
        temporary.clear();
        temporaryChanged();
    }

    private void expireTemporary(TemporaryRules.Duration event) {
        if (temporary.expire(android.os.SystemClock.elapsedRealtime(), event)) temporaryChanged();
    }

    private void temporaryChanged() {
        updateTemporaryAlarm();
        requestRuleRefresh(false);
    }

    private void updateTemporaryAlarm() {
        if (instance != this) return;
        android.app.AlarmManager alarms = getSystemService(android.app.AlarmManager.class);
        alarms.cancel(expiryAlarm);
        long next = temporary.nextDeadline();
        if (next != Long.MAX_VALUE) {
            alarms.setExact(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, next,
                    TAG, expiryAlarm, mainHandler);
        }
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, createNotification());
    }

    private Notification createNotification() {
        Intent mainIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this, 0, mainIntent,
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0
        );

        Intent stopIntent = new Intent(this, FirewallVpnService.class);
        stopIntent.setAction(ACTION_STOP_VPN);
        PendingIntent stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setOnlyAlertOnce(true).setSilent(true).setShowWhen(false);
        int count = temporary.size();
        String contentText = getString(R.string.vpn_notification_text);
        if (notificationHelper.isBlockNotificationsEnabled()) {
            BlockAlerts alerts = blockAlerts();
            String status = new NetworkStateManager(this).getNetworkTypeString() + " · "
                    + ProfileManager.statusLabel(this, " · ");
            contentText = alerts.paused() ? getString(R.string.block_paused)
                    : getString(R.string.block_overview, status, alerts.total);
            builder.setStyle(new NotificationCompat.BigTextStyle()
                    .bigText(alerts.paused() ? contentText : alerts.summary(contentText)));
            Intent review = new Intent(this, MainActivity.class).setAction(MainActivity.REVIEW_BLOCKS)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            builder.addAction(R.drawable.ic_block, getString(R.string.block_review),
                    PendingIntent.getActivity(this, 10, review, PendingIntent.FLAG_IMMUTABLE));
            if (count == 0) {
                Intent pause = new Intent(this, NotificationActionReceiver.class)
                        .setAction(NotificationActionReceiver.PAUSE_ALERTS)
                        .putExtra("pause", !alerts.paused());
                builder.addAction(R.drawable.ic_back, getString(alerts.paused()
                                ? R.string.block_resume : R.string.block_pause),
                        PendingIntent.getBroadcast(this, 11, pause,
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
        }
        if (count > 0) {
            Intent end = new Intent(this, NotificationActionReceiver.class)
                    .setAction(NotificationActionReceiver.END_TEMPORARY);
            builder.addAction(R.drawable.ic_back, getString(R.string.temporary_end_all, count),
                    PendingIntent.getBroadcast(this, 0, end, PendingIntent.FLAG_IMMUTABLE));
        }
        return builder
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_vpn)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_back, getString(R.string.vpn_notification_stop), stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build();
    }

    /**
     * Refresh the persistent VPN notification with updated stats.
     * Called after block events (main thread); rate-limited.
     */
    private final Runnable pendingSummary = this::refreshPersistentNotification;

    public void refreshPersistentNotification() {
        if (instance != this) return;
        long now = android.os.SystemClock.elapsedRealtime();
        long delay = lastPersistentNotificationUpdate + PERSISTENT_NOTIFICATION_INTERVAL_MS - now;
        if (delay > 0) {
            if (!summaryPending) {
                summaryPending = true;
                mainHandler.postDelayed(pendingSummary, delay);
            }
            return;
        }
        summaryPending = false;
        mainHandler.removeCallbacks(pendingSummary);
        lastPersistentNotificationUpdate = now;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, createNotification());
        }
    }

    private void onPlanApplied(RoutingPlan plan) {
        appliedPlan = plan;
        refreshFailed = !plan.complete;
        mainHandler.post(this::refreshPersistentNotification);
        blockAlerts().routingChanged(plan.network.toString(), plan.bypassUids);
        appliedNetworkType = plan.network;
        announcedNetworkType = plan.network;
        if (connectionLogger != null) connectionLogger.setNetworkType(plan.network);
    }

    /** Tells the UI the firewall state and the network the rules were applied for. */
    private void broadcastState(boolean running) {
        Intent intent = new Intent(ACTION_STATE_CHANGED).putExtra("running", running);
        if (running && appliedNetworkType != null) {
            intent.putExtra("network", appliedNetworkType.name());
        }
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        FirewallTileService.requestUpdate(this);
        FirewallWidgetProvider.updateAll(this);
    }

    /** Which apps bypass the VPN (have network access) on a given network. */
    private static final class RoutingPlan {
        final NetworkStateManager.NetworkType network;
        final java.util.List<String> bypassPackages = new java.util.ArrayList<>();
        // Routing is per UID, and a reinstalled app gets a new UID under the same name
        final java.util.Set<Integer> bypassUids = new java.util.HashSet<>();

        boolean complete;
        int temporaryCount;
        long profileId;
        boolean allowlist;
        String status;
        final java.util.List<String> dnsServers;

        RoutingPlan(NetworkStateManager.NetworkType network, java.util.List<String> dnsServers) {
            this.network = network;
            this.dnsServers = dnsServers;
        }

        boolean sameRouting(RoutingPlan other) {
            return other != null && dnsServers.equals(other.dnsServers) && bypassUids.equals(other.bypassUids)
                    && new java.util.HashSet<>(bypassPackages).equals(new java.util.HashSet<>(other.bypassPackages));
        }
    }

    // Plan behind the current interface; only touched under ruleLock
    private RoutingPlan appliedPlan;

    /**
     * Decides per-app routing for the current network and mode.
     *
     * ALLOWLIST MODE (default): Route ALL through VPN, then bypass ALLOWED apps
     *   - Checked apps: bypass VPN → use system network → have internet
     *   - Unchecked apps: go through VPN → we drop packets → no internet
     * DENYLIST MODE: Route ALL through VPN, then bypass UNBLOCKED apps
     *   - Checked apps: go through VPN → we drop packets → no internet
     *   - Unchecked apps: bypass VPN → use system network → have internet
     * Apps installed later are covered by the VPN automatically (blocked) until a new plan.
     */
    private RoutingPlan computeRoutingPlan() {
        boolean isAllowlistMode = RulePolicy.isAllowlistMode(this);
        NetworkStateManager.NetworkType currentNetwork =
                new NetworkStateManager(this).getCurrentNetworkType();
        RoutingPlan plan = new RoutingPlan(currentNetwork, DnsSetting.servers(this));
        plan.profileId = ProfileManager.getActiveId(this);
        plan.allowlist = isAllowlistMode;
        plan.status = ProfileManager.statusLabel(this, " · ");

        try {
            android.content.pm.PackageManager pm = getPackageManager();
            java.util.List<android.content.pm.ApplicationInfo> apps = pm.getInstalledApplications(0);

            // One batch query instead of one per app
            java.util.List<dao.Connectivity> allRules = App.getInstance().getConnectivityDao().getAllConnectivity();
            java.util.HashMap<String, dao.Connectivity> rulesMap = new java.util.HashMap<>(allRules.size());
            for (dao.Connectivity rule : allRules) {
                rulesMap.put(rule.getPackageName(), rule);
            }

            TemporaryRules.Duration event = appliedNetworkType != null && currentNetwork != appliedNetworkType
                    ? TemporaryRules.Duration.NETWORK_CHANGE : null;
            if (temporary.expire(android.os.SystemClock.elapsedRealtime(), event)) {
                mainHandler.post(this::updateTemporaryAlarm);
            }
            java.util.Map<Integer, TemporaryRules.Rule> overrides = temporary.snapshot();
            plan.temporaryCount = overrides.size();
            int noRuleCount = 0;
            for (android.content.pm.ApplicationInfo app : apps) {
                boolean bypass;
                // Always allow our own app to avoid blocking the firewall itself
                if (app.packageName.equals(getPackageName())) {
                    bypass = true;
                } else {
                    dao.Connectivity rule = rulesMap.get(app.packageName);
                    // No rule means unchecked: blocked in ALLOWLIST mode, allowed in DENYLIST mode
                    if (rule == null) noRuleCount++;
                    boolean isChecked = RulePolicy.isCheckedOnNetwork(rule, currentNetwork);
                    TemporaryRules.Rule override = overrides.get(app.uid);
                    bypass = override != null ? override.allow : RulePolicy.isAllowed(isChecked, isAllowlistMode);
                }
                if (bypass) {
                    plan.bypassPackages.add(app.packageName);
                    plan.bypassUids.add(app.uid);
                }
            }

            plan.complete = true;
            Log.i(TAG, "Routing plan: mode=" + (isAllowlistMode ? "ALLOWLIST" : "DENYLIST") +
                     ", network=" + currentNetwork +
                     ", dns=" + plan.dnsServers +
                     ", " + plan.bypassPackages.size() + " of " + apps.size() + " apps bypass VPN (internet), " +
                     noRuleCount + " apps with no rule (" + (isAllowlistMode ? "blocked" : "allowed") + " by default)" +
                     ", " + rulesMap.size() + " rules in DB");
        } catch (Exception e) {
            Log.e(TAG, "Error computing per-app VPN routing", e);
        }
        return plan;
    }

    /**
     * Establishes a VPN interface for the plan; null on failure. Establishing while another
     * interface of ours is up switches routing over to the new one, so callers close the
     * previous interface only afterwards.
     */
    private ParcelFileDescriptor establishInterface(RoutingPlan plan) {
        Builder builder = new Builder();
        // IPv4 configuration
        builder.addAddress(TUNNEL_ADDRESS, 32);
        builder.addRoute("0.0.0.0", 0);

        // IPv6 configuration
        builder.addAddress("fd00::1", 128);
        builder.addRoute("::", 0);

        // Without a server of its own the VPN would leave DNS requests to the network (leak)
        for (String server : plan.dnsServers) builder.addDnsServer(server);

        for (String packageName : plan.bypassPackages) {
            try {
                builder.addDisallowedApplication(packageName);
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                plan.complete = false;
                Log.w(TAG, "Package not found: " + packageName);
            }
        }

        Intent configIntent = new Intent(this, MainActivity.class);
        PendingIntent configPendingIntent = PendingIntent.getActivity(
            this, 0, configIntent,
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0
        );

        builder.setSession(getString(R.string.vpn_session_name))
            .setConfigureIntent(configPendingIntent)
            .setBlocking(false)
            .setMtu(1400);  // Reduced MTU to avoid fragmentation overhead

        ParcelFileDescriptor established = null;
        try {
            established = builder.establish();
        } catch (Exception e) {
            Log.e(TAG, "establish() failed", e);
        }
        if (established == null) {
            Log.e(TAG, "Failed to establish VPN interface");
        } else {
            onPlanApplied(plan);
        }
        return established;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP_VPN.equals(intent.getAction())) {
            Log.d(TAG, "Received ACTION_STOP_VPN, stopping service");
            ruleExecutor.shutdownNow();
            // Properly stop the VPN (after any in-flight rebuild, which could re-establish it)
            synchronized (ruleLock) {
                FirewallRecovery.setWanted(this, false);
                stopTunnel();
                closeInterface();
            }
            stopSelf();
            return START_NOT_STICKY;
        }

        if (intent != null && ACTION_REFRESH_RULES.equals(intent.getAction())) {
            requestRuleRefresh(false);
            return START_STICKY;
        }

        return START_STICKY;
    }

    /**
     * Rebuild the VPN off the main thread.
     * @param onlyIfNetworkChanged skip unless the network type or DNS servers differ from the applied ones
     */
    private void requestRuleRefresh(boolean onlyIfNetworkChanged) {
        try {
            ruleExecutor.execute(() -> {
                synchronized (ruleLock) {
                    if (instance != this) return;
                    if (onlyIfNetworkChanged) {
                        NetworkStateManager.NetworkType current =
                                new NetworkStateManager(this).getCurrentNetworkType();
                        // The UI shows the current network even when no rule has to change
                        if (current != announcedNetworkType) {
                            announcedNetworkType = current;
                            broadcastState(true);
                        }
                        if (current == NetworkStateManager.NetworkType.NONE
                                || current == appliedNetworkType && appliedPlan != null
                                && DnsSetting.servers(this).equals(appliedPlan.dnsServers)) return;
                        Log.i(TAG, "Network changed " + appliedNetworkType + " -> " + current
                                + ", re-applying rules");
                    }
                    refreshFirewallRules();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // Service is shutting down
        }
    }

    /**
     * Rebuild per-app routing. The new interface is established before the old one is
     * closed: closing first leaves a window in which every app, blocked ones included,
     * falls back to the unfiltered network.
     */
    public void refreshFirewallRules() {
        if (connectionLogger != null) connectionLogger.refreshUidCache();
        if (uidResolver != null) uidResolver.clearCache();

        RoutingPlan plan = computeRoutingPlan();
        if (vpnInterface != null && plan.sameRouting(appliedPlan)) {
            // Same apps allowed as now (e.g. a network change that doesn't alter any rule, or
            // an app installed in Allowlist mode, which the VPN already covers): rebuilding
            // would only churn the interface
            onPlanApplied(plan);
            broadcastState(true);
            Log.i(TAG, "Routing unchanged, interface kept");
            return;
        }

        ParcelFileDescriptor fresh = establishInterface(plan);
        mainHandler.removeCallbacks(retryRefresh);
        if (fresh == null) {
            refreshFailed = true;
            broadcastState(true);
            mainHandler.postDelayed(retryRefresh, 5000);
            // Keep enforcing the previous rules rather than dropping protection
            Log.e(TAG, "Rule refresh failed; previous rules stay active");
            return;
        }

        stopTunnel();
        closeInterface();
        vpnInterface = fresh;
        try {
            startTunnel();
            broadcastState(true);
            Log.i(TAG, "Firewall rules re-applied");
        } catch (IOException e) {
            Log.e(TAG, "Failed to restart the tunnel", e);
            stopSelf();
        }
    }

    public UidResolver getUidResolver() {
        return uidResolver;
    }

    public ConnectionLogger getConnectionLogger() {
        return connectionLogger;
    }

    public static FirewallVpnService getInstance() {
        return instance;
    }

    public static boolean isRunning() {
        return instance != null;
    }

    private void registerNetworkCallback() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        if (cm == null) return;
        networkCallback = new android.net.ConnectivityManager.NetworkCallback() {
            private void schedule() {
                // Debounce: transitions fire several callbacks in quick succession
                mainHandler.removeCallbacks(networkChangeCheck);
                mainHandler.postDelayed(networkChangeCheck, 1500);
            }
            @Override public void onAvailable(android.net.Network network) { schedule(); }
            @Override public void onLost(android.net.Network network) { schedule(); }
            @Override public void onCapabilitiesChanged(android.net.Network network,
                    android.net.NetworkCapabilities caps) { schedule(); }
            @Override public void onLinkPropertiesChanged(android.net.Network network,
                    android.net.LinkProperties properties) { schedule(); } // e.g. new DNS servers
        };
        try {
            // NOT_VPN: our own interface coming and going on each rebuild is not a network change
            cm.registerNetworkCallback(new android.net.NetworkRequest.Builder()
                    .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(), networkCallback);
        } catch (Exception e) {
            Log.e(TAG, "Failed to register network callback", e);
            networkCallback = null;
        }
    }

    /**
     * Manifest receivers no longer get PACKAGE_ADDED (Android 8+ implicit broadcast limits),
     * so listen while the firewall runs: notify the user and rebuild the VPN so the new
     * app's UID gets the right routing (it would otherwise stay in the VPN, i.e. blocked).
     */
    private void registerPackageReceiver() {
        packageReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context context, Intent intent) {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
                if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())) {
                    int uid = intent.getIntExtra(Intent.EXTRA_UID, -1);
                    if (temporary.get(uid) != null) setTemporary(uid, null);
                } else {
                    newAppReceiver.onReceive(context, intent);
                }
                mainHandler.removeCallbacks(packageChangeRefresh);
                mainHandler.postDelayed(packageChangeRefresh, 1000);
            }
        };
        android.content.IntentFilter filter = new android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        registerReceiver(packageReceiver, filter);
    }

    private void unregisterNetworkCallback() {
        mainHandler.removeCallbacks(networkChangeCheck);
        if (networkCallback == null) return;
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        try {
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (Exception e) {
            Log.w(TAG, "Failed to unregister network callback", e);
        }
        networkCallback = null;
    }

    /** Another VPN took over, or the user revoked consent: don't fight it after a crash. */
    @Override
    public void onRevoke() {
        FirewallRecovery.setWanted(this, false);
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
        mainHandler.removeCallbacks(pendingSummary);
        unregisterReceiver(screenReceiver);
        getSystemService(android.app.AlarmManager.class).cancel(expiryAlarm);
        mainHandler.removeCallbacks(retryRefresh);
        unregisterNetworkCallback();
        mainHandler.removeCallbacks(packageChangeRefresh);
        if (packageReceiver != null) {
            unregisterReceiver(packageReceiver);
            packageReceiver = null;
        }
        ruleExecutor.shutdownNow();
        synchronized (ruleLock) {
            // Not before an in-flight rebuild is done with them
            stopTunnel();
            closeInterface();
        }

        // Cleanup connection logger
        if (connectionLogger != null) {
            connectionLogger.shutdown();
            connectionLogger = null;
        }

        // Clear UID resolver cache
        if (uidResolver != null) {
            uidResolver.clearCache();
            uidResolver = null;
        }

        // Notify VPN disconnected
        if (notificationHelper != null) {
            blockAlerts().close();
            notificationHelper.notifyVpnStateChanged(false);
        }

        broadcastState(false);

        Log.i(TAG, "VPN Service Stopped");
    }

    private void startTunnel() throws IOException {
        tunnel = new BlockingTunnel(this, vpnInterface.getFileDescriptor(), uidResolver, connectionLogger);
        tunnel.start();
    }

    /** Call before closing the interface: the kernel keeps it up while the tunnel polls it. */
    private void stopTunnel() {
        if (tunnel != null) tunnel.stop();
        tunnel = null;
    }

    private void closeInterface() {
        if (vpnInterface == null) return;
        try {
            vpnInterface.close();
        } catch (IOException e) {
            Log.w(TAG, "Error closing the VPN interface", e);
        }
        vpnInterface = null;
    }
}
