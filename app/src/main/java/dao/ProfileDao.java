package dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ProfileDao {

    @Query("SELECT * FROM Profile ORDER BY id")
    List<Profile> getAll();

    @Query("SELECT * FROM Profile WHERE id = :id")
    Profile getById(long id);

    @Query("SELECT COUNT(*) FROM Profile WHERE name = :name COLLATE NOCASE AND id != :excludeId")
    int countByName(String name, long excludeId);

    @Insert
    long insert(Profile profile);

    @Update
    void update(Profile profile);

    @Delete
    void delete(Profile profile);

    @Query("DELETE FROM Profile")
    void deleteAll();
}
