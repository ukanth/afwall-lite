package com.portgenix.lightwall;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.List;

import dao.Connectivity;
import dao.ConnectivityDao;
import dao.ConnectivityDatabase;
import dao.Profile;
import dao.ProfileDao;

/**
 * Profiles: named rule sets, each with its own mode.
 *
 * The active profile's rules are the live {@link Connectivity} table, so the VPN service,
 * the app list and notification actions are unaware of profiles. Switching snapshots the
 * live rules and mode into the outgoing profile and loads the incoming one, in one
 * transaction, then re-applies the rules. The Default profile always exists and can be
 * renamed but not deleted.
 *
 * Everything except the preference getters touches Room: call off the main thread.
 */
public final class ProfileManager {

    private static final String TAG = "ProfileManager";

    public static final String PREF_ENABLED = "profiles_enabled";
    private static final String PREF_ACTIVE_ID = "active_profile_id";
    private static final String PREF_DEFAULT_ID = "default_profile_id";
    // Cached for the tile and widget, which can't query Room on the main thread
    private static final String PREF_ACTIVE_NAME = "active_profile_name";

    public static final int MAX_NAME_LENGTH = 30;

    private ProfileManager() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(RulePolicy.PREFS, Context.MODE_PRIVATE);
    }

    /** Profiles are on in settings. */
    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(PREF_ENABLED, false);
    }

    public static long getActiveId(Context context) {
        return prefs(context).getLong(PREF_ACTIVE_ID, -1);
    }

    public static boolean isDefault(Context context, Profile profile) {
        return profile.id == prefs(context).getLong(PREF_DEFAULT_ID, -1);
    }

    private static ProfileDao profileDao() {
        return App.getInstance().getProfileDao();
    }

    private static ConnectivityDao rulesDao() {
        return App.getInstance().getConnectivityDao();
    }

    /**
     * Creates the Default profile from the current rules and mode the first time profiles
     * are used, and returns the active profile.
     */
    public static synchronized Profile ensureDefault(Context context) {
        Profile active = profileDao().getById(getActiveId(context));
        if (active != null) {
            // Keep the tile/widget label cache in step (missing if set up by an older build)
            if (!active.name.equals(prefs(context).getString(PREF_ACTIVE_NAME, null))) {
                prefs(context).edit().putString(PREF_ACTIVE_NAME, active.name).commit();
                notifyStatusViews(context);
            }
            return active;
        }

        // Active id lost (e.g. prefs restored without the DB): fall back to Default, then
        // the oldest profile, rather than creating a second Default
        Profile fallback = profileDao().getById(prefs(context).getLong(PREF_DEFAULT_ID, -1));
        List<Profile> all = profileDao().getAll();
        if (fallback == null && !all.isEmpty()) fallback = all.get(0);
        if (fallback != null) {
            prefs(context).edit()
                    .putLong(PREF_DEFAULT_ID, prefs(context).getLong(PREF_DEFAULT_ID, fallback.id))
                    .putLong(PREF_ACTIVE_ID, fallback.id)
                    .putString(PREF_ACTIVE_NAME, fallback.name)
                    .commit();
            applyRules(context);
            return fallback;
        }

        Profile profile = new Profile();
        profile.name = context.getString(R.string.profile_default_name);
        profile.allowlist = RulePolicy.isAllowlistMode(context);
        profile.created = System.currentTimeMillis();
        profile.id = profileDao().insert(profile);
        prefs(context).edit()
                .putLong(PREF_DEFAULT_ID, profile.id)
                .putLong(PREF_ACTIVE_ID, profile.id)
                .putString(PREF_ACTIVE_NAME, profile.name)
                .commit();
        applyRules(context); // same rules, but the running firewall records which profile it applied
        return profile;
    }

    public static List<Profile> list() {
        return profileDao().getAll();
    }

    public static Profile get(long id) {
        return profileDao().getById(id);
    }

    /** Rules in the profile; for the active one, the live rules. */
    public static int ruleCount(Context context, Profile profile) {
        if (profile.id == getActiveId(context)) return rulesDao().count();
        try {
            return new JSONArray(profile.rules).length();
        } catch (JSONException e) {
            return 0;
        }
    }

    /** Null if the name is usable, otherwise the reason to show. */
    public static String validateName(Context context, String name, long excludeId) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) return context.getString(R.string.profile_name_empty);
        if (trimmed.length() > MAX_NAME_LENGTH) {
            return context.getString(R.string.profile_name_too_long, MAX_NAME_LENGTH);
        }
        if (profileDao().countByName(trimmed, excludeId) > 0) {
            return context.getString(R.string.profile_name_taken);
        }
        return null;
    }

    /** The live rules as a snapshot string. */
    private static String snapshotLiveRules() {
        try {
            return RulesBackup.rulesToJson(rulesDao().getAllConnectivity()).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * New profile, either a copy of the active profile's rules or empty (every app falls
     * back to the mode's default: blocked in Allowlist, allowed in Denylist).
     */
    public static Profile create(Context context, String name, boolean copyActive, boolean allowlist) {
        Profile profile = new Profile();
        profile.name = name.trim();
        profile.allowlist = allowlist;
        profile.rules = copyActive ? snapshotLiveRules() : "[]";
        profile.created = System.currentTimeMillis();
        profile.id = profileDao().insert(profile);
        return profile;
    }

    public static Profile duplicate(Context context, long id, String name) {
        Profile source = profileDao().getById(id);
        Profile copy = new Profile();
        copy.name = name.trim();
        if (source.id == getActiveId(context)) {
            copy.allowlist = RulePolicy.isAllowlistMode(context);
            copy.rules = snapshotLiveRules();
        } else {
            copy.allowlist = source.allowlist;
            copy.rules = source.rules;
        }
        copy.created = System.currentTimeMillis();
        copy.id = profileDao().insert(copy);
        return copy;
    }

    public static void rename(Context context, long id, String name) {
        Profile profile = profileDao().getById(id);
        profile.name = name.trim();
        profileDao().update(profile);
        if (id == getActiveId(context)) {
            prefs(context).edit().putString(PREF_ACTIVE_NAME, profile.name).commit();
            notifyStatusViews(context);
        }
    }

    /** Deletes a profile; the active one hands over to Default first. Default is kept. */
    public static void delete(Context context, long id) {
        Profile profile = profileDao().getById(id);
        if (profile == null || isDefault(context, profile)) return;
        if (id == getActiveId(context)) {
            switchTo(context, prefs(context).getLong(PREF_DEFAULT_ID, -1));
        }
        profileDao().delete(profile);
    }

    /**
     * Makes {@code id} the active profile: the outgoing profile keeps a snapshot of the live
     * rules and mode, the incoming one's rules and mode become live, and the VPN re-applies.
     */
    public static void switchTo(Context context, long id) {
        long activeId = getActiveId(context);
        if (id == activeId) return;
        Profile target = profileDao().getById(id);
        if (target == null) return;

        List<Connectivity> incoming;
        try {
            incoming = RulesBackup.rulesFromJson(new JSONArray(target.rules));
        } catch (JSONException e) {
            Log.e(TAG, "Unreadable rules in profile " + id, e);
            return;
        }

        ConnectivityDatabase.getInstance(context).runInTransaction(() -> {
            Profile outgoing = profileDao().getById(activeId);
            if (outgoing != null) {
                outgoing.rules = snapshotLiveRules();
                outgoing.allowlist = RulePolicy.isAllowlistMode(context);
                profileDao().update(outgoing);
            }
            rulesDao().deleteAll();
            rulesDao().insertOrUpdateAll(incoming);
        });

        RulePolicy.setAllowlistMode(context, target.allowlist);
        prefs(context).edit()
                .putLong(PREF_ACTIVE_ID, id)
                .putString(PREF_ACTIVE_NAME, target.name)
                .commit();
        applyRules(context);
        notifyStatusViews(context);
        // The main screen may be open, and with the firewall off the service won't tell it
        LocalBroadcastManager.getInstance(context).sendBroadcast(
                new Intent(FirewallVpnService.ACTION_STATE_CHANGED)
                        .putExtra("running", FirewallVpnService.isRunning()));
    }

    /** Turns profiles off, falling back to Default (and its rules) if another is active. */
    public static void disable(Context context) {
        long defaultId = prefs(context).getLong(PREF_DEFAULT_ID, -1);
        if (defaultId != -1) switchTo(context, defaultId);
        prefs(context).edit().putBoolean(PREF_ENABLED, false).commit();
        notifyStatusViews(context);
    }

    /**
     * Mode, plus the active profile when profiles are on ("Allowlist · Home"), for the
     * tile and widget. No Room access: safe on the main thread.
     */
    public static String statusLabel(Context context, String separator) {
        String mode = context.getString(RulePolicy.isAllowlistMode(context)
                ? R.string.allowlist : R.string.denylist);
        String name = prefs(context).getString(PREF_ACTIVE_NAME, null);
        return isEnabled(context) && name != null ? mode + separator + name : mode;
    }

    /** Refresh the Quick Settings tile and widgets, which show the profile name. */
    public static void notifyStatusViews(Context context) {
        FirewallTileService.requestUpdate(context);
        FirewallWidgetProvider.updateAll(context);
    }

    /** All profiles for a backup; the active one carries the live rules and mode. */
    public static JSONArray exportProfiles(Context context) throws JSONException {
        JSONArray array = new JSONArray();
        long activeId = getActiveId(context);
        for (Profile p : profileDao().getAll()) {
            boolean active = p.id == activeId;
            array.put(new org.json.JSONObject()
                    .put("name", p.name)
                    .put("allowlist", active ? RulePolicy.isAllowlistMode(context) : p.allowlist)
                    .put("rules", active ? new JSONArray(snapshotLiveRules()) : new JSONArray(p.rules))
                    .put("default", isDefault(context, p))
                    .put("active", active));
        }
        return array;
    }

    /** Checks a backup's profile list before anything is replaced. */
    public static void validateImport(JSONArray profiles) throws JSONException {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (int i = 0; i < profiles.length(); i++) {
            org.json.JSONObject p = profiles.getJSONObject(i);
            String name = p.getString("name").trim();
            if (name.isEmpty() || name.length() > MAX_NAME_LENGTH
                    || !names.add(name.toLowerCase(java.util.Locale.ROOT))) {
                throw new JSONException("Invalid profile name: " + name);
            }
            RulesBackup.rulesFromJson(p.getJSONArray("rules"));
        }
    }

    /**
     * Replaces every profile with the backup's. The live rules and mode were already set
     * from the backup's top-level rules and settings, which belong to its active profile.
     */
    public static void importProfiles(Context context, JSONArray profiles) throws JSONException {
        List<Profile> parsed = new java.util.ArrayList<>();
        int defaultIndex = 0, activeIndex = -1;
        for (int i = 0; i < profiles.length(); i++) {
            org.json.JSONObject o = profiles.getJSONObject(i);
            Profile p = new Profile();
            p.name = o.getString("name").trim();
            p.allowlist = o.optBoolean("allowlist", true);
            p.rules = o.getJSONArray("rules").toString();
            p.created = System.currentTimeMillis();
            parsed.add(p);
            if (o.optBoolean("default")) defaultIndex = i;
            if (o.optBoolean("active")) activeIndex = i;
        }
        if (parsed.isEmpty()) return;
        int active = activeIndex >= 0 ? activeIndex : defaultIndex;
        ConnectivityDatabase.getInstance(context).runInTransaction(() -> {
            profileDao().deleteAll();
            for (Profile p : parsed) p.id = profileDao().insert(p);
        });
        prefs(context).edit()
                .putLong(PREF_DEFAULT_ID, parsed.get(defaultIndex).id)
                .putLong(PREF_ACTIVE_ID, parsed.get(active).id)
                .putString(PREF_ACTIVE_NAME, parsed.get(active).name)
                .commit();
        notifyStatusViews(context);
    }

    private static void applyRules(Context context) {
        if (FirewallVpnService.isRunning()) {
            context.startService(new Intent(context, FirewallVpnService.class)
                    .setAction(FirewallVpnService.ACTION_REFRESH_RULES));
        }
    }
}
