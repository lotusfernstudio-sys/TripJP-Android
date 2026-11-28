package com.lotusfern.tripjp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(exportSchema = true, entities = [SavedCardEntity::class, LedgerRowEntity::class, GatePassEntity::class, StationAliasEntity::class, RawRecordEntity::class, TripEntity::class, ReceiptEntity::class, ReceiptItemEntity::class, ExpenseEntity::class], version = 10)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao

    companion object {
        /** Adds trip (phase 1). Create-only; receipts get their own migration when they land. */
        /** Spending (Kwong 2026-11-26): trip budget + toggles, receipt payment method, hand-entered expenses. */
        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `trip` ADD COLUMN `budgetYen` INTEGER")
                db.execSQL("ALTER TABLE `trip` ADD COLUMN `categoryBudgets` TEXT")
                db.execSQL("ALTER TABLE `trip` ADD COLUMN `icAuto` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `trip` ADD COLUMN `refundOffset` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `receipt` ADD COLUMN `payment` TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS `expense` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `tripId` INTEGER NOT NULL, `epochDay` INTEGER NOT NULL, `minute` INTEGER, `amountYen` INTEGER NOT NULL, `category` TEXT NOT NULL, `payment` TEXT, `note` TEXT, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`tripId`) REFERENCES `trip`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_tripId` ON `expense` (`tripId`)")
            }
        }

        /** Adds receipt_item.quantity ("(¥116 X 2個)"). */
        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `receipt_item` ADD COLUMN `quantity` INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** Adds receipt.receiptNo (duplicate check). */
        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `receipt` ADD COLUMN `receiptNo` TEXT")
            }
        }

        /** Adds trip, receipt, receipt_item (phase 1). Create-only. SQL copied from app/schemas/.../7.json. */
        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `trip` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `startEpochDay` INTEGER NOT NULL, `departEpochDay` INTEGER NOT NULL, `departPort` TEXT, `status` TEXT NOT NULL, `endedEpochDay` INTEGER, `remindersOn` INTEGER NOT NULL, `homeCurrency` TEXT, `homePerJpy` TEXT, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `receipt` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `tripId` INTEGER NOT NULL, `category` TEXT NOT NULL, `storeName` TEXT, `storeKey` TEXT, `purchaseEpochDay` INTEGER NOT NULL, `purchaseMinute` INTEGER, `totalYen` INTEGER NOT NULL, `tax8Yen` INTEGER, `tax10Yen` INTEGER, `taxFreeMarker` INTEGER NOT NULL, `passportShown` TEXT, `eligibilityOverride` TEXT, `missingGoods` INTEGER NOT NULL, `refundStatus` TEXT NOT NULL, `refundActualYen` INTEGER, `photoFile` TEXT, `ocrText` TEXT, `parserVersion` INTEGER, `note` TEXT, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL, FOREIGN KEY(`tripId`) REFERENCES `trip`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_receipt_tripId` ON `receipt` (`tripId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_receipt_storeKey_purchaseEpochDay` ON `receipt` (`storeKey`, `purchaseEpochDay`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `receipt_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `receiptId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `name` TEXT NOT NULL, `priceYen` INTEGER NOT NULL, `taxRate` INTEGER, `consumable` INTEGER, `usedUp` INTEGER NOT NULL, FOREIGN KEY(`receiptId`) REFERENCES `receipt`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_receipt_item_receiptId` ON `receipt_item` (`receiptId`)")
            }
        }

        /** Adds raw_record and ledger_row.rawHex. Existing rows stay as legacy (rawHex NULL); nothing is dropped. */
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `raw_record` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`cardIdmHex` TEXT NOT NULL, `kind` TEXT NOT NULL, `rawHex` TEXT NOT NULL, `firstSeenAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_raw_record_cardIdmHex_kind_rawHex` " +
                        "ON `raw_record` (`cardIdmHex`, `kind`, `rawHex`)"
                )
                db.execSQL("ALTER TABLE `ledger_row` ADD COLUMN `rawHex` TEXT")
            }
        }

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
            ).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                // Only v1 (early test builds, no 1→2 migration) may be wiped; every later version must ship a migration.
                .fallbackToDestructiveMigrationFrom(1).build().also { instance = it }
        }
    }
}
