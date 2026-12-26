package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MedicineEntity::class,
        CachedMedicineEntity::class,
        CachedVariantQueryEntity::class,
    ],
    version = 3,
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medicines` (
                        `id` TEXT NOT NULL,
                        `brandName` TEXT NOT NULL,
                        `strength` TEXT NOT NULL,
                        `dosageForm` TEXT NOT NULL,
                        `genericName` TEXT NOT NULL,
                        `manufacturer` TEXT NOT NULL,
                        `unitPriceBdt` REAL NOT NULL,
                        `stripPriceBdt` REAL,
                        `packInfo` TEXT,
                        `indication` TEXT,
                        `adultDose` TEXT,
                        `childDose` TEXT,
                        `counselingNote` TEXT,
                        `sourceUrl` TEXT,
                        `lastUpdated` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medicines_brandName` ON `medicines` (`brandName`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medicines_genericName` ON `medicines` (`genericName`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medicines_manufacturer` ON `medicines` (`manufacturer`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medicines_lastUpdated` ON `medicines` (`lastUpdated`)",
                )

                db.execSQL("ALTER TABLE `cached_medicines` ADD COLUMN `unitPriceBdt` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `cached_medicines` ADD COLUMN `stripPriceBdt` REAL")
                db.execSQL("ALTER TABLE `cached_medicines` ADD COLUMN `packSize` TEXT")
                db.execSQL("ALTER TABLE `cached_medicines` ADD COLUMN `lastUpdated` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_medicines` ADD COLUMN `priceSource` TEXT NOT NULL DEFAULT 'Local Cache'")
                db.execSQL("ALTER TABLE `cached_medicines` ADD COLUMN `customNote` TEXT")
                db.execSQL("UPDATE `cached_medicines` SET `lastUpdated` = `updatedAt` WHERE `lastUpdated` = 0")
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
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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
