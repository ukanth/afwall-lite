package com.portgenix.lightwall;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

/** Quick Settings tile that turns the firewall on and off. */
public class FirewallTileService extends TileService {

    private static final String TAG = "FirewallTileService";

    /** Ask the system to refresh the tile, e.g. after the firewall starts or stops. */
    public static void requestUpdate(Context context) {
        try {
            TileService.requestListeningState(context,
                    new ComponentName(context, FirewallTileService.class));
        } catch (Exception e) {
            // Tile not added, or the system refused: nothing to update
        }
    }

    @Override
    public void onStartListening() {
        updateTile(FirewallVpnService.isRunning());
    }

    @Override
    public void onClick() {
        if (FirewallVpnService.isRunning()) {
            startService(new Intent(this, FirewallVpnService.class)
                    .setAction(FirewallVpnService.ACTION_STOP_VPN));
            updateTile(false);
            return;
        }

        if (VpnService.prepare(this) != null) {
            // VPN consent can only be given from an activity
            Toast.makeText(this, R.string.tile_needs_setup, Toast.LENGTH_LONG).show();
            openApp();
            return;
        }
        try {
            ContextCompat.startForegroundService(this, new Intent(this, FirewallVpnService.class));
            updateTile(true);
        } catch (Exception e) {
            // Background start restrictions: fall back to the app
            Log.w(TAG, "Could not start firewall from tile", e);
            openApp();
        }
    }

    private void openApp() {
        Intent intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapseCompat(intent);
        }
    }

    // Only reached below Android 14, where the Intent overload is the one that works
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private void startActivityAndCollapseCompat(Intent intent) {
        startActivityAndCollapse(intent);
    }

    private void updateTile(boolean running) {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setState(running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.tile_label));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(running ? ProfileManager.statusLabel(this, " \u00B7 ")
                    : getString(R.string.status_off));
        }
        tile.updateTile();
    }
}
