package com.portgenix.lightwall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarm target for {@link FirewallRecovery}. */
public class FirewallRestartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        FirewallRecovery.restoreIfNeeded(context.getApplicationContext());
    }
}
