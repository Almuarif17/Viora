package com.snapvault.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Converters {
    @TypeConverter
    fun fromStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toStatus(name: String): DownloadStatus =
        runCatching { DownloadStatus.valueOf(name) }.getOrDefault(DownloadStatus.FAILED)

    @TypeConverter
    fun fromKind(kind: MediaKind): String = kind.name

    @TypeConverter
    fun toKind(name: String): MediaKind =
        runCatching { MediaKind.valueOf(name) }.getOrDefault(MediaKind.VIDEO)
}

@Database(
    entities = [DownloadEntity::class],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN engineSelector TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN convertMp3 INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN originalPageUrl TEXT")
                db.execSQL("UPDATE downloads SET originalPageUrl = sourceUrl WHERE engineSelector IS NOT NULL")
            }
        }
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "snapvault.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}
