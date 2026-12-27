package dao;

import androidx.room.Ignore;

/**
 * Summary model for grouped log view
 * Groups connection logs by app with counts
 */
public class AppLogSummary {
    private String packageName;
    private String appName;
    private int uid;
    private long blockedCount;
    private long allowedCount;
    private long totalCount;
    private long lastSeen;
    private String lastDestination;

    public AppLogSummary() {
    }

    @Ignore
    public AppLogSummary(String packageName, String appName, int uid, 
                         long blockedCount, long allowedCount, long totalCount,
                         long lastSeen, String lastDestination) {
        this.packageName = packageName;
        this.appName = appName;
        this.uid = uid;
        this.blockedCount = blockedCount;
        this.allowedCount = allowedCount;
        this.totalCount = totalCount;
        this.lastSeen = lastSeen;
        this.lastDestination = lastDestination;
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

    public int getUid() {
        return uid;
    }

    public void setUid(int uid) {
        this.uid = uid;
    }

    public long getBlockedCount() {
        return blockedCount;
    }

    public void setBlockedCount(long blockedCount) {
        this.blockedCount = blockedCount;
    }

    public long getAllowedCount() {
        return allowedCount;
    }

    public void setAllowedCount(long allowedCount) {
        this.allowedCount = allowedCount;
    }

    public long getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(long totalCount) {
        this.totalCount = totalCount;
    }

    public long getLastSeen() {
        return lastSeen;
    }

    public void setLastSeen(long lastSeen) {
        this.lastSeen = lastSeen;
    }

    public String getLastDestination() {
        return lastDestination;
    }

    public void setLastDestination(String lastDestination) {
        this.lastDestination = lastDestination;
    }
}
