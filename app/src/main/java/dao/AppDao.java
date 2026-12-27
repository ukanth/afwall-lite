package dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface AppDao {

    @Insert
    void insertApps(Apps apps);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAll(List<Apps> apps);

    @Query("SELECT COUNT(*) FROM Apps WHERE packageName = :packageName")
    int getAppCount(String packageName);

    @Query("SELECT * FROM Apps ORDER BY appName ASC")
    List<Apps> getAllApps();

    @Query("SELECT packageName FROM Apps")
    List<String> getAllPackageNames();

    @Query("SELECT packageName FROM Apps WHERE appName = :appName LIMIT 1")
    String getPackageNameByName(String appName);

    @Query("SELECT * FROM Apps WHERE appName LIKE '%' || :query || '%' OR packageName LIKE '%' || :query || '%' ORDER BY appName ASC")
    List<Apps> searchApps(String query);

    @Query("SELECT appId FROM Apps WHERE packageName = :packageName LIMIT 1")
    Integer getAppIdByPackageName(String packageName);

    @Query("DELETE FROM Apps WHERE packageName = :packageName")
    void deleteApp(String packageName);
}
