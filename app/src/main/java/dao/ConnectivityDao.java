package dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;


@Dao
public interface ConnectivityDao {

    @Query("DELETE FROM Connectivity WHERE packageName = :packageName")
    void deleteByPackageName(String packageName);

    @Query("SELECT * FROM Connectivity WHERE packageName = :packageName")
    Connectivity getConnectivityByPackageName(String packageName);

    @Query("SELECT * FROM Connectivity")
    List<Connectivity> getAllConnectivity();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOrUpdateConnectivity(Connectivity connectivity);

    /** One transaction for the whole batch */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOrUpdateAll(List<Connectivity> rules);

    @Query("DELETE FROM Connectivity")
    void deleteAll();

    @Query("SELECT COUNT(*) FROM Connectivity")
    int count();

    @Query("UPDATE Connectivity SET wifi = :isEnabled WHERE packageName = :packageName")
    void updateWifiStatus(String packageName, boolean isEnabled);

    @Query("UPDATE Connectivity SET data = :isEnabled WHERE packageName = :packageName")
    void updateDataStatus(String packageName, boolean isEnabled);

    @Query("UPDATE Connectivity SET vpn = :isEnabled WHERE packageName = :packageName")
    void updateVpnStatus(String packageName, boolean isEnabled);

    @Query("UPDATE Connectivity SET lan = :isEnabled WHERE packageName = :packageName")
    void updateLanStatus(String packageName, boolean isEnabled);

    @Query("UPDATE Connectivity SET roam = :isEnabled WHERE packageName = :packageName")
    void updateRoamStatus(String packageName, boolean isEnabled);

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM Connectivity WHERE packageName = :packageName AND wifi = 1) THEN 1 ELSE 0 END")
    boolean isWifiEnabled(String packageName);

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM Connectivity WHERE packageName = :packageName AND data = 1) THEN 1 ELSE 0 END")
    boolean isDataEnabled(String packageName);

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM Connectivity WHERE packageName = :packageName AND vpn = 1) THEN 1 ELSE 0 END")
    boolean isVpnEnabled(String packageName);

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM Connectivity WHERE packageName = :packageName AND lan = 1) THEN 1 ELSE 0 END")
    boolean isLanEnabled(String packageName);

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM Connectivity WHERE packageName = :packageName AND roam = 1) THEN 1 ELSE 0 END")
    boolean isRoamEnabled(String packageName);

    @Query("SELECT packageName FROM Connectivity WHERE vpn = 1")
    List<String> getPackageNamesWithVpnEnabled();

    @Query("SELECT COUNT(*) FROM Connectivity WHERE packageName = :packageName")
    int getConnectivityCount(String packageName);

    // Check if app is allowed on current network type
    @Query("SELECT CASE WHEN wifi = 1 THEN 1 ELSE 0 END FROM Connectivity WHERE packageName = :packageName")
    Boolean isWifiAllowed(String packageName);

    @Query("SELECT CASE WHEN data = 1 THEN 1 ELSE 0 END FROM Connectivity WHERE packageName = :packageName")
    Boolean isDataAllowed(String packageName);

    @Query("SELECT CASE WHEN vpn = 1 THEN 1 ELSE 0 END FROM Connectivity WHERE packageName = :packageName")
    Boolean isVpnAllowed(String packageName);

    @Query("SELECT CASE WHEN lan = 1 THEN 1 ELSE 0 END FROM Connectivity WHERE packageName = :packageName")
    Boolean isLanAllowed(String packageName);

    @Query("SELECT CASE WHEN roam = 1 THEN 1 ELSE 0 END FROM Connectivity WHERE packageName = :packageName")
    Boolean isRoamAllowed(String packageName);
}