package com.portgenix.lightwall;

import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;

public class AppInfo {
    private String packageName;
    private String appName;
    private int appId;
    private Drawable appIcon;
    private boolean wifiEnabled;
    private boolean dataEnabled;
    private boolean vpnEnabled;
    private boolean lanEnabled;
    private boolean roamEnabled;
    private boolean systemApp;  // Cache whether this is a system app
    private long lastUpdateTime;  // Timestamp when app was last updated

    /**
     * All package names that share this UID. For most apps this list contains
     * only the app's own packageName. When two or more packages declare the
     * same sharedUserId (e.g. com.android.stk + com.android.ons = UID 1001)
     * they are merged into a single AppInfo row and this list contains all of
     * them so that saves can write a consistent rule for every member.
     */
    private final List<String> sharedPackageNames = new ArrayList<>();

    public AppInfo(String packageName, String appName, int appId, Drawable appIcon) {
        this.packageName = packageName;
        this.appName = appName;
        this.appId = appId;
        this.appIcon = appIcon;
        this.lastUpdateTime = 0;
    }

    public boolean isSystemApp() {
        return systemApp;
    }

    public void setSystemApp(boolean systemApp) {
        this.systemApp = systemApp;
    }

    public String getPackageName() {
        return packageName;
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public int getAppId() {
        return appId;
    }

    public void setAppId(int appId) {
        this.appId = appId;
    }

    public Drawable getAppIcon() {
        return appIcon;
    }

    public void setAppIcon(Drawable appIcon) {
        this.appIcon = appIcon;
    }

    // Alias method for compatibility
    public Drawable getIcon() {
        return appIcon;
    }

    // Alias method for compatibility
    public int getUid() {
        return appId;
    }

    public boolean isWifiEnabled() {
        return wifiEnabled;
    }

    public void setWifiEnabled(boolean wifiEnabled) {
        this.wifiEnabled = wifiEnabled;
    }

    public boolean isDataEnabled() {
        return dataEnabled;
    }

    public void setDataEnabled(boolean dataEnabled) {
        this.dataEnabled = dataEnabled;
    }

    public boolean isVpnEnabled() {
        return vpnEnabled;
    }

    public void setVpnEnabled(boolean vpnEnabled) {
        this.vpnEnabled = vpnEnabled;
    }

    public boolean isLanEnabled() {
        return lanEnabled;
    }

    public void setLanEnabled(boolean lanEnabled) {
        this.lanEnabled = lanEnabled;
    }

    public boolean isRoamEnabled() {
        return roamEnabled;
    }

    public void setRoamEnabled(boolean roamEnabled) {
        this.roamEnabled = roamEnabled;
    }

    public long getLastUpdateTime() {
        return lastUpdateTime;
    }

    public void setLastUpdateTime(long lastUpdateTime) {
        this.lastUpdateTime = lastUpdateTime;
    }

    /** Register a package as belonging to this UID group (idempotent). */
    public void addSharedPackage(String pkg) {
        if (!sharedPackageNames.contains(pkg)) {
            sharedPackageNames.add(pkg);
        }
    }

    /** All packages sharing this UID. Always contains at least one entry (self). */
    public List<String> getSharedPackageNames() {
        return sharedPackageNames;
    }

    /** True when two or more packages share this UID. */
    public boolean isSharedUid() {
        return sharedPackageNames.size() > 1;
    }
}
