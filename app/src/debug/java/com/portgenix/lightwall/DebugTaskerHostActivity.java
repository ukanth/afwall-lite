package com.portgenix.lightwall;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Debug builds only. Plays Tasker's part when testing the plugin from adb.
 *
 * Fire a hand-made action after a delay (so the app can be in the background):
 *   adb shell am start -n com.portgenix.lightwall/.DebugTaskerHostActivity \
 *       --es action on|off|profile [--es profile Work] [--ei delay 30] [--ez bad_token true]
 *       [--ez enable_automation true]
 *
 * Or do what Tasker does when an action is added: open the plugin's config screen, keep
 * the saved bundle, and fire exactly that bundle after a delay:
 *   adb shell am start -n com.portgenix.lightwall/.DebugTaskerHostActivity \
 *       --ez edit true [--ei delay 30]
 */
public class DebugTaskerHostActivity extends Activity {

    private static final String TAG = "DebugTaskerHost";
    private static final int REQUEST_EDIT = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Context app = getApplicationContext();
        if (getIntent().getBooleanExtra("enable_automation", false)) {
            AutomationManager.setEnabled(app, true);
        }
        if (getIntent().getBooleanExtra("edit", false)) {
            startActivityForResult(new Intent(TaskerPlugin.ACTION_EDIT_SETTING)
                    .setClassName(app, TaskerEditActivity.class.getName()), REQUEST_EDIT);
            return;
        }

        String action = getIntent().getStringExtra("action");
        Bundle bundle = TaskerPlugin.buildBundle(app, action, getIntent().getStringExtra("profile"));
        if (getIntent().getBooleanExtra("bad_token", false)) {
            bundle.putString(TaskerPlugin.KEY_TOKEN, "forged");
        }
        fireLater(bundle);
        finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            Log.i(TAG, "Config screen cancelled");
        } else {
            Bundle bundle = data.getBundleExtra(TaskerPlugin.EXTRA_BUNDLE);
            Log.i(TAG, "Saved action: blurb='" + data.getStringExtra(TaskerPlugin.EXTRA_BLURB)
                    + "' action=" + bundle.getString(TaskerPlugin.KEY_ACTION)
                    + " profile=" + bundle.getString(TaskerPlugin.KEY_PROFILE)
                    + " hasToken=" + (bundle.getString(TaskerPlugin.KEY_TOKEN) != null));
            fireLater(bundle);
        }
        finish();
    }

    private void fireLater(Bundle bundle) {
        Context app = getApplicationContext();
        int delay = getIntent().getIntExtra("delay", 0);
        String action = bundle.getString(TaskerPlugin.KEY_ACTION);
        Intent fire = new Intent(TaskerPlugin.ACTION_FIRE_SETTING)
                .setClassName(app, TaskerFireReceiver.class.getName())
                .putExtra(TaskerPlugin.EXTRA_BUNDLE, bundle);
        Log.i(TAG, "Firing '" + action + "' in " + delay + "s");
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Log.i(TAG, "Firing '" + action + "' now");
            app.sendBroadcast(fire);
        }, delay * 1000L);
    }
}
