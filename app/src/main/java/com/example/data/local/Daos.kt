package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class AccountBalanceRow(
    val accountCode: String,
    val totalDebit: Long,
    val totalCredit: Long,
)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY code ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY code ASC")
    suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE code = :code LIMIT 1")
    suspend fun getByCode(code: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE isCashAccount = 1 ORDER BY code ASC")
    fun observeCashAccounts(): Flow<List<AccountEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY id DESC")
    fun observeAllEntries(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries ORDER BY id DESC")
    suspend fun getAllEntries(): List<JournalEntryEntity>

    @Query("SELECT * FROM journal_entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: Long): JournalEntryEntity?

    @Query("SELECT * FROM journal_entries WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getEntryByIdempotencyKey(key: String): JournalEntryEntity?

    @Query("SELECT COUNT(*) FROM journal_entries")
    suspend fun countEntries(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: JournalEntryEntity): Long

    @Update
    suspend fun updateEntry(entry: JournalEntryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLines(lines: List<JournalLineEntity>)

    @Query("SELECT * FROM journal_lines ORDER BY id ASC")
    fun observeAllLines(): Flow<List<JournalLineEntity>>

    @Query("SELECT * FROM journal_lines ORDER BY id ASC")
    suspend fun getAllLines(): List<JournalLineEntity>

    @Query("SELECT * FROM journal_lines WHERE entryId = :entryId ORDER BY id ASC")
    suspend fun getLinesForEntry(entryId: Long): List<JournalLineEntity>

    @Query("SELECT * FROM journal_lines WHERE accountCode = :accountCode ORDER BY id ASC")
    suspend fun getLinesForAccount(accountCode: String): List<JournalLineEntity>

    @Query(
        """
        SELECT jl.accountCode AS accountCode,
               COALESCE(SUM(jl.debitYerMinor), 0) AS totalDebit,
               COALESCE(SUM(jl.creditYerMinor), 0) AS totalCredit
        FROM journal_lines jl
        INNER JOIN journal_entries je ON je.id = jl.entryId
        WHERE je.status IN ('POSTED', 'PENDING_APPROVAL')
        GROUP BY jl.accountCode
        """
    )
    fun observeAccountBalances(): Flow<List<AccountBalanceRow>>

    @Query(
        """
        SELECT jl.accountCode AS accountCode,
               COALESCE(SUM(jl.debitYerMinor), 0) AS totalDebit,
               COALESCE(SUM(jl.creditYerMinor), 0) AS totalCredit
        FROM journal_lines jl
        INNER JOIN journal_entries je ON je.id = jl.entryId
        WHERE je.status IN ('POSTED', 'PENDING_APPROVAL')
        GROUP BY jl.accountCode
        """
    )
    suspend fun getAccountBalances(): List<AccountBalanceRow>

    @Query(
        """
        SELECT COALESCE(SUM(jl.debitYerMinor), 0)
        FROM journal_lines jl
        INNER JOIN journal_entries je ON je.id = jl.entryId
        WHERE je.status IN ('POSTED', 'PENDING_APPROVAL')
        """
    )
    suspend fun totalDebits(): Long

    @Query(
        """
        SELECT COALESCE(SUM(jl.creditYerMinor), 0)
        FROM journal_lines jl
        INNER JOIN journal_entries je ON je.id = jl.entryId
        WHERE je.status IN ('POSTED', 'PENDING_APPROVAL')
        """
    )
    suspend fun totalCredits(): Long
}

@Dao
interface PartnerDao {
    @Query("SELECT * FROM partners ORDER BY id ASC")
    fun observePartners(): Flow<List<PartnerEntity>>

    @Query("SELECT * FROM partners ORDER BY id ASC")
    suspend fun getPartners(): List<PartnerEntity>

    @Query("SELECT * FROM partners WHERE id = :id LIMIT 1")
    suspend fun getPartnerById(id: Long): PartnerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPartners(partners: List<PartnerEntity>)

    @Update
    suspend fun updatePartner(partner: PartnerEntity)

    @Query("SELECT * FROM partner_transactions ORDER BY id DESC")
    fun observeTransactions(): Flow<List<PartnerTransactionEntity>>

    @Query("SELECT * FROM partner_transactions ORDER BY id DESC")
    suspend fun getTransactions(): List<PartnerTransactionEntity>

    @Query("SELECT * FROM partner_transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): PartnerTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(tx: PartnerTransactionEntity): Long

    @Update
    suspend fun updateTransaction(tx: PartnerTransactionEntity)
}

@Dao
interface InventoryDao {
    @Query("SELECT * FROM card_products ORDER BY denominationMinor ASC")
    fun observeProducts(): Flow<List<CardProductEntity>>

    @Query("SELECT * FROM card_products ORDER BY id ASC")
    suspend fun getProducts(): List<CardProductEntity>

    @Query("SELECT * FROM card_products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: Long): CardProductEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProduct(product: CardProductEntity): Long

    @Query("SELECT * FROM suppliers ORDER BY id DESC")
    fun observeSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers ORDER BY id DESC")
    suspend fun getSuppliers(): List<SupplierEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSupplier(supplier: SupplierEntity): Long

    @Query("SELECT * FROM inventory_batches ORDER BY id DESC")
    fun observeBatches(): Flow<List<InventoryBatchEntity>>

    @Query("SELECT * FROM inventory_batches ORDER BY id ASC")
    suspend fun getBatches(): List<InventoryBatchEntity>

    @Query("SELECT * FROM inventory_batches WHERE id = :id LIMIT 1")
    suspend fun getBatchById(id: Long): InventoryBatchEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBatch(batch: InventoryBatchEntity): Long

    @Update
    suspend fun updateBatch(batch: InventoryBatchEntity)

    @Query("SELECT * FROM inventory_movements ORDER BY id DESC")
    fun observeMovements(): Flow<List<InventoryMovementEntity>>

    @Query("SELECT * FROM inventory_movements ORDER BY id DESC")
    suspend fun getMovements(): List<InventoryMovementEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(movement: InventoryMovementEntity): Long

    @Query("SELECT * FROM card_codes WHERE batchId = :batchId ORDER BY id ASC")
    fun observeCardCodes(batchId: Long): Flow<List<CardCodeEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCardCodes(codes: List<CardCodeEntity>)
}

@Dao
interface PosDao {
    @Query("SELECT * FROM pos_locations ORDER BY id DESC")
    fun observePosLocations(): Flow<List<PosLocationEntity>>

    @Query("SELECT * FROM pos_locations ORDER BY id DESC")
    suspend fun getPosLocations(): List<PosLocationEntity>

    @Query("SELECT * FROM pos_locations WHERE id = :id LIMIT 1")
    suspend fun getPosById(id: Long): PosLocationEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPos(pos: PosLocationEntity): Long

    @Query("SELECT * FROM pos_transactions ORDER BY id DESC")
    fun observePosTransactions(): Flow<List<PosTransactionEntity>>

    @Query("SELECT * FROM pos_transactions WHERE posId = :posId ORDER BY id DESC")
    suspend fun getTransactionsForPos(posId: Long): List<PosTransactionEntity>

    @Query("SELECT * FROM pos_transactions ORDER BY id DESC")
    suspend fun getAllTransactions(): List<PosTransactionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPosTransaction(tx: PosTransactionEntity): Long
}

@Dao
interface PayableDao {
    @Query("SELECT * FROM payables_expenses ORDER BY id DESC")
    fun observeAll(): Flow<List<PayableExpenseEntity>>

    @Query("SELECT * FROM payables_expenses ORDER BY id DESC")
    suspend fun getAll(): List<PayableExpenseEntity>

    @Query("SELECT * FROM payables_expenses WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PayableExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: PayableExpenseEntity): Long

    @Update
    suspend fun update(item: PayableExpenseEntity)
}

@Dao
interface FixedAssetDao {
    @Query("SELECT * FROM fixed_assets ORDER BY id DESC")
    fun observeAll(): Flow<List<FixedAssetEntity>>

    @Query("SELECT * FROM fixed_assets ORDER BY id DESC")
    suspend fun getAll(): List<FixedAssetEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(asset: FixedAssetEntity): Long

    @Update
    suspend fun update(asset: FixedAssetEntity)
}

@Dao
interface FinanceOpsDao {
    @Query("SELECT * FROM exchange_rates ORDER BY id DESC")
    fun observeRates(): Flow<List<ExchangeRateEntity>>

    @Query("SELECT * FROM exchange_rates ORDER BY id DESC")
    suspend fun getRates(): List<ExchangeRateEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRate(rate: ExchangeRateEntity): Long

    @Query("SELECT * FROM reconciliations ORDER BY id DESC")
    fun observeReconciliations(): Flow<List<ReconciliationEntity>>

    @Query("SELECT * FROM reconciliations ORDER BY id DESC")
    suspend fun getReconciliations(): List<ReconciliationEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReconciliation(rec: ReconciliationEntity): Long

    @Query("SELECT * FROM loans ORDER BY id DESC")
    fun observeLoans(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans ORDER BY id DESC")
    suspend fun getLoans(): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE id = :id LIMIT 1")
    suspend fun getLoanById(id: Long): LoanEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLoan(loan: LoanEntity): Long

    @Update
    suspend fun updateLoan(loan: LoanEntity)

    @Query("SELECT * FROM audit_logs ORDER BY id DESC LIMIT 300")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY id DESC")
    suspend fun getAuditLogs(): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(log: AuditLogEntity): Long

    @Query("SELECT * FROM system_settings")
    fun observeSettings(): Flow<List<SystemSettingEntity>>

    @Query("SELECT * FROM system_settings WHERE `key` = :key LIMIT 1")
    suspend fun getSetting(key: String): SystemSettingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSetting(setting: SystemSettingEntity)

    @Query("SELECT * FROM system_settings")
    suspend fun getAllSettings(): List<SystemSettingEntity>

    @Query("SELECT * FROM sync_queue ORDER BY id DESC")
    fun observeSyncQueue(): Flow<List<SyncQueueEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSyncItem(item: SyncQueueEntity): Long
}

@Dao
interface AccountingPeriodDao {
    @Query("SELECT * FROM accounting_periods ORDER BY periodKey DESC")
    fun observeAll(): Flow<List<AccountingPeriodEntity>>

    @Query("SELECT * FROM accounting_periods ORDER BY periodKey DESC")
    suspend fun getAll(): List<AccountingPeriodEntity>

    @Query("SELECT * FROM accounting_periods WHERE status = 'OPEN' ORDER BY periodKey DESC LIMIT 1")
    suspend fun getActivePeriod(): AccountingPeriodEntity?

    @Query("SELECT * FROM accounting_periods WHERE periodKey = :key LIMIT 1")
    suspend fun getByKey(key: String): AccountingPeriodEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(period: AccountingPeriodEntity)

    @Update
    suspend fun update(period: AccountingPeriodEntity)

    @Query("SELECT COUNT(*) FROM accounting_periods")
    suspend fun count(): Int
}

