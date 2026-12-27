package dao;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {Connectivity.class, Profile.class}, version = 2, exportSchema = false)
public abstract class ConnectivityDatabase extends RoomDatabase {
    private static volatile ConnectivityDatabase instance;

    public abstract ConnectivityDao connectivityDao();

    public abstract ProfileDao profileDao();

    /** v2 adds profiles; existing rules are untouched. */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `Profile` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`name` TEXT NOT NULL, `allowlist` INTEGER NOT NULL, `rules` TEXT NOT NULL, "
                    + "`created` INTEGER NOT NULL)");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_Profile_name` ON `Profile` (`name`)");
        }
    };

    public static ConnectivityDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (ConnectivityDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(), ConnectivityDatabase.class, "Connect-db")
                            // CRITICAL: VPN service calls setupVPN() from onCreate/onStartCommand
                            // which run on the main thread. Without this, Room throws
                            // IllegalStateException and the VPN starts with NO per-app routing,
                            // silently blocking ALL apps.
                            .allowMainThreadQueries()
                            .addMigrations(MIGRATION_1_2)
                            .build();
                }
            }
        }
        return instance;
    }
}