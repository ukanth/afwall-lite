package dao;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * A named rule set. The active profile's rules live in {@link Connectivity}; every other
 * profile keeps a JSON snapshot in {@link #rules} (same format as the rules backup).
 */
@Entity(tableName = "Profile", indices = {@Index(value = {"name"}, unique = true)})
public class Profile {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    @ColumnInfo(name = "name")
    public String name = "";

    /** Mode that gives this profile's checkboxes their meaning. */
    @ColumnInfo(name = "allowlist")
    public boolean allowlist;

    /** JSON array of rules; stale while the profile is active. */
    @NonNull
    @ColumnInfo(name = "rules")
    public String rules = "[]";

    @ColumnInfo(name = "created")
    public long created;
}
