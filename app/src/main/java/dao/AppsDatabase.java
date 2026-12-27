package dao;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {Apps.class }, version = 1, exportSchema = false)
public abstract class AppsDatabase extends RoomDatabase {
    public static final String DATABASE_NAME = "AppInfo-db";
    private static volatile AppsDatabase instance;

    public abstract AppDao appDao();

    public static AppsDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppsDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(), AppsDatabase.class, DATABASE_NAME)
                            .build();
                }
            }
        }
        return instance;
    }
}