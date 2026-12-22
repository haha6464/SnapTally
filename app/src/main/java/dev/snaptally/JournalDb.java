package dev.snaptally;

import androidx.room.*;
import androidx.annotation.NonNull;
import java.util.List;

@Database(entities = JournalDb.Item.class, version = 1, exportSchema = false)
public abstract class JournalDb extends RoomDatabase {
    @Entity(tableName = "journal")
    public static class Item {
        @PrimaryKey @NonNull public String key = "";
        @NonNull public String json = "";
    }
    @Dao public interface Items {
        @Query("SELECT * FROM journal") List<Item> all();
        @Insert(onConflict = OnConflictStrategy.REPLACE) void put(List<Item> items);
        @Query("DELETE FROM journal WHERE `key` IN (:ids)") void remove(List<String> ids);
    }
    public abstract Items items();
}
