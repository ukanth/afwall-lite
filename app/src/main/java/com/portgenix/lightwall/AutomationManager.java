package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Tasker automation is off by default. Every action saved through the
 * plugin's config screen carries this install's secret token; the receiver ignores
 * requests without it, so other apps cannot drive the firewall with a forged broadcast.
 */
public final class AutomationManager {

    public static final String PREF_ENABLED = "automation_enabled";
    private static final String PREF_TOKEN = "automation_token";

    private AutomationManager() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(RulePolicy.PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(PREF_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(PREF_ENABLED, enabled).commit();
        if (enabled) getToken(context);
    }

    /** This install's token, created on first use. */
    public static synchronized String getToken(Context context) {
        String token = prefs(context).getString(PREF_TOKEN, null);
        if (token == null) token = resetToken(context);
        return token;
    }

    /** New token: every Tasker action saved so far stops working until re-saved. */
    public static synchronized String resetToken(Context context) {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format("%02x", b));
        String token = hex.toString();
        prefs(context).edit().putString(PREF_TOKEN, token).commit();
        return token;
    }

    /** Constant-time comparison against this install's token. */
    public static boolean isValidToken(Context context, String token) {
        String expected = prefs(context).getString(PREF_TOKEN, null);
        if (expected == null || token == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }
}
