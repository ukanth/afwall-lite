package dao;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {LogEntry.class}, version = 2, exportSchema = false)
public abstract class LogDatabase extends RoomDatabase {
    private static LogDatabase instance;

    public abstract LogDao logDao();

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_LogEntry_packageName` ON `LogEntry` (`packageName`)");
        }
    };

    public static LogDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (LogDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                            context.getApplicationContext(),
                            LogDatabase.class,
                            "firewall-logs-db"
                    )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build();
                }
            }
        }
        return instance;
    }
}
