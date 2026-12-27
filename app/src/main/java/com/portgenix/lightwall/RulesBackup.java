package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import dao.Connectivity;
import dao.ConnectivityDao;

/**
 * Export/import of the firewall configuration as JSON: per-app rules, the
 * allowlist/denylist mode (which gives the rules their meaning) and user settings.
 * Must be called off the main thread (Room).
 */
public final class RulesBackup {

    private static final int FORMAT_VERSION = 2; // 2: profiles
    private static final String FORMAT_ID = "lightwall-rules";

    // Settings carried in a backup. App lock is left out on purpose: importing a file
    // must not be able to switch protection off.
    private static final String[] BOOLEAN_PREFS = {
            "allowlist_mode", "switch_lan", "switch_roam", "notify_blocks", "notify_alerts",
            "show_system_apps", "show_uid", "show_filter_options", "start_on_boot",
            ProfileManager.PREF_ENABLED
    };
    private static final String[] STRING_PREFS = {
            ConnectionLogger.PREF_LOG_RETENTION_DAYS, DnsSetting.PREF_MODE, DnsSetting.PREF_CUSTOM
    };

    /** Result of parsing a backup, applied with {@link #apply}. */
    public static final class Backup {
        public final List<Connectivity> rules;
        public final JSONObject settings;
        /** Every profile (v2 backups made with profiles); null otherwise. */
        public final JSONArray profiles;

        Backup(List<Connectivity> rules, JSONObject settings, JSONArray profiles) {
            this.rules = rules;
            this.settings = settings;
            this.profiles = profiles;
        }
    }

    private RulesBackup() {}

    public static String export(Context context) throws JSONException {
        JSONArray rules = rulesToJson(App.getInstance().getConnectivityDao().getAllConnectivity());

        SharedPreferences prefs = context.getSharedPreferences(RulePolicy.PREFS, Context.MODE_PRIVATE);
        JSONObject settings = new JSONObject();
        for (String key : BOOLEAN_PREFS) {
            if (prefs.contains(key)) settings.put(key, prefs.getBoolean(key, false));
        }
        for (String key : STRING_PREFS) {
            if (prefs.contains(key)) settings.put(key, prefs.getString(key, null));
        }

        JSONObject root = new JSONObject()
                .put("format", FORMAT_ID)
                .put("version", FORMAT_VERSION)
                .put("exported", System.currentTimeMillis())
                .put("appVersion", BuildConfig.VERSION_NAME)
                .put("settings", settings)
                .put("rules", rules);
        if (!ProfileManager.list().isEmpty()) {
            root.put("profiles", ProfileManager.exportProfiles(context));
        }
        return root.toString(2);
    }

    /** Parses and validates a backup without changing anything. */
    public static Backup parse(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (!FORMAT_ID.equals(root.optString("format"))) {
            throw new JSONException("Not a firewall rules backup");
        }
        if (root.optInt("version", 0) > FORMAT_VERSION) {
            throw new JSONException("Backup was made by a newer version");
        }
        List<Connectivity> rules = rulesFromJson(root.getJSONArray("rules"));
        JSONObject settings = root.optJSONObject("settings");
        JSONArray profiles = root.optJSONArray("profiles");
        if (profiles != null) ProfileManager.validateImport(profiles);
        return new Backup(rules, settings != null ? settings : new JSONObject(), profiles);
    }

    /** Rules as a JSON array; also the storage format of inactive profiles. */
    public static JSONArray rulesToJson(List<Connectivity> rules) throws JSONException {
        JSONArray array = new JSONArray();
        for (Connectivity rule : rules) {
            array.put(new JSONObject()
                    .put("package", rule.getPackageName())
                    .put("wifi", rule.isWifi())
                    .put("data", rule.isData())
                    .put("vpn", rule.isVpn())
                    .put("lan", rule.isLan())
                    .put("roam", rule.isRoam()));
        }
        return array;
    }

    public static List<Connectivity> rulesFromJson(JSONArray array) throws JSONException {
        List<Connectivity> rules = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            JSONObject r = array.getJSONObject(i);
            String pkg = r.getString("package");
            if (pkg.isEmpty()) continue;
            rules.add(new Connectivity(pkg,
                    r.optBoolean("wifi"), r.optBoolean("data"), r.optBoolean("vpn"),
                    r.optBoolean("lan"), r.optBoolean("roam")));
        }
        return rules;
    }

    /**
     * Replaces all rules and the backed-up settings; a backup with profiles also replaces
     * every profile. Without profiles (v1) the rules go to the active profile.
     */
    public static void apply(Context context, Backup backup) throws JSONException {
        ConnectivityDao dao = App.getInstance().getConnectivityDao();
        dao.deleteAll();
        dao.insertOrUpdateAll(backup.rules);

        SharedPreferences.Editor editor =
                context.getSharedPreferences(RulePolicy.PREFS, Context.MODE_PRIVATE).edit();
        for (String key : BOOLEAN_PREFS) {
            if (backup.settings.has(key)) editor.putBoolean(key, backup.settings.optBoolean(key));
        }
        for (String key : STRING_PREFS) {
            if (backup.settings.has(key)) editor.putString(key, backup.settings.optString(key));
        }
        editor.commit();

        if (backup.profiles != null) ProfileManager.importProfiles(context, backup.profiles);
    }
}
