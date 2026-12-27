package dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface LogDao {

    /**
     * Log viewer filters. An empty protocol/network/query means "any"; the query matches
     * app, package and destination IP, plus {@code hostIps}: IPs whose cached hostname
     * matches it (see {@code DnsCache.ipsMatching()}).
     */
    String FILTER = "timestamp >= :since " +
            "AND (:protocol = '' OR protocol = :protocol) " +
            "AND (:network = '' OR networkType = :network) " +
            "AND (:query = '' OR packageName LIKE '%' || :query || '%' " +
            "OR appName LIKE '%' || :query || '%' " +
            "OR destinationIp LIKE '%' || :query || '%' " +
            "OR destinationIp IN (:hostIps))";

    @Insert
    void insertLog(LogEntry logEntry);

    @Query("SELECT * FROM LogEntry ORDER BY timestamp DESC LIMIT :limit")
    List<LogEntry> getRecentLogs(int limit);

    @Query("SELECT * FROM LogEntry WHERE packageName = :packageName ORDER BY timestamp DESC LIMIT :limit")
    List<LogEntry> getLogsByPackage(String packageName, int limit);

    @Query("SELECT * FROM LogEntry WHERE action = :action ORDER BY timestamp DESC LIMIT :limit")
    List<LogEntry> getLogsByAction(String action, int limit);

    @Query("SELECT * FROM LogEntry WHERE networkType = :networkType ORDER BY timestamp DESC LIMIT :limit")
    List<LogEntry> getLogsByNetworkType(String networkType, int limit);

    @Query("SELECT * FROM LogEntry WHERE timestamp >= :startTime ORDER BY timestamp DESC")
    List<LogEntry> getLogsSince(long startTime);

    @Query("SELECT * FROM LogEntry WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC")
    List<LogEntry> getLogsBetween(long startTime, long endTime);

    @Query("SELECT * FROM LogEntry WHERE packageName LIKE '%' || :query || '%' OR appName LIKE '%' || :query || '%' OR destinationIp LIKE '%' || :query || '%' ORDER BY timestamp DESC LIMIT :limit")
    List<LogEntry> searchLogs(String query, int limit);

    @Query("DELETE FROM LogEntry WHERE timestamp < :olderThan")
    int deleteOldLogs(long olderThan);

    @Query("DELETE FROM LogEntry")
    void deleteAllLogs();

    @Query("SELECT COUNT(*) FROM LogEntry")
    int getLogCount();

    @Query("SELECT COUNT(*) FROM LogEntry WHERE action = 'BLOCKED'")
    int getBlockedCount();

    @Query("SELECT COUNT(*) FROM LogEntry WHERE action = 'ALLOWED'")
    int getAllowedCount();

    @Query("SELECT SUM(bytesTransferred) FROM LogEntry")
    long getTotalBytesTransferred();

    @Query("SELECT * FROM LogEntry ORDER BY timestamp DESC")
    List<LogEntry> getAllLogs();

    @Query("SELECT * FROM LogEntry WHERE id IN (SELECT MIN(id) FROM LogEntry GROUP BY packageName) ORDER BY appName ASC")
    List<LogEntry> getDistinctApps();

    @Query("SELECT * FROM LogEntry WHERE " + FILTER + " ORDER BY timestamp DESC LIMIT :limit")
    List<LogEntry> getFilteredLogs(long since, String protocol, String network, String query,
                                   List<String> hostIps, int limit);

    @Query("SELECT packageName, appName, uid, " +
            "SUM(CASE WHEN action = 'BLOCKED' THEN 1 ELSE 0 END) AS blockedCount, " +
            "SUM(CASE WHEN action = 'ALLOWED' THEN 1 ELSE 0 END) AS allowedCount, " +
            "COUNT(*) AS totalCount, " +
            "MAX(timestamp) AS lastSeen, " +
            // Destination of the newest row in the group: prefix each IP with its
            // zero-padded timestamp, take the max, strip the prefix
            "substr(MAX(printf('%020d', timestamp) || destinationIp), 21) AS lastDestination " +
            "FROM LogEntry WHERE " + FILTER + " " +
            "GROUP BY packageName, uid " +
            "ORDER BY lastSeen DESC " +
            "LIMIT :limit")
    List<AppLogSummary> getFilteredGroupedLogs(long since, String protocol, String network,
                                               String query, List<String> hostIps, int limit);

    @Query("SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(CASE WHEN action = 'BLOCKED' THEN 1 ELSE 0 END), 0) AS blocked, " +
            "COALESCE(SUM(bytesTransferred), 0) AS bytes " +
            "FROM LogEntry WHERE " + FILTER)
    LogStats getFilteredStats(long since, String protocol, String network, String query,
                              List<String> hostIps);

    // Statistics. Only blocked attempts are logged, de-duplicated per app + destination.

    @Query("SELECT COUNT(*) FROM LogEntry WHERE action = 'BLOCKED' AND timestamp >= :since")
    int countBlockedSince(long since);

    /** Blocked attempts grouped by {@code strftime(format)} of the local time. */
    @Query("SELECT strftime(:format, timestamp / 1000, 'unixepoch', 'localtime') AS bucket, " +
            "COUNT(*) AS count FROM LogEntry " +
            "WHERE action = 'BLOCKED' AND timestamp >= :since GROUP BY bucket")
    List<StatBucket> getBlockedByTime(String format, long since);

    @Query("SELECT packageName, MAX(appName) AS appName, uid, COUNT(*) AS count FROM LogEntry " +
            "WHERE action = 'BLOCKED' AND timestamp >= :since " +
            "GROUP BY packageName, uid ORDER BY count DESC LIMIT :limit")
    List<AppBlockCount> getTopBlockedApps(long since, int limit);

    @Query("SELECT networkType AS bucket, COUNT(*) AS count FROM LogEntry " +
            "WHERE action = 'BLOCKED' AND timestamp >= :since GROUP BY networkType ORDER BY count DESC")
    List<StatBucket> getBlockedByNetwork(long since);

    @Query("SELECT protocol AS bucket, COUNT(*) AS count FROM LogEntry " +
            "WHERE action = 'BLOCKED' AND timestamp >= :since GROUP BY protocol ORDER BY count DESC")
    List<StatBucket> getBlockedByProtocol(long since);
}
