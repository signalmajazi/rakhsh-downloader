package ir.rakhsh.dl.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DownloadEntity::class, DownloadPartEntity::class],
    version = 8,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class RakhshDatabase : RoomDatabase() {

    abstract fun downloadDao(): DownloadDao

    companion object {
        fun build(context: Context): RakhshDatabase =
            Room.databaseBuilder(context, RakhshDatabase::class.java, "rakhsh.db")
                // v2 added per-download speed limits and saved-tree paths; keep the list.
                .addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7, MIGRATION_7_8,
                )
                .build()

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN speedLimitKbps INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN treeUri TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN treePath TEXT")
            }
        }

        /** v3 lets one download carry its own User-Agent, Referer and cookies. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN userAgent TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN referer TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN cookies TEXT")
            }
        }

        /** v4 adds per-download "Wi-Fi only" and "charging only" waits. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN wifiOnly INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN chargeOnly INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v5 adds named queues: an optional label a download can be filed under. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN queueName TEXT")
            }
        }

        /** v6 adds a pinned flag so a download can stay on top of the list. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v7 adds a per-download start time so one row can wait for later. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN notBefore INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v8 adds a per-file lock flag protected by the app PIN. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN locked INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
