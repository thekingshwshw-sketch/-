package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object AccountType {
    const val ASSET = "ASSET"
    const val LIABILITY = "LIABILITY"
    const val EQUITY = "EQUITY"
    const val REVENUE = "REVENUE"
    const val EXPENSE = "EXPENSE"
}

object NormalBalance {
    const val DEBIT = "DEBIT"
    const val CREDIT = "CREDIT"
}

object AccountKind {
    const val CASH = "CASH"
    const val WALLET = "WALLET"
    const val BANK = "BANK"
    const val NONE = "NONE"
}

object EntryStatus {
    const val POSTED = "POSTED"
    const val PENDING_APPROVAL = "PENDING_APPROVAL"
    const val REVERSED = "REVERSED"
    const val DRAFT = "DRAFT"
}

object ApprovalState {
    const val APPROVED = "APPROVED"
    const val PENDING = "PENDING"
    const val REJECTED = "REJECTED"
}

object SyncState {
    const val LOCAL_ONLY = "LOCAL_ONLY"
    const val PENDING_SYNC = "PENDING_SYNC"
    const val SYNCED = "SYNCED"
    const val CONFLICT = "CONFLICT"
}

object PosModel {
    const val WHOLESALE = "WHOLESALE"
    const val CONSIGNMENT = "CONSIGNMENT"
}

object ValuationPolicy {
    const val NONE = "NONE"
    const val FIFO = "FIFO"
    const val SPECIFIC_BATCH = "SPECIFIC_BATCH"
}

/**
 * Standard SPIDER NET Chart of Accounts Codes.
 */
object AccountCodes {
    // Assets (1xxx)
    const val CASH_MAIN = "1110"
    const val WALLET_MAIN = "1120"
    const val BANK_MAIN = "1130"
    const val POS_RECEIVABLES = "1210"
    const val INVENTORY_CARDS = "1310"
    const val INVENTORY_CONSIGNMENT = "1320"
    const val FIXED_ASSETS = "1510"
    const val ACCUM_DEPRECIATION = "1590"

    // Liabilities (2xxx)
    const val SUPPLIER_PAYABLES = "2110"
    const val EXPENSE_ACCRUALS = "2120"
    const val PARTNER_PENDING_SETTLEMENT = "2130" // Partner-Paid Business Expenses — Pending Settlement Approval
    const val PARTNER_SETTLEMENT_LIABILITY = "2140"
    const val LOANS_PAYABLE = "2210"
    const val OTHER_OBLIGATIONS = "2290"
    const val PROFIT_DIST_PAYABLE = "2310"

    // Equity (3xxx)
    const val PARTNER_1_CAPITAL = "3110"
    const val PARTNER_2_CAPITAL = "3120"
    const val PARTNER_1_CURRENT = "3210"
    const val PARTNER_2_CURRENT = "3220"
    const val RETAINED_EARNINGS = "3310"
    const val PARTNER_1_DRAWINGS = "3410"
    const val PARTNER_2_DRAWINGS = "3420"
    const val APPROVED_DISTRIBUTIONS = "3510"
    const val OPENING_BALANCE_EQUITY = "3990" // Unconfirmed/pending opening adjustment clearing

    // Revenue (4xxx)
    const val REV_DIRECT_SALES = "4110"
    const val REV_WHOLESALE_SALES = "4120"
    const val REV_OTHER = "4210"

    // Expenses (5xxx)
    const val EXP_COGS_CARDS = "5110"
    const val EXP_INTERNET_SUBS = "5210"
    const val EXP_RENT = "5220"
    const val EXP_ELECTRICITY = "5230"
    const val EXP_MAINTENANCE = "5240"
    const val EXP_SALARIES = "5250"
    const val EXP_TRANSPORT = "5260"
    const val EXP_DEPRECIATION = "5270"
    const val EXP_FX_FEES = "5280"
    const val EXP_OTHER = "5290"
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val code: String,
    val nameAr: String,
    val nameEn: String,
    val type: String,
    val normalBalance: String,
    val parentCode: String? = null,
    val currency: String = "YER",
    val isSystem: Boolean = true,
    val isUnknownOpening: Boolean = false,
    val openingBalanceConfirmed: Boolean = true,
    val isCashAccount: Boolean = false,
    val accountKind: String = AccountKind.NONE,
    val descriptionAr: String = "",
    val isActive: Boolean = true,
)

@Entity(
    tableName = "journal_entries",
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["entryDate"]),
        Index(value = ["status"]),
    ],
)
data class JournalEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryNumber: String,
    val documentRef: String,
    val idempotencyKey: String,
    val entryDate: String, // ISO yyyy-MM-dd
    val descriptionAr: String,
    val sourceModule: String,
    val currency: String = "YER",
    val originalAmountMinor: Long,
    val exchangeRateStr: String = "1",
    val exchangeRateDate: String = "",
    val yerEquivalentMinor: Long,
    val status: String = EntryStatus.POSTED,
    val approvalState: String = ApprovalState.APPROVED,
    val reversalOfEntryId: Long? = null,
    val createdBy: String = "المشغل المحلي",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncState: String = SyncState.LOCAL_ONLY,
    val periodKey: String = "2026-10",
    val originPeriodKey: String? = null,
)

@Entity(
    tableName = "journal_lines",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["code"],
            childColumns = ["accountCode"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["entryId"]),
        Index(value = ["accountCode"]),
    ],
)
data class JournalLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val accountCode: String,
    val debitYerMinor: Long = 0,
    val creditYerMinor: Long = 0,
    val currency: String = "YER",
    val originalDebitMinor: Long = 0,
    val originalCreditMinor: Long = 0,
    val memoAr: String = "",
    val partnerId: Long? = null,
    val posId: Long? = null,
    val supplierId: Long? = null,
)

@Entity(tableName = "partners")
data class PartnerEntity(
    @PrimaryKey val id: Long,
    val nameAr: String,
    val ownershipPercent: Int = 50,
    val capitalAccountCode: String,
    val currentAccountCode: String,
    val drawingsAccountCode: String,
    val capitalConfirmed: Boolean = false,
    val capitalNote: String = "رأس المال الفعلي غير مؤكد — نسبة الملكية 50% لا تعني تساوي المساهمات",
    val phone: String = "",
)

@Entity(
    tableName = "partner_transactions",
    indices = [Index(value = ["partnerId"]), Index(value = ["settlementStatus"])],
)
data class PartnerTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val partnerId: Long,
    val type: String, // EXPENSE_ON_BEHALF, REIMBURSEMENT, CAPITAL, LOAN, WITHDRAWAL, DISTRIBUTION
    val descriptionAr: String,
    val currency: String = "YER",
    val originalAmountMinor: Long,
    val exchangeRateStr: String = "1",
    val exchangeRateDate: String = "2026-10-11",
    val exchangeRateSource: String = "سعر مرجعي",
    val yerEquivalentMinor: Long,
    val actualCardDebitMinor: Long? = null,
    val feesMinor: Long? = null,
    val paymentMethod: String = "",
    val evidenceNote: String = "",
    val settlementStatus: String = "PENDING_APPROVAL", // PENDING_APPROVAL, APPROVED, SETTLED, REJECTED
    val isAmountConfirmed: Boolean = true,
    val date: String,
    val journalEntryId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "card_products")
data class CardProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameAr: String,
    val category: String = "باقات إنترنت",
    val denominationMinor: Long,
    val defaultSalePriceMinor: Long? = null,
    val dataQuota: String = "",
    val validity: String = "",
    val isActive: Boolean = true,
)

@Entity(tableName = "suppliers")
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameAr: String,
    val phone: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "inventory_batches",
    indices = [Index(value = ["productId"]), Index(value = ["batchCode"], unique = true)],
)
data class InventoryBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchCode: String,
    val productId: Long,
    val supplierId: Long? = null,
    val purchaseDate: String,
    val receivedQty: Int,
    val unitCostMinor: Long? = null,
    val totalCostMinor: Long? = null,
    val costConfirmed: Boolean = false,
    val remainingQty: Int,
    val soldRetailQty: Int = 0,
    val soldWholesaleQty: Int = 0,
    val consignedQty: Int = 0,
    val returnedQty: Int = 0,
    val damagedQty: Int = 0,
    val lostQty: Int = 0,
    val status: String = "ACTIVE", // ACTIVE, DEPLETED, UNCONFIRMED_COST
    val documentRef: String = "",
    val notes: String = "",
    val journalEntryId: Long? = null,
    val periodKey: String = "2026-10",
)

@Entity(
    tableName = "inventory_movements",
    indices = [Index(value = ["batchId"]), Index(value = ["productId"])],
)
data class InventoryMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val productId: Long,
    val movementType: String,
    val quantity: Int,
    val unitCostMinor: Long? = null,
    val posId: Long? = null,
    val journalEntryId: Long? = null,
    val referenceDoc: String = "",
    val date: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "card_codes",
    indices = [Index(value = ["batchId"]), Index(value = ["serial"], unique = true)],
)
data class CardCodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val productId: Long,
    val serial: String,
    val pinCode: String,
    val status: String = "IN_STOCK", // IN_STOCK, CONSIGNED, SOLD, DAMAGED, LOST
    val posId: Long? = null,
)

@Entity(tableName = "pos_locations")
data class PosLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameAr: String,
    val ownerName: String = "",
    val phone: String = "",
    val model: String = PosModel.CONSIGNMENT, // WHOLESALE or CONSIGNMENT
    val notes: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "pos_transactions",
    indices = [Index(value = ["posId"])],
)
data class PosTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val posId: Long,
    val type: String, // WHOLESALE_SALE, CONSIGNMENT_DELIVERY, CONSIGNMENT_SALE_CONFIRM, RETURN, DAMAGE, COLLECTION
    val batchId: Long? = null,
    val productId: Long? = null,
    val quantity: Int = 0,
    val saleAmountMinor: Long = 0,
    val costAmountMinor: Long? = null,
    val collectedAmountMinor: Long = 0,
    val date: String,
    val journalEntryId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val periodKey: String = "2026-10",
    val originPeriodKey: String = "2026-10",
)

@Entity(tableName = "payables_expenses")
data class PayableExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vendorName: String,
    val supplierId: Long? = null,
    val expenseAccountCode: String,
    val liabilityAccountCode: String = AccountCodes.EXPENSE_ACCRUALS,
    val descriptionAr: String,
    val originalCurrency: String = "YER",
    val originalAmountMinor: Long,
    val exchangeRateStr: String = "1",
    val yerAmountMinor: Long,
    val paidYerMinor: Long = 0,
    val dueDate: String? = null,
    val transactionDate: String,
    val accountingPeriod: String? = null, // null = unknown
    val status: String = "UNPAID", // UNPAID, PARTIAL, PAID, PENDING_VERIFICATION
    val evidenceNote: String = "",
    val journalEntryId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val periodKey: String = "2026-10",
)

@Entity(tableName = "fixed_assets")
data class FixedAssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assetCode: String,
    val nameAr: String,
    val category: String, // ROUTER, MIKROTIK, SWITCH, MODEM, CABLE, SERVER, OTHER
    val purchaseDate: String? = null,
    val purchaseCostMinor: Long? = null,
    val costConfirmed: Boolean = false,
    val supplierId: Long? = null,
    val location: String = "",
    val ownership: String = "الشركة — سبايدر نت",
    val condition: String = "جيد",
    val warrantyInfo: String = "",
    val usefulLifeMonths: Int? = null,
    val accumulatedDepMinor: Long = 0,
    val depreciationApproved: Boolean = false,
    val status: String = "ACTIVE", // ACTIVE, MAINTENANCE, DISPOSED
    val notes: String = "",
    val journalEntryId: Long? = null,
)

@Entity(tableName = "exchange_rates")
data class ExchangeRateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromCurrency: String,
    val toCurrency: String,
    val rateStr: String,
    val rateDate: String,
    val source: String,
    val isReference: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reconciliations")
data class ReconciliationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // CASH, WALLET, BANK, INVENTORY
    val targetId: String,
    val targetName: String,
    val expectedMinorOrQty: Long,
    val actualMinorOrQty: Long,
    val differenceMinorOrQty: Long,
    val status: String, // MATCHED, DISCREPANCY, INVESTIGATING, RESOLVED
    val notes: String = "",
    val date: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lenderName: String,
    val isPartnerLoan: Boolean = false,
    val partnerId: Long? = null,
    val currency: String = "YER",
    val principalOriginalMinor: Long,
    val exchangeRateStr: String = "1",
    val yerEquivalentMinor: Long,
    val repaidYerMinor: Long = 0,
    val startDate: String,
    val dueDate: String? = null,
    val notes: String = "",
    val status: String = "ACTIVE", // ACTIVE, REPAID
    val journalEntryId: Long? = null,
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String,
    val module: String,
    val entityId: String = "",
    val summaryAr: String,
    val details: String = "",
    val operatorRef: String = "المشغل المحلي (وضع دون إنترنت)",
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "system_settings")
data class SystemSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "sync_queue")
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: String,
    val payloadJson: String,
    val syncState: String = SyncState.LOCAL_ONLY,
    val conflictReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "accounting_periods")
data class AccountingPeriodEntity(
    @PrimaryKey val periodKey: String, // ISO yyyy-MM, e.g. "2026-10"
    val titleAr: String, // e.g. "أكتوبر 2026"
    val startDate: String,
    val endDate: String? = null,
    val status: String = "OPEN", // OPEN, CLOSED
    val cashWithdrawnOnCloseMinor: Long = 0,
    val profitDistributedP1Minor: Long = 0,
    val profitDistributedP2Minor: Long = 0,
    val closingInventoryQty: Int = 0,
    val closingInventoryValueMinor: Long = 0,
    val closingReceivablesMinor: Long = 0,
    val notes: String = "",
    val openedAt: Long = System.currentTimeMillis(),
    val closedAt: Long? = null,
)

