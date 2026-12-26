package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class,
        JournalEntryEntity::class,
        JournalLineEntity::class,
        PartnerEntity::class,
        PartnerTransactionEntity::class,
        CardProductEntity::class,
        SupplierEntity::class,
        InventoryBatchEntity::class,
        InventoryMovementEntity::class,
        CardCodeEntity::class,
        PosLocationEntity::class,
        PosTransactionEntity::class,
        PayableExpenseEntity::class,
        FixedAssetEntity::class,
        ExchangeRateEntity::class,
        ReconciliationEntity::class,
        LoanEntity::class,
        AuditLogEntity::class,
        SystemSettingEntity::class,
        SyncQueueEntity::class,
        AccountingPeriodEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class SpiderNetDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun journalDao(): JournalDao
    abstract fun partnerDao(): PartnerDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun posDao(): PosDao
    abstract fun payableDao(): PayableDao
    abstract fun fixedAssetDao(): FixedAssetDao
    abstract fun financeOpsDao(): FinanceOpsDao
    abstract fun periodDao(): AccountingPeriodDao

    companion object {
        const val DB_NAME = "spider_net_accounting.db"

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `accounting_periods` (
                        `periodKey` TEXT NOT NULL,
                        `titleAr` TEXT NOT NULL,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT,
                        `status` TEXT NOT NULL,
                        `cashWithdrawnOnCloseMinor` INTEGER NOT NULL,
                        `profitDistributedP1Minor` INTEGER NOT NULL,
                        `profitDistributedP2Minor` INTEGER NOT NULL,
                        `closingInventoryQty` INTEGER NOT NULL,
                        `closingInventoryValueMinor` INTEGER NOT NULL,
                        `closingReceivablesMinor` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `openedAt` INTEGER NOT NULL,
                        `closedAt` INTEGER,
                        PRIMARY KEY(`periodKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `periodKey` TEXT NOT NULL DEFAULT '2026-10'")
                db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `originPeriodKey` TEXT")
                db.execSQL("ALTER TABLE `inventory_batches` ADD COLUMN `periodKey` TEXT NOT NULL DEFAULT '2026-10'")
                db.execSQL("ALTER TABLE `pos_transactions` ADD COLUMN `periodKey` TEXT NOT NULL DEFAULT '2026-10'")
                db.execSQL("ALTER TABLE `pos_transactions` ADD COLUMN `originPeriodKey` TEXT NOT NULL DEFAULT '2026-10'")
                db.execSQL("ALTER TABLE `payables_expenses` ADD COLUMN `periodKey` TEXT NOT NULL DEFAULT '2026-10'")
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `accounting_periods`
                    (`periodKey`, `titleAr`, `startDate`, `endDate`, `status`, `cashWithdrawnOnCloseMinor`,
                     `profitDistributedP1Minor`, `profitDistributedP2Minor`, `closingInventoryQty`,
                     `closingInventoryValueMinor`, `closingReceivablesMinor`, `notes`, `openedAt`, `closedAt`)
                    VALUES ('2026-10', 'أكتوبر 2026', '2026-10-11', NULL, 'OPEN', 0, 0, 0, 0, 0, 0, 'الشهر المحاسبي الأول', strftime('%s','now')*1000, NULL)
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: SpiderNetDatabase? = null

        fun getInstance(context: Context): SpiderNetDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SpiderNetDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
