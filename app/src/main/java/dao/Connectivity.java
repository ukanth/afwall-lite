package dao;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "Connectivity", indices = {
        @Index(value = {"packageName","data","wifi"}, unique = true)
})

public class Connectivity {
    @PrimaryKey
    @NonNull
    private String packageName;

    @ColumnInfo( name = "wifi" )
    private boolean wifi;

    @ColumnInfo( name = "data" )
    private boolean data;

    @ColumnInfo( name = "vpn")
    private boolean vpn;

    @ColumnInfo( name = "lan")
    private boolean lan;

    @ColumnInfo( name = "roam")
    private boolean roam;

    public Connectivity(String packageName, boolean wifi, boolean data,boolean vpn, boolean lan, boolean roam){
        this.packageName = packageName;
        this.wifi = wifi;
        this.data = data;
        this.vpn = vpn;
        this.lan = lan;
        this.roam = roam;
    }


    @NonNull
    public String getPackageName() {
        return packageName;
    }

    public void setPackageName(@NonNull String packageName) {
        this.packageName = packageName;
    }

    public boolean isWifi() {
        return wifi;
    }

    public void setWifi(boolean wifi) {
        this.wifi = wifi;
    }

    public boolean isData() {
        return data;
    }

    public void setData(boolean data) {
        this.data = data;
    }

    public boolean isVpn() {
        return vpn;
    }

    public void setVpn(boolean vpn) {
        this.vpn = vpn;
    }

    public boolean isLan() {
        return lan;
    }

    public void setLan(boolean lan) {
        this.lan = lan;
    }

    public boolean isRoam() {
        return roam;
    }

    public void setRoam(boolean roam) {
        this.roam = roam;
    }

}
