package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CachedMedicineEntity::class, CachedVariantQueryEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun medicineDao(): MedicineDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_medicines_brandName` ON `cached_medicines` (`brandName`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_medicines_genericName` ON `cached_medicines` (`genericName`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_medicines_isBookmarked` ON `cached_medicines` (`isBookmarked`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_medicines_lastAccessedAt` ON `cached_medicines` (`lastAccessedAt`)",
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        @Volatile
        private var INSTANCE_PATH: String? = null

        fun getInstance(context: Context): AppDatabase {
            val appContext = context.applicationContext
            val dbPath = appContext.getDatabasePath("medidesk_bd.db").absolutePath
            val current = INSTANCE
            if (current != null && INSTANCE_PATH == dbPath && current.isOpen) {
                return current
            }
            return synchronized(this) {
                val existing = INSTANCE
                if (existing != null && INSTANCE_PATH == dbPath && existing.isOpen) {
                    existing
                } else {
                    if (existing != null && INSTANCE_PATH != dbPath) {
                        runCatching { existing.close() }
                    }
                    Room.databaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                        "medidesk_bd.db",
                    )
                        .addMigrations(MIGRATION_1_2)
                        .build()
                        .also {
                            INSTANCE = it
                            INSTANCE_PATH = dbPath
                        }
                }
            }
        }
    }
}
