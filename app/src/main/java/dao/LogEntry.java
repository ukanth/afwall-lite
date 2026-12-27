package dao;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "LogEntry", indices = {
        @Index(value = {"timestamp", "packageName"}),
        // Per-app log screens filter on packageName alone, which the index above can't serve
        @Index(value = {"packageName"})
})
public class LogEntry {

    @PrimaryKey(autoGenerate = true)
    private long id;

    @NonNull
    @ColumnInfo(name = "timestamp")
    private long timestamp;

    @NonNull
    @ColumnInfo(name = "packageName")
    private String packageName;

    @ColumnInfo(name = "appName")
    private String appName;

    @ColumnInfo(name = "uid")
    private int uid;

    @NonNull
    @ColumnInfo(name = "action")
    private String action; // ALLOWED or BLOCKED

    @NonNull
    @ColumnInfo(name = "networkType")
    private String networkType; // WIFI, DATA, VPN, LAN, ROAMING

    @ColumnInfo(name = "protocol")
    private String protocol; // TCP or UDP

    @ColumnInfo(name = "sourceIp")
    private String sourceIp;

    @ColumnInfo(name = "destinationIp")
    private String destinationIp;

    @ColumnInfo(name = "sourcePort")
    private int sourcePort;

    @ColumnInfo(name = "destinationPort")
    private int destinationPort;

    @ColumnInfo(name = "bytesTransferred")
    private long bytesTransferred;

    public LogEntry(long timestamp, @NonNull String packageName, String appName, int uid,
                    @NonNull String action, @NonNull String networkType, String protocol,
                    String sourceIp, String destinationIp, int sourcePort, int destinationPort,
                    long bytesTransferred) {
        this.timestamp = timestamp;
        this.packageName = packageName;
        this.appName = appName;
        this.uid = uid;
        this.action = action;
        this.networkType = networkType;
        this.protocol = protocol;
        this.sourceIp = sourceIp;
        this.destinationIp = destinationIp;
        this.sourcePort = sourcePort;
        this.destinationPort = destinationPort;
        this.bytesTransferred = bytesTransferred;
    }

    // Getters and Setters
    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    @NonNull
    public String getPackageName() {
        return packageName;
    }

    public void setPackageName(@NonNull String packageName) {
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

    @NonNull
    public String getAction() {
        return action;
    }

    public void setAction(@NonNull String action) {
        this.action = action;
    }

    @NonNull
    public String getNetworkType() {
        return networkType;
    }

    public void setNetworkType(@NonNull String networkType) {
        this.networkType = networkType;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public String getSourceIp() {
        return sourceIp;
    }

    public void setSourceIp(String sourceIp) {
        this.sourceIp = sourceIp;
    }

    public String getDestinationIp() {
        return destinationIp;
    }

    public void setDestinationIp(String destinationIp) {
        this.destinationIp = destinationIp;
    }

    public int getSourcePort() {
        return sourcePort;
    }

    public void setSourcePort(int sourcePort) {
        this.sourcePort = sourcePort;
    }

    public int getDestinationPort() {
        return destinationPort;
    }

    public void setDestinationPort(int destinationPort) {
        this.destinationPort = destinationPort;
    }

    public long getBytesTransferred() {
        return bytesTransferred;
    }

    public void setBytesTransferred(long bytesTransferred) {
        this.bytesTransferred = bytesTransferred;
    }
}
