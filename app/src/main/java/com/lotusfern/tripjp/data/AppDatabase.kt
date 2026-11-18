package com.lotusfern.tripjp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [SavedCardEntity::class, LedgerRowEntity::class, GatePassEntity::class, StationAliasEntity::class], version = 5)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao

    companion object {
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `station_alias` (`regionCode` INTEGER NOT NULL, `lineCode` INTEGER NOT NULL, " +
                        "`stationCode` INTEGER NOT NULL, `alias` TEXT NOT NULL, PRIMARY KEY(`regionCode`, `lineCode`, `stationCode`))"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `saved_card` ADD COLUMN `nickname` TEXT")
            }
        }

        /** Adds gate_pass without touching saved cards and history (the destructive fallback would wipe them). */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `gate_pass` (`cardIdmHex` TEXT NOT NULL, `dateEpochDay` INTEGER NOT NULL, " +
                        "`lineCode` INTEGER NOT NULL, `stationCode` INTEGER NOT NULL, `isEntry` INTEGER NOT NULL, " +
                        "`minuteOfDay` INTEGER NOT NULL, PRIMARY KEY(`cardIdmHex`, `dateEpochDay`, `lineCode`, `stationCode`, `isEntry`, `minuteOfDay`))"
                )
            }
        }

        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, AppDatabase::class.java, "tripjpicreader.db"
            ).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                // Only v1 (early test builds, no 1→2 migration) may be wiped; every later version must ship a migration.
                .fallbackToDestructiveMigrationFrom(1).build().also { instance = it }
        }
    }
}
