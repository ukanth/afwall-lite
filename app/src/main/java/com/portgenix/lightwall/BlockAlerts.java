package com.portgenix.lightwall;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;

import java.util.HashMap;
import java.util.Map;

/** Session review queue with optional individual notifications. All mutable state belongs to the main thread. */
final class BlockAlerts {
    static final String ACTION = "com.portgenix.lightwall.BLOCK_ACTION";
    private static final String OTHER = "unattributed";
    private static final int ID = 2000;
    private static final long UPDATE_MS = 5000;
    private static final long COOLDOWN_MS = 60000;
    private final Context context;
    private final NotificationManager manager;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Card> cards = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private boolean closed;
    private static final String INDIVIDUAL = "individual_block_alerts";
    private long pausedUntil;
    private final Runnable resume = () -> setPaused(false);

    boolean paused() { return SystemClock.elapsedRealtime() < pausedUntil; }

    void setPaused(boolean pause) {
        handler.removeCallbacks(resume);
        pausedUntil = pause ? SystemClock.elapsedRealtime() + 3600000L : 0;
        if (pause) {
            cancelIndividual();
            handler.postDelayed(resume, 3600000L);
        }
        refresh();
    }

    private void refresh() {
        FirewallVpnService vpn = FirewallVpnService.getInstance();
        if (vpn != null && vpn.blockAlerts() == this) vpn.refreshPersistentNotification();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener settings = (preferences, key) -> {
        if ("notify_blocks".equals(key)) {
            if (!preferences.getBoolean(key, true)) clear();
            refresh();
        } else if (INDIVIDUAL.equals(key) && !preferences.getBoolean(key, false)) {
            cancelIndividual();
        }
    };

    void start() {
        clear();
        prefs.registerOnSharedPreferenceChangeListener(settings);
    }

    java.util.List<Card> review() {
        java.util.List<Card> entries = new java.util.ArrayList<>(cards.values());
        entries.sort((a, b) -> Integer.compare(b.count, a.count));
        return entries;
    }

    String summary(String header) {
        StringBuilder text = new StringBuilder(header);
        if (new PreferencesManager(context).isAppLockEnabled()) return text.toString();
        int shown = 0;
        for (Card card : review()) {
            if (++shown > 3) break;
            text.append("\n").append(card.name).append(" · ").append(card.count);
        }
        return text.toString();
    }

    int total;
    private String activeNetwork;
    private java.util.Set<Integer> allowed = java.util.Collections.emptySet();

    // A new routing plan can invalidate a pending or displayed action.
    void routingChanged(String network, java.util.Set<Integer> bypassUids) {
        handler.post(() -> {
            if (closed) return;
            activeNetwork = network;
            allowed = bypassUids;
            for (Card card : new java.util.ArrayList<>(cards.values())) {
                if (!network.equals(card.network) || card.profile != ProfileManager.getActiveId(context)
                        || (!OTHER.equals(card.key) && allowed.contains(card.uid))) remove(card.key);
            }
        });
    }

    BlockAlerts(Context context) {
        this.context = context;
        manager = context.getSystemService(NotificationManager.class);
        prefs = context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE);
    }

    static boolean uniqueOwner(int uid, String pkg, String[] owners) {
        int appId = uid % 100000;
        return appId >= 10000 && appId < 20000 && pkg != null && pkg.contains(".")
                && owners != null && owners.length == 1 && pkg.equals(owners[0]);
    }

    static boolean muted(Context context, String pkg) {
        return context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE)
                .getBoolean("mute_blocks_" + pkg, false);
    }

    static void setMuted(Context context, String pkg, boolean muted) {
        context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE).edit()
                .putBoolean("mute_blocks_" + pkg, muted).apply();
        FirewallVpnService vpn = FirewallVpnService.getInstance();
        if (vpn != null && muted) vpn.blockAlerts().remove(pkg);
    }

    void record(String name, String pkg, int uid, String network, String destination) {
        // Resolve ownership on the logger thread, never from an app label.
        boolean known = uniqueOwner(uid, pkg, uid < 0 ? null : context.getPackageManager().getPackagesForUid(uid));
        String key = known ? pkg : OTHER;
        long profile = ProfileManager.getActiveId(context);
        handler.post(() -> {
            if (closed || !prefs.getBoolean("notify_blocks", true)) return;
            total++;
            if (!paused()) refresh();
            long now = SystemClock.elapsedRealtime();
            if ((known && allowed.contains(uid)) || (activeNetwork != null && !activeNetwork.equals(network))) return;
            if (muted(context, key) || cooldowns.getOrDefault(key, 0L) > now
                    || profile != ProfileManager.getActiveId(context)) return;
            Card card = cards.get(key);
            if (card == null || card.profile != profile || !card.network.equals(network)
                    || (known && card.uid != uid)) {
                card = new Card(key, known ? name : context.getString(R.string.notif_connection_blocked_title),
                        uid, network, profile);
                cards.put(key, card);
            }
            card.count++;
            card.destination = destination;
            if (!paused() && prefs.getBoolean(INDIVIDUAL, false) && !card.pending) {
                card.pending = true;
                handler.postDelayed(card, Math.max(0, card.nextUpdate - now));
            }
        });
    }

    final class Card implements Runnable {
        final String key, name, network;
        final int uid;
        final long profile;
        final long firstSeen = System.currentTimeMillis();
        final String token = java.util.UUID.randomUUID().toString();
        int count;
        String destination;
        long nextUpdate;
        boolean pending;

        Card(String key, String name, int uid, String network, long profile) {
            this.key = key;
            this.name = name;
            this.uid = uid;
            this.network = network;
            this.profile = profile;
        }

        boolean known() { return !OTHER.equals(key); }

        Uri target(String choice) {
            return new Uri.Builder().scheme("lightwall").authority("block")
                    .appendPath(key).appendPath(token).appendPath(choice).build();
        }

        PendingIntent action(String choice) {
            Intent intent = new Intent(context, NotificationActionReceiver.class).setAction(ACTION)
                    .setData(target(choice));
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        }

        @Override public void run() {
            pending = false;
            if (paused() || !prefs.getBoolean(INDIVIDUAL, false) || cards.get(key) != this || profile != ProfileManager.getActiveId(context)
                    || !prefs.getBoolean("notify_blocks", true) || muted(context, key)) return;
            nextUpdate = SystemClock.elapsedRealtime() + UPDATE_MS;
            boolean known = !OTHER.equals(key);
            Intent logs = new Intent(context, LogViewerActivity.class)
                    .setData(Uri.fromParts("lightwall", key, null));
            if (known) logs.putExtra("filter_package", key);
            String summary = context.getString(R.string.block_card_summary, count, network,
                    ProfileManager.statusLabel(context, " · "));
            String detail = summary + "\n" + (known ? key + "\n" : "") + destination;
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, NotificationHelper.CHANNEL_ID_BLOCKS)
                    .setWhen(firstSeen)
                    .setSmallIcon(R.drawable.ic_block)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setContentTitle(known ? context.getString(R.string.block_card_title, name) : name)
                    .setContentText(summary)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(detail))
                    .setContentIntent(PendingIntent.getActivity(context, 0, logs,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setDeleteIntent(action("dismiss"))
                    .setSilent(true).setOnlyAlertOnce(true).setNumber(count);
            if (known && !new PreferencesManager(context).isAppLockEnabled()) {
                builder.addAction(R.drawable.ic_vpn, context.getString(R.string.block_five), action("five"))
                        .addAction(R.drawable.ic_vpn, context.getString(R.string.block_allow_all), action("allow"))
                        .addAction(R.drawable.ic_block, context.getString(R.string.block_mute), action("mute"));
            }
            manager.notify(key, ID, builder.build());
        }
    }

    void handle(Uri data, FirewallVpnService vpn) {
        if (paused() || !prefs.getBoolean(INDIVIDUAL, false)) return;
        apply(data, vpn, false);
    }

    void apply(Uri data, FirewallVpnService vpn, boolean unlocked) {
        if (data == null || data.getPathSegments().size() != 3) return;
        String key = data.getPathSegments().get(0);
        Card card = cards.get(key);
        if (card == null || !card.token.equals(data.getPathSegments().get(1))) return;
        String action = data.getLastPathSegment();
        if ("dismiss".equals(action)) {
            remove(key);
            cooldowns.put(key, SystemClock.elapsedRealtime() + COOLDOWN_MS);
            return;
        }
        if (OTHER.equals(key) || card.profile != ProfileManager.getActiveId(context)
                || !prefs.getBoolean("notify_blocks", true) || (!unlocked && new PreferencesManager(context).isAppLockEnabled())
                || !uniqueOwner(card.uid, key, context.getPackageManager().getPackagesForUid(card.uid))) return;
        remove(key);
        if ("mute".equals(action)) {
            setMuted(context, key, true);
        } else if ("five".equals(action)) {
            vpn.setTemporary(card.uid, new TemporaryRules.Rule(true, TemporaryRules.Duration.FIVE,
                    SystemClock.elapsedRealtime()));
        } else if ("allow".equals(action)) {
            App.getInstance().getConnectivityDao().insertOrUpdateConnectivity(RulePolicy.ruleFor(context, key, true));
            NotificationActionReceiver.savedRuleRevision++;
            vpn.setTemporary(card.uid, null);
        }
    }

    void remove(String key) {
        Card old = cards.remove(key);
        if (old != null) handler.removeCallbacks(old);
        if (prefs.getBoolean(INDIVIDUAL, false)) manager.cancel(key, ID);
        if (old != null) refresh();
    }

    void clear() {
        handler.removeCallbacksAndMessages(null);
        cards.clear();
        cooldowns.clear();
        total = 0;
        pausedUntil = 0;
        cancelIndividual();
    }

    private void cancelIndividual() {
        for (android.service.notification.StatusBarNotification n : manager.getActiveNotifications()) {
            if (n.getId() == ID) manager.cancel(n.getTag(), ID);
        }
    }

    void close() {
        closed = true;
        prefs.unregisterOnSharedPreferenceChangeListener(settings);
        clear();
    }
}
