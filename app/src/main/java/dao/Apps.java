package dao;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "Apps", indices = {
       @Index(value = {"packageName","appId","appName"}, unique = true)
})

public class Apps {

    @PrimaryKey
    @NonNull
    private String packageName;

    @ColumnInfo(name = "appId")
    private int appId;

    @ColumnInfo(name = "appName")
    private String appName;

    @ColumnInfo( name = "installTime ")
    private long installTime;

    public Apps(String packageName, int appId, String appName, long installTime){
         this.packageName = packageName;
         this.appId = appId;
         this.appName = appName;
         this.installTime = installTime;
    }


    public String getPackageName() {
        return packageName;
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    public int getAppId() {
        return appId;
    }

    public void setAppId(int appId) {
        this.appId = appId;
    }

    public String getAppName() {
        return appName;
    }

    public long getInstallTime() {
        return installTime;
    }

    public void setInstallTime(long installTime) {
        this.installTime = installTime;
    }
}
