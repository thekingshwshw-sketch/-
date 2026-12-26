package com.example.domain.accounting

import androidx.room.withTransaction
import com.example.data.local.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Deterministic Double-Entry Accounting Engine for SPIDER NET ERP.
 *
 * Enforces:
 * - ASSETS = LIABILITIES + EQUITY
 * - TOTAL DEBITS = TOTAL CREDITS on every single posted transaction
 * - Idempotency keys to prevent duplicate financial posting
 * - Immutable posted entries (corrections via compensating reversal entries only)
 * - Atomic Room database transactions (no partial posting)
 * - Separation of revenue recognition vs collection, expense recognition vs payment
 * - Negative inventory prevention unless explicitly authorized
 * - Historical FX rate preservation
 */
class AccountingEngine(private val db: SpiderNetDatabase) {

    private val accountDao = db.accountDao()
    private val journalDao = db.journalDao()
    private val partnerDao = db.partnerDao()
    private val inventoryDao = db.inventoryDao()
    private val posDao = db.posDao()
    private val payableDao = db.payableDao()
    private val fixedAssetDao = db.fixedAssetDao()
    private val financeOpsDao = db.financeOpsDao()
    private val periodDao = db.periodDao()

    suspend fun getActivePeriod(): AccountingPeriodEntity {
        val open = periodDao.getActivePeriod()
        if (open != null) return open
        val fallback = AccountingPeriodEntity(
            periodKey = "2026-10",
            titleAr = PeriodKeyHelper.titleArFor("2026-10"),
            startDate = ACCOUNTING_START_DATE,
            status = "OPEN",
        )
        periodDao.insert(fallback)
        return fallback
    }

    companion object {
        const val ACCOUNTING_START_DATE = "2026-10-11"
        const val SETTING_START_DATE = "accounting_start_date"
        const val SETTING_BASE_CURRENCY = "base_currency"
        const val SETTING_VALUATION_POLICY = "inventory_valuation_policy"
        const val SETTING_SETUP_DONE = "initial_setup_completed"
        const val SETTING_SERVER_URL = "self_hosted_server_url"
        const val SETTING_LAST_BACKUP = "last_backup_timestamp"
        const val SETTING_RESERVE_PERCENT = "required_reserve_percent"

        fun todayIso(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        fun validateBalancedLines(lines: List<JournalLineDraft>): AccountingResult<Unit> {
            if (lines.size < 2) {
                return AccountingResult.Failure("القيد المحاسبي يجب أن يحتوي على طرفين على الأقل (مدين ودائن).", "MIN_LINES")
            }
            var totalDebit = 0L
            var totalCredit = 0L
            for (line in lines) {
                if (line.debitYerMinor < 0 || line.creditYerMinor < 0) {
                    return AccountingResult.Failure("لا يُسمح بقيم سالبة في سطور القيد المحاسبي.", "NEGATIVE_LINE")
                }
                if (line.debitYerMinor > 0 && line.creditYerMinor > 0) {
                    return AccountingResult.Failure("لا يمكن للسطر الواحد أن يكون مديناً ودائناً في آن واحد.", "BOTH_SIDES")
                }
                totalDebit = Math.addExact(totalDebit, line.debitYerMinor)
                totalCredit = Math.addExact(totalCredit, line.creditYerMinor)
            }
            if (totalDebit == 0L || totalCredit == 0L) {
                return AccountingResult.Failure("قيمة القيد المحاسبي يجب أن تكون أكبر من صفر.", "ZERO_ENTRY")
            }
            if (totalDebit != totalCredit) {
                val diff = MoneyMath.formatMoney(kotlin.math.abs(totalDebit - totalCredit), "YER")
                return AccountingResult.Failure(
                    "رفض القيد غير المتوازن: إجمالي المدين لا يساوي إجمالي الدائن (الفرق: $diff).",
                    "UNBALANCED_ENTRY",
                )
            }
            return AccountingResult.Success(Unit)
        }
    }

    /**
     * Core atomic posting method. Verifies balance, account existence, and idempotency.
     */
    suspend fun postJournalEntry(
        documentRef: String,
        idempotencyKey: String,
        entryDate: String,
        descriptionAr: String,
        sourceModule: String,
        lines: List<JournalLineDraft>,
        currency: String = "YER",
        originalAmountMinor: Long? = null,
        exchangeRateStr: String = "1",
        exchangeRateDate: String = entryDate,
        status: String = EntryStatus.POSTED,
        approvalState: String = ApprovalState.APPROVED,
        reversalOfEntryId: Long? = null,
        notes: String = "",
        periodKeyOverride: String? = null,
        originPeriodKey: String? = null,
    ): AccountingResult<Long> {
        val balanceCheck = validateBalancedLines(lines)
        if (balanceCheck is AccountingResult.Failure) return balanceCheck

        return try {
            db.withTransaction {
                // Idempotency guard against duplicate submissions or sync retries
                val existing = journalDao.getEntryByIdempotencyKey(idempotencyKey)
                if (existing != null) {
                    return@withTransaction AccountingResult.Failure(
                        "تم رفض التكرار: العملية مسجلة مسبقاً بالمرجع (${existing.entryNumber}).",
                        "DUPLICATE_IDEMPOTENCY",
                    )
                }

                // Verify all referenced accounts exist
                for (line in lines) {
                    val acc = accountDao.getByCode(line.accountCode)
                        ?: return@withTransaction AccountingResult.Failure(
                            "الحساب المحاسبي (${line.accountCode}) غير موجود في دليل الحسابات.",
                            "ACCOUNT_NOT_FOUND",
                        )
                    if (!acc.isActive) {
                        return@withTransaction AccountingResult.Failure(
                            "الحساب (${acc.nameAr}) معطّل ولا يمكن الترحيل إليه.",
                            "ACCOUNT_INACTIVE",
                        )
                    }
                }

                val totalYer = lines.sumOf { it.debitYerMinor }
                val count = journalDao.countEntries() + 1
                val entryNumber = "JV-${entryDate.replace("-", "")}-${count.toString().padStart(4, '0')}"
                val activePeriodKey = periodKeyOverride ?: getActivePeriod().periodKey

                val entryId = journalDao.insertEntry(
                    JournalEntryEntity(
                        entryNumber = entryNumber,
                        documentRef = documentRef,
                        idempotencyKey = idempotencyKey,
                        entryDate = entryDate,
                        descriptionAr = descriptionAr,
                        sourceModule = sourceModule,
                        currency = currency,
                        originalAmountMinor = originalAmountMinor ?: totalYer,
                        exchangeRateStr = exchangeRateStr,
                        exchangeRateDate = exchangeRateDate,
                        yerEquivalentMinor = totalYer,
                        status = status,
                        approvalState = approvalState,
                        reversalOfEntryId = reversalOfEntryId,
                        notes = notes,
                        periodKey = activePeriodKey,
                        originPeriodKey = originPeriodKey,
                    )
                )

                journalDao.insertLines(
                    lines.map { line ->
                        JournalLineEntity(
                            entryId = entryId,
                            accountCode = line.accountCode,
                            debitYerMinor = line.debitYerMinor,
                            creditYerMinor = line.creditYerMinor,
                            currency = line.currency,
                            originalDebitMinor = line.originalDebitMinor,
                            originalCreditMinor = line.originalCreditMinor,
                            memoAr = line.memoAr,
                            partnerId = line.partnerId,
                            posId = line.posId,
                            supplierId = line.supplierId,
                        )
                    }
                )

                financeOpsDao.insertAuditLog(
                    AuditLogEntity(
                        action = "POST_JOURNAL",
                        module = sourceModule,
                        entityId = entryNumber,
                        summaryAr = descriptionAr,
                        details = "المبلغ: ${MoneyMath.formatMoney(totalYer, "YER")} | الحالة: $status",
                    )
                )

                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر ترحيل القيد المحاسبي.", "DB_ERROR")
        }
    }

    /**
     * Controlled reversal: never deletes a posted transaction; posts an equal-and-opposite entry.
     */
    suspend fun reverseJournalEntry(entryId: Long, reasonAr: String): AccountingResult<Long> {
        return try {
            db.withTransaction {
                val original = journalDao.getEntryById(entryId)
                    ?: return@withTransaction AccountingResult.Failure("القيد الأصلي غير موجود.", "NOT_FOUND")
                if (original.status == EntryStatus.REVERSED) {
                    return@withTransaction AccountingResult.Failure("تم عكس هذا القيد مسبقاً.", "ALREADY_REVERSED")
                }
                val origLines = journalDao.getLinesForEntry(entryId)
                val reversedLines = origLines.map { line ->
                    JournalLineDraft(
                        accountCode = line.accountCode,
                        debitYerMinor = line.creditYerMinor,
                        creditYerMinor = line.debitYerMinor,
                        currency = line.currency,
                        originalDebitMinor = line.originalCreditMinor,
                        originalCreditMinor = line.originalDebitMinor,
                        memoAr = "عكس: ${line.memoAr}",
                        partnerId = line.partnerId,
                        posId = line.posId,
                        supplierId = line.supplierId,
                    )
                }

                val count = journalDao.countEntries() + 1
                val revNumber = "REV-${todayIso().replace("-", "")}-${count.toString().padStart(4, '0')}"
                val revEntryId = journalDao.insertEntry(
                    JournalEntryEntity(
                        entryNumber = revNumber,
                        documentRef = "REV-${original.entryNumber}",
                        idempotencyKey = "reversal-$entryId",
                        entryDate = todayIso(),
                        descriptionAr = "قيد عكسي لـ ${original.entryNumber}: $reasonAr",
                        sourceModule = "REVERSAL",
                        currency = original.currency,
                        originalAmountMinor = original.originalAmountMinor,
                        exchangeRateStr = original.exchangeRateStr,
                        exchangeRateDate = original.exchangeRateDate,
                        yerEquivalentMinor = original.yerEquivalentMinor,
                        status = EntryStatus.POSTED,
                        approvalState = ApprovalState.APPROVED,
                        reversalOfEntryId = entryId,
                        notes = reasonAr,
                    )
                )
                journalDao.insertLines(
                    reversedLines.map { line ->
                        JournalLineEntity(
                            entryId = revEntryId,
                            accountCode = line.accountCode,
                            debitYerMinor = line.debitYerMinor,
                            creditYerMinor = line.creditYerMinor,
                            currency = line.currency,
                            originalDebitMinor = line.originalDebitMinor,
                            originalCreditMinor = line.originalCreditMinor,
                            memoAr = line.memoAr,
                            partnerId = line.partnerId,
                            posId = line.posId,
                            supplierId = line.supplierId,
                        )
                    }
                )
                journalDao.updateEntry(
                    original.copy(
                        status = EntryStatus.REVERSED,
                        updatedAt = System.currentTimeMillis(),
                        notes = "${original.notes}\n[تم العكس بالقيد $revNumber: $reasonAr]".trim(),
                    )
                )
                financeOpsDao.insertAuditLog(
                    AuditLogEntity(
                        action = "REVERSE_JOURNAL",
                        module = "JOURNAL",
                        entityId = original.entryNumber,
                        summaryAr = "عكس القيد ${original.entryNumber} بالقيد $revNumber",
                        details = reasonAr,
                    )
                )
                AccountingResult.Success(revEntryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر عكس القيد المحاسبي.")
        }
    }

    // -------------------------------------------------------------------------
    // BUSINESS EVENT HELPERS (All route through balanced double-entry engine)
    // -------------------------------------------------------------------------

    /** Confirm an opening balance (replaces unconfirmed unknown state — never silently assumed zero). */
    suspend fun confirmOpeningBalance(
        accountCode: String,
        confirmedAmountMinor: Long,
        date: String = ACCOUNTING_START_DATE,
        notes: String = "",
    ): AccountingResult<Long?> {
        if (confirmedAmountMinor < 0) {
            return AccountingResult.Failure("الرصيد الافتتاحي المؤكد لا يمكن أن يكون سالباً.")
        }
        return db.withTransaction {
            val account = accountDao.getByCode(accountCode)
                ?: return@withTransaction AccountingResult.Failure("الحساب غير موجود.")

            accountDao.update(
                account.copy(
                    isUnknownOpening = false,
                    openingBalanceConfirmed = true,
                )
            )
            financeOpsDao.insertAuditLog(
                AuditLogEntity(
                    action = "CONFIRM_OPENING",
                    module = "SETUP",
                    entityId = accountCode,
                    summaryAr = "تأكيد الرصيد الافتتاحي لـ ${account.nameAr}: ${MoneyMath.formatMoney(confirmedAmountMinor)}",
                    details = notes,
                )
            )
            if (confirmedAmountMinor == 0L) {
                return@withTransaction AccountingResult.Success(null)
            }

            val isDebitNormal = account.normalBalance == NormalBalance.DEBIT
            val lines = if (isDebitNormal) {
                listOf(
                    JournalLineDraft(accountCode, debitYerMinor = confirmedAmountMinor, memoAr = "رصيد افتتاحي مؤكد"),
                    JournalLineDraft(AccountCodes.OPENING_BALANCE_EQUITY, creditYerMinor = confirmedAmountMinor, memoAr = "مقابل رصيد افتتاحي"),
                )
            } else {
                listOf(
                    JournalLineDraft(AccountCodes.OPENING_BALANCE_EQUITY, debitYerMinor = confirmedAmountMinor, memoAr = "مقابل رصيد افتتاحي"),
                    JournalLineDraft(accountCode, creditYerMinor = confirmedAmountMinor, memoAr = "رصيد افتتاحي مؤكد"),
                )
            }
            val result = postJournalEntry(
                documentRef = "OPEN-$accountCode",
                idempotencyKey = "opening-$accountCode-${UUID.randomUUID()}",
                entryDate = date,
                descriptionAr = "إثبات رصيد افتتاحي مؤكد: ${account.nameAr}",
                sourceModule = "OPENING_BALANCE",
                lines = lines,
                notes = notes,
            )
            when (result) {
                is AccountingResult.Success -> AccountingResult.Success(result.data)
                is AccountingResult.Failure -> result
            }
        }
    }

    /** Internal transfer between Cash/Wallet/Bank (never creates revenue or expense). */
    suspend fun recordInternalTransfer(
        fromAccountCode: String,
        toAccountCode: String,
        amountMinor: Long,
        date: String = todayIso(),
        reference: String = "",
        notes: String = "",
        idempotencyKey: String = "transfer-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (fromAccountCode == toAccountCode) {
            return AccountingResult.Failure("لا يمكن التحويل من نفس الحساب إلى نفسه.")
        }
        if (amountMinor <= 0) {
            return AccountingResult.Failure("مبلغ التحويل يجب أن يكون أكبر من صفر.")
        }
        return postJournalEntry(
            documentRef = reference.ifBlank { "TRF-${System.currentTimeMillis()}" },
            idempotencyKey = idempotencyKey,
            entryDate = date,
            descriptionAr = "تحويل مالي داخلي (${fromAccountCode} ← ${toAccountCode})",
            sourceModule = "TRANSFER",
            lines = listOf(
                JournalLineDraft(toAccountCode, debitYerMinor = amountMinor, memoAr = "وارد تحويل داخلي"),
                JournalLineDraft(fromAccountCode, creditYerMinor = amountMinor, memoAr = "صادر تحويل داخلي"),
            ),
            notes = notes,
        )
    }

    /** Purchase inventory batch (cost confirmed or explicitly unconfirmed). */
    suspend fun recordInventoryPurchase(
        productId: Long,
        batchCode: String,
        quantity: Int,
        totalCostMinor: Long?, // null = cost unknown / unconfirmed
        paymentAccountCode: String?, // null = on credit (supplier payable)
        supplierId: Long? = null,
        date: String = todayIso(),
        notes: String = "",
        idempotencyKey: String = "inv-buy-${batchCode}-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (quantity <= 0) return AccountingResult.Failure("الكمية المشتراة يجب أن تكون أكبر من صفر.")
        if (totalCostMinor != null && totalCostMinor <= 0) {
            return AccountingResult.Failure("تكلفة الشراء يجب أن تكون أكبر من صفر أو تُترك غير مؤكدة.")
        }

        return try {
            db.withTransaction {
                val product = inventoryDao.getProductById(productId)
                    ?: return@withTransaction AccountingResult.Failure("فئة الكرت غير موجودة.")

                val unitCost = totalCostMinor?.let { MoneyMath.divideMinorByQty(it, quantity) }
                val costConfirmed = totalCostMinor != null
                var entryId: Long? = null

                if (costConfirmed && totalCostMinor != null) {
                    val creditAccount = paymentAccountCode ?: AccountCodes.SUPPLIER_PAYABLES
                    val postResult = postJournalEntry(
                        documentRef = "PO-$batchCode",
                        idempotencyKey = idempotencyKey,
                        entryDate = date,
                        descriptionAr = "شراء دفعة مخزون كروت: ${product.nameAr} (عدد $quantity)",
                        sourceModule = "PURCHASE",
                        lines = listOf(
                            JournalLineDraft(AccountCodes.INVENTORY_CARDS, debitYerMinor = totalCostMinor, memoAr = "دفعة $batchCode"),
                            JournalLineDraft(creditAccount, creditYerMinor = totalCostMinor, supplierId = supplierId, memoAr = "سداد/ذمة شراء دفعة $batchCode"),
                        ),
                        notes = notes,
                    )
                    if (postResult is AccountingResult.Failure) return@withTransaction postResult
                    entryId = (postResult as AccountingResult.Success).data
                }

                val activePeriodKey = getActivePeriod().periodKey
                val batchId = inventoryDao.insertBatch(
                    InventoryBatchEntity(
                        batchCode = batchCode,
                        productId = productId,
                        supplierId = supplierId,
                        purchaseDate = date,
                        receivedQty = quantity,
                        unitCostMinor = unitCost,
                        totalCostMinor = totalCostMinor,
                        costConfirmed = costConfirmed,
                        remainingQty = quantity,
                        status = if (costConfirmed) "ACTIVE" else "UNCONFIRMED_COST",
                        documentRef = "PO-$batchCode",
                        notes = notes,
                        journalEntryId = entryId,
                        periodKey = activePeriodKey,
                    )
                )
                inventoryDao.insertMovement(
                    InventoryMovementEntity(
                        batchId = batchId,
                        productId = productId,
                        movementType = "PURCHASE",
                        quantity = quantity,
                        unitCostMinor = unitCost,
                        journalEntryId = entryId,
                        referenceDoc = "PO-$batchCode",
                        date = date,
                        notes = if (costConfirmed) notes else "تكلفة غير مؤكدة — بانتظار التحقق",
                    )
                )
                if (!costConfirmed) {
                    financeOpsDao.insertAuditLog(
                        AuditLogEntity(
                            action = "UNCONFIRMED_INVENTORY_ADD",
                            module = "INVENTORY",
                            entityId = batchCode,
                            summaryAr = "استلام دفعة كروت بتكلفة غير مؤكدة: ${product.nameAr} (عدد $quantity)",
                            details = "لم يتم ترحيل قيد مالي لعدم تأكيد التكلفة الفعلية.",
                        )
                    )
                }
                AccountingResult.Success(batchId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل دفعة الشراء.")
        }
    }

    /** Direct retail card sale. Separates revenue from COGS (COGS posted only when cost is confirmed). */
    suspend fun recordDirectSale(
        batchId: Long,
        quantity: Int,
        totalSaleAmountMinor: Long,
        collectionAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        allowNegativeOverride: Boolean = false,
        notes: String = "",
        idempotencyKey: String = "retail-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (quantity <= 0) return AccountingResult.Failure("الكمية المباعة يجب أن تكون أكبر من صفر.")
        if (totalSaleAmountMinor <= 0) return AccountingResult.Failure("قيمة البيع يجب أن تكون أكبر من صفر.")

        return try {
            db.withTransaction {
                val batch = inventoryDao.getBatchById(batchId)
                    ?: return@withTransaction AccountingResult.Failure("الدفعة غير موجودة.")
                if (!allowNegativeOverride && batch.remainingQty < quantity) {
                    return@withTransaction AccountingResult.Failure(
                        "رفض المخزون السالب: المتوفر في الدفعة (${batch.batchCode}) هو ${batch.remainingQty} فقط.",
                        "NEGATIVE_INVENTORY",
                    )
                }
                val product = inventoryDao.getProductById(batch.productId)
                    ?: return@withTransaction AccountingResult.Failure("المنتج غير موجود.")

                val lines = mutableListOf(
                    JournalLineDraft(collectionAccountCode, debitYerMinor = totalSaleAmountMinor, memoAr = "تحصيل مبيعات مباشرة"),
                    JournalLineDraft(AccountCodes.REV_DIRECT_SALES, creditYerMinor = totalSaleAmountMinor, memoAr = "إيراد بيع ${quantity} كرت ${product.nameAr}"),
                )

                // Record COGS ONLY when actual unit cost is confirmed — never infer from selling price!
                val cogsMinor = if (batch.costConfirmed && batch.unitCostMinor != null) {
                    MoneyMath.multiplyMinorByQty(batch.unitCostMinor, quantity)
                } else null

                if (cogsMinor != null && cogsMinor > 0) {
                    lines.add(JournalLineDraft(AccountCodes.EXP_COGS_CARDS, debitYerMinor = cogsMinor, memoAr = "تكلفة كروت مباعة (${batch.batchCode})"))
                    lines.add(JournalLineDraft(AccountCodes.INVENTORY_CARDS, creditYerMinor = cogsMinor, memoAr = "صرف من المخزون (${batch.batchCode})"))
                }

                val postResult = postJournalEntry(
                    documentRef = "SALE-${batch.batchCode}",
                    idempotencyKey = idempotencyKey,
                    entryDate = date,
                    descriptionAr = "بيع مباشر: $quantity كرت ${product.nameAr}",
                    sourceModule = "DIRECT_SALE",
                    lines = lines,
                    originalAmountMinor = totalSaleAmountMinor,
                    notes = if (cogsMinor == null) "$notes [ملاحظة: التكلفة غير مؤكدة فلم تُرحل تكلفة المبيعات]".trim() else notes,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data

                val newRem = batch.remainingQty - quantity
                inventoryDao.updateBatch(
                    batch.copy(
                        remainingQty = newRem,
                        soldRetailQty = batch.soldRetailQty + quantity,
                        status = if (newRem == 0 && batch.consignedQty == 0) "DEPLETED" else batch.status,
                    )
                )
                inventoryDao.insertMovement(
                    InventoryMovementEntity(
                        batchId = batchId,
                        productId = batch.productId,
                        movementType = "RETAIL_SALE",
                        quantity = quantity,
                        unitCostMinor = batch.unitCostMinor,
                        journalEntryId = entryId,
                        referenceDoc = "SALE-${batch.batchCode}",
                        date = date,
                        notes = notes,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل البيع المباشر.")
        }
    }

    /** Wholesale sale to POS (recognizes POS receivable & revenue — separate from collection!). */
    suspend fun recordWholesaleSale(
        posId: Long,
        batchId: Long,
        quantity: Int,
        totalSaleAmountMinor: Long,
        date: String = todayIso(),
        notes: String = "",
        idempotencyKey: String = "ws-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (quantity <= 0 || totalSaleAmountMinor <= 0) {
            return AccountingResult.Failure("الكمية وقيمة البيع بالجملة يجب أن تكونا أكبر من صفر.")
        }
        return try {
            db.withTransaction {
                val pos = posDao.getPosById(posId)
                    ?: return@withTransaction AccountingResult.Failure("نقطة البيع غير موجودة.")
                val batch = inventoryDao.getBatchById(batchId)
                    ?: return@withTransaction AccountingResult.Failure("الدفعة غير موجودة.")
                if (batch.remainingQty < quantity) {
                    return@withTransaction AccountingResult.Failure(
                        "رفض المخزون السالب: المتوفر في الدفعة ${batch.remainingQty} كرت فقط.",
                        "NEGATIVE_INVENTORY",
                    )
                }

                val lines = mutableListOf(
                    JournalLineDraft(AccountCodes.POS_RECEIVABLES, debitYerMinor = totalSaleAmountMinor, posId = posId, memoAr = "مديونية بيع جملة: ${pos.nameAr}"),
                    JournalLineDraft(AccountCodes.REV_WHOLESALE_SALES, creditYerMinor = totalSaleAmountMinor, posId = posId, memoAr = "إيراد بيع جملة (${quantity} كرت)"),
                )
                val cogsMinor = if (batch.costConfirmed && batch.unitCostMinor != null) {
                    MoneyMath.multiplyMinorByQty(batch.unitCostMinor, quantity)
                } else null
                if (cogsMinor != null && cogsMinor > 0) {
                    lines.add(JournalLineDraft(AccountCodes.EXP_COGS_CARDS, debitYerMinor = cogsMinor, memoAr = "تكلفة بيع جملة"))
                    lines.add(JournalLineDraft(AccountCodes.INVENTORY_CARDS, creditYerMinor = cogsMinor, memoAr = "صرف مخزون جملة"))
                }

                val postResult = postJournalEntry(
                    documentRef = "WS-${pos.id}-${batch.batchCode}",
                    idempotencyKey = idempotencyKey,
                    entryDate = date,
                    descriptionAr = "بيع بالجملة لنقطة البيع ${pos.nameAr} (عدد $quantity)",
                    sourceModule = "WHOLESALE",
                    lines = lines,
                    originalAmountMinor = totalSaleAmountMinor,
                    notes = notes,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data

                inventoryDao.updateBatch(
                    batch.copy(
                        remainingQty = batch.remainingQty - quantity,
                        soldWholesaleQty = batch.soldWholesaleQty + quantity,
                    )
                )
                inventoryDao.insertMovement(
                    InventoryMovementEntity(
                        batchId = batchId,
                        productId = batch.productId,
                        movementType = "WHOLESALE_SALE",
                        quantity = quantity,
                        unitCostMinor = batch.unitCostMinor,
                        posId = posId,
                        journalEntryId = entryId,
                        date = date,
                        notes = notes,
                    )
                )
                val activePeriodKey = getActivePeriod().periodKey
                posDao.insertPosTransaction(
                    PosTransactionEntity(
                        posId = posId,
                        type = "WHOLESALE_SALE",
                        batchId = batchId,
                        productId = batch.productId,
                        quantity = quantity,
                        saleAmountMinor = totalSaleAmountMinor,
                        costAmountMinor = cogsMinor,
                        date = date,
                        journalEntryId = entryId,
                        notes = notes,
                        periodKey = activePeriodKey,
                        originPeriodKey = activePeriodKey,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل البيع بالجملة.")
        }
    }

    /** Consignment delivery — DOES NOT recognize revenue! Inventory stays company-owned. */
    suspend fun recordConsignmentDelivery(
        posId: Long,
        batchId: Long,
        quantity: Int,
        date: String = todayIso(),
        notes: String = "",
    ): AccountingResult<Long> {
        if (quantity <= 0) return AccountingResult.Failure("الكمية المسلّمة يجب أن تكون أكبر من صفر.")
        return try {
            db.withTransaction {
                val pos = posDao.getPosById(posId)
                    ?: return@withTransaction AccountingResult.Failure("نقطة البيع غير موجودة.")
                val batch = inventoryDao.getBatchById(batchId)
                    ?: return@withTransaction AccountingResult.Failure("الدفعة غير موجودة.")
                if (batch.remainingQty < quantity) {
                    return@withTransaction AccountingResult.Failure(
                        "رفض المخزون السالب: المتوفر بالمستودع ${batch.remainingQty} فقط.",
                        "NEGATIVE_INVENTORY",
                    )
                }

                // Move inventory value between Warehouse and Consignment ONLY if cost confirmed (ZERO REVENUE!)
                var entryId: Long? = null
                if (batch.costConfirmed && batch.unitCostMinor != null) {
                    val valueMinor = MoneyMath.multiplyMinorByQty(batch.unitCostMinor, quantity)
                    val postResult = postJournalEntry(
                        documentRef = "CONS-${pos.id}-${batch.batchCode}",
                        idempotencyKey = "cons-del-${posId}-${batchId}-${System.currentTimeMillis()}",
                        entryDate = date,
                        descriptionAr = "تسليم كروت بالتصريف لنقطة البيع ${pos.nameAr} (بدون إثبات إيراد)",
                        sourceModule = "CONSIGNMENT",
                        lines = listOf(
                            JournalLineDraft(AccountCodes.INVENTORY_CONSIGNMENT, debitYerMinor = valueMinor, posId = posId, memoAr = "مخزون تصريف طرف ${pos.nameAr}"),
                            JournalLineDraft(AccountCodes.INVENTORY_CARDS, creditYerMinor = valueMinor, memoAr = "تحويل من المستودع للتصريف"),
                        ),
                        notes = notes,
                    )
                    if (postResult is AccountingResult.Failure) return@withTransaction postResult
                    entryId = (postResult as AccountingResult.Success).data
                }

                inventoryDao.updateBatch(
                    batch.copy(
                        remainingQty = batch.remainingQty - quantity,
                        consignedQty = batch.consignedQty + quantity,
                    )
                )
                inventoryDao.insertMovement(
                    InventoryMovementEntity(
                        batchId = batchId,
                        productId = batch.productId,
                        movementType = "CONSIGNMENT_DELIVERY",
                        quantity = quantity,
                        unitCostMinor = batch.unitCostMinor,
                        posId = posId,
                        journalEntryId = entryId,
                        date = date,
                        notes = notes,
                    )
                )
                val activePeriodKey = getActivePeriod().periodKey
                val txId = posDao.insertPosTransaction(
                    PosTransactionEntity(
                        posId = posId,
                        type = "CONSIGNMENT_DELIVERY",
                        batchId = batchId,
                        productId = batch.productId,
                        quantity = quantity,
                        saleAmountMinor = 0,
                        costAmountMinor = if (batch.costConfirmed && batch.unitCostMinor != null) MoneyMath.multiplyMinorByQty(batch.unitCostMinor, quantity) else null,
                        date = date,
                        journalEntryId = entryId,
                        notes = notes,
                        periodKey = activePeriodKey,
                        originPeriodKey = batch.periodKey,
                    )
                )
                financeOpsDao.insertAuditLog(
                    AuditLogEntity(
                        action = "CONSIGNMENT_DELIVERY",
                        module = "POS",
                        entityId = "POS-$posId",
                        summaryAr = "تسليم $quantity كرت بالتصريف لـ ${pos.nameAr} (لا يُعد إيراداً حتى تأكيد البيع)",
                        details = notes,
                    )
                )
                AccountingResult.Success(txId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسليم بضاعة التصريف.")
        }
    }

    /** Confirm actual consignment sales at POS — NOW recognizes revenue + receivable + COGS. */
    suspend fun confirmConsignmentSale(
        posId: Long,
        batchId: Long,
        quantitySold: Int,
        confirmedSaleAmountMinor: Long,
        date: String = todayIso(),
        notes: String = "",
        idempotencyKey: String = "cons-sale-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (quantitySold <= 0 || confirmedSaleAmountMinor <= 0) {
            return AccountingResult.Failure("الكمية المؤكد بيعها والمبلغ يجب أن يكونا أكبر من صفر.")
        }
        return try {
            db.withTransaction {
                val pos = posDao.getPosById(posId)
                    ?: return@withTransaction AccountingResult.Failure("نقطة البيع غير موجودة.")
                val batch = inventoryDao.getBatchById(batchId)
                    ?: return@withTransaction AccountingResult.Failure("الدفعة غير موجودة.")
                if (batch.consignedQty < quantitySold) {
                    return@withTransaction AccountingResult.Failure(
                        "الكمية المتوفرة بالتصريف (${batch.consignedQty}) أقل من الكمية المراد تأكيد بيعها.",
                        "NEGATIVE_INVENTORY",
                    )
                }

                val lines = mutableListOf(
                    JournalLineDraft(AccountCodes.POS_RECEIVABLES, debitYerMinor = confirmedSaleAmountMinor, posId = posId, memoAr = "ذمة مبيعات تصريف مؤكدة: ${pos.nameAr}"),
                    JournalLineDraft(AccountCodes.REV_WHOLESALE_SALES, creditYerMinor = confirmedSaleAmountMinor, posId = posId, memoAr = "إيراد بيع تصريف مؤكد ($quantitySold كرت)"),
                )
                val cogsMinor = if (batch.costConfirmed && batch.unitCostMinor != null) {
                    MoneyMath.multiplyMinorByQty(batch.unitCostMinor, quantitySold)
                } else null
                if (cogsMinor != null && cogsMinor > 0) {
                    lines.add(JournalLineDraft(AccountCodes.EXP_COGS_CARDS, debitYerMinor = cogsMinor, memoAr = "تكلفة مبيعات تصريف مؤكدة"))
                    lines.add(JournalLineDraft(AccountCodes.INVENTORY_CONSIGNMENT, creditYerMinor = cogsMinor, posId = posId, memoAr = "تخفيض مخزون التصريف"))
                }

                val postResult = postJournalEntry(
                    documentRef = "CSALE-${pos.id}-${batch.batchCode}",
                    idempotencyKey = idempotencyKey,
                    entryDate = date,
                    descriptionAr = "تأكيد بيع $quantitySold كرت تصريف لدى ${pos.nameAr}",
                    sourceModule = "CONSIGNMENT_SALE",
                    lines = lines,
                    originalAmountMinor = confirmedSaleAmountMinor,
                    notes = notes,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data

                inventoryDao.updateBatch(
                    batch.copy(
                        consignedQty = batch.consignedQty - quantitySold,
                        soldWholesaleQty = batch.soldWholesaleQty + quantitySold,
                    )
                )
                inventoryDao.insertMovement(
                    InventoryMovementEntity(
                        batchId = batchId,
                        productId = batch.productId,
                        movementType = "CONSIGNMENT_SALE_CONFIRMED",
                        quantity = quantitySold,
                        unitCostMinor = batch.unitCostMinor,
                        posId = posId,
                        journalEntryId = entryId,
                        date = date,
                        notes = notes,
                    )
                )
                val activePeriodKey = getActivePeriod().periodKey
                posDao.insertPosTransaction(
                    PosTransactionEntity(
                        posId = posId,
                        type = "CONSIGNMENT_SALE_CONFIRM",
                        batchId = batchId,
                        productId = batch.productId,
                        quantity = quantitySold,
                        saleAmountMinor = confirmedSaleAmountMinor,
                        costAmountMinor = cogsMinor,
                        date = date,
                        journalEntryId = entryId,
                        notes = notes,
                        periodKey = activePeriodKey,
                        originPeriodKey = activePeriodKey,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تأكيد مبيعات التصريف.")
        }
    }

    /** Consignment return back to warehouse — zero revenue! */
    suspend fun recordConsignmentReturn(
        posId: Long,
        batchId: Long,
        quantityReturned: Int,
        date: String = todayIso(),
        notes: String = "",
    ): AccountingResult<Long> {
        if (quantityReturned <= 0) return AccountingResult.Failure("الكمية المرتجعة يجب أن تكون أكبر من صفر.")
        return try {
            db.withTransaction {
                val pos = posDao.getPosById(posId)
                    ?: return@withTransaction AccountingResult.Failure("نقطة البيع غير موجودة.")
                val batch = inventoryDao.getBatchById(batchId)
                    ?: return@withTransaction AccountingResult.Failure("الدفعة غير موجودة.")
                if (batch.consignedQty < quantityReturned) {
                    return@withTransaction AccountingResult.Failure("الكمية المرتجعة أكبر من المسلمة بالتصريف.")
                }

                var entryId: Long? = null
                if (batch.costConfirmed && batch.unitCostMinor != null) {
                    val valueMinor = MoneyMath.multiplyMinorByQty(batch.unitCostMinor, quantityReturned)
                    val postResult = postJournalEntry(
                        documentRef = "CRET-${pos.id}-${batch.batchCode}",
                        idempotencyKey = "cons-ret-${UUID.randomUUID()}",
                        entryDate = date,
                        descriptionAr = "إرجاع $quantityReturned كرت تصريف من ${pos.nameAr} للمستودع",
                        sourceModule = "CONSIGNMENT_RETURN",
                        lines = listOf(
                            JournalLineDraft(AccountCodes.INVENTORY_CARDS, debitYerMinor = valueMinor, memoAr = "استرداد للمستودع"),
                            JournalLineDraft(AccountCodes.INVENTORY_CONSIGNMENT, creditYerMinor = valueMinor, posId = posId, memoAr = "مرتجع تصريف"),
                        ),
                        notes = notes,
                    )
                    if (postResult is AccountingResult.Failure) return@withTransaction postResult
                    entryId = (postResult as AccountingResult.Success).data
                }

                inventoryDao.updateBatch(
                    batch.copy(
                        consignedQty = batch.consignedQty - quantityReturned,
                        remainingQty = batch.remainingQty + quantityReturned,
                        returnedQty = batch.returnedQty + quantityReturned,
                    )
                )
                inventoryDao.insertMovement(
                    InventoryMovementEntity(
                        batchId = batchId,
                        productId = batch.productId,
                        movementType = "CONSIGNMENT_RETURN",
                        quantity = quantityReturned,
                        unitCostMinor = batch.unitCostMinor,
                        posId = posId,
                        journalEntryId = entryId,
                        date = date,
                        notes = notes,
                    )
                )
                val txId = posDao.insertPosTransaction(
                    PosTransactionEntity(
                        posId = posId,
                        type = "RETURN",
                        batchId = batchId,
                        productId = batch.productId,
                        quantity = quantityReturned,
                        date = date,
                        journalEntryId = entryId,
                        notes = notes,
                    )
                )
                AccountingResult.Success(txId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل مرتجع التصريف.")
        }
    }

    /** Record POS cash/wallet collection. Reduces Receivable — DOES NOT create new revenue!
     *  When [originPeriodKey] differs from the active month, allocates the payment strictly to that prior month's debt!
     */
    suspend fun recordPosCollection(
        posId: Long,
        amountMinor: Long,
        toAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        notes: String = "",
        idempotencyKey: String = "pos-col-${UUID.randomUUID()}",
        originPeriodKey: String? = null,
    ): AccountingResult<Long> {
        if (amountMinor <= 0) return AccountingResult.Failure("مبلغ التحصيل يجب أن يكون أكبر من صفر.")
        return try {
            db.withTransaction {
                val pos = posDao.getPosById(posId)
                    ?: return@withTransaction AccountingResult.Failure("نقطة البيع غير موجودة.")
                val activePeriodKey = getActivePeriod().periodKey
                val targetOriginKey = originPeriodKey ?: activePeriodKey
                val isPriorDebt = targetOriginKey != activePeriodKey
                val periodTagAr = if (isPriorDebt) {
                    "سداد دين سابق من شهر ${PeriodKeyHelper.titleArFor(targetOriginKey)} ($targetOriginKey)"
                } else {
                    "تحصيل تابع لشهر ${PeriodKeyHelper.titleArFor(activePeriodKey)}"
                }
                val postResult = postJournalEntry(
                    documentRef = "COL-POS-${pos.id}-${targetOriginKey}",
                    idempotencyKey = idempotencyKey,
                    entryDate = date,
                    descriptionAr = "تحصيل من نقطة البيع ${pos.nameAr} — $periodTagAr (بدون إيراد مكرر)",
                    sourceModule = if (isPriorDebt) "PRIOR_DEBT_COLLECTION" else "POS_COLLECTION",
                    lines = listOf(
                        JournalLineDraft(toAccountCode, debitYerMinor = amountMinor, posId = posId, memoAr = "تحصيل نقدي/محفظة"),
                        JournalLineDraft(AccountCodes.POS_RECEIVABLES, creditYerMinor = amountMinor, posId = posId, memoAr = periodTagAr),
                    ),
                    originalAmountMinor = amountMinor,
                    notes = notes,
                    periodKeyOverride = activePeriodKey,
                    originPeriodKey = targetOriginKey,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data
                posDao.insertPosTransaction(
                    PosTransactionEntity(
                        posId = posId,
                        type = "COLLECTION",
                        collectedAmountMinor = amountMinor,
                        date = date,
                        journalEntryId = entryId,
                        notes = if (notes.isBlank()) periodTagAr else "$periodTagAr | $notes",
                        periodKey = activePeriodKey,
                        originPeriodKey = targetOriginKey,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل التحصيل.")
        }
    }

    /** Record accrued operating expense / supplier invoice (separate from payment!). */
    suspend fun recordAccruedExpense(
        vendorName: String,
        expenseAccountCode: String,
        liabilityAccountCode: String = AccountCodes.EXPENSE_ACCRUALS,
        descriptionAr: String,
        currency: String = "YER",
        originalAmountMinor: Long,
        exchangeRateStr: String = "1",
        date: String = todayIso(),
        dueDate: String? = null,
        accountingPeriod: String? = null,
        supplierId: Long? = null,
        evidenceNote: String = "",
        idempotencyKey: String = "exp-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (originalAmountMinor <= 0) return AccountingResult.Failure("مبلغ المصروف يجب أن يكون أكبر من صفر.")
        return try {
            val yerMinor = if (currency == "YER") originalAmountMinor else MoneyMath.convertToYerMinor(originalAmountMinor, exchangeRateStr)
            db.withTransaction {
                val postResult = postJournalEntry(
                    documentRef = "EXP-${System.currentTimeMillis()}",
                    idempotencyKey = idempotencyKey,
                    entryDate = date,
                    descriptionAr = descriptionAr,
                    sourceModule = "EXPENSE_ACCRUAL",
                    lines = listOf(
                        JournalLineDraft(expenseAccountCode, debitYerMinor = yerMinor, currency = currency, originalDebitMinor = originalAmountMinor, supplierId = supplierId, memoAr = descriptionAr),
                        JournalLineDraft(liabilityAccountCode, creditYerMinor = yerMinor, currency = currency, originalCreditMinor = originalAmountMinor, supplierId = supplierId, memoAr = "استحقاق: $vendorName"),
                    ),
                    currency = currency,
                    originalAmountMinor = originalAmountMinor,
                    exchangeRateStr = exchangeRateStr,
                    exchangeRateDate = date,
                    notes = evidenceNote,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data
                payableDao.insert(
                    PayableExpenseEntity(
                        vendorName = vendorName,
                        supplierId = supplierId,
                        expenseAccountCode = expenseAccountCode,
                        liabilityAccountCode = liabilityAccountCode,
                        descriptionAr = descriptionAr,
                        originalCurrency = currency,
                        originalAmountMinor = originalAmountMinor,
                        exchangeRateStr = exchangeRateStr,
                        yerAmountMinor = yerMinor,
                        dueDate = dueDate,
                        transactionDate = date,
                        accountingPeriod = accountingPeriod,
                        status = "UNPAID",
                        evidenceNote = evidenceNote,
                        journalEntryId = entryId,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل المصروف المستحق.")
        }
    }

    /** Pay previously recorded liability (reduces liability — DOES NOT create a second expense!). */
    suspend fun payLiability(
        payableId: Long,
        paymentYerMinor: Long,
        fromAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        evidenceNote: String = "",
        idempotencyKey: String = "pay-liab-$payableId-${UUID.randomUUID()}",
    ): AccountingResult<Long> {
        if (paymentYerMinor <= 0) return AccountingResult.Failure("مبلغ السداد يجب أن يكون أكبر من صفر.")
        return try {
            db.withTransaction {
                val payable = payableDao.getById(payableId)
                    ?: return@withTransaction AccountingResult.Failure("الالتزام غير موجود.")
                val remaining = payable.yerAmountMinor - payable.paidYerMinor
                if (remaining <= 0) return@withTransaction AccountingResult.Failure("هذا الالتزام مسدد بالكامل مسبقاً.")
                if (paymentYerMinor > remaining) {
                    return@withTransaction AccountingResult.Failure(
                        "مبلغ السداد يتجاوز الرصيد المتبقي (${MoneyMath.formatMoney(remaining)})."
                    )
                }

                val postResult = postJournalEntry(
                    documentRef = "PAY-${payable.id}",
                    idempotencyKey = idempotencyKey,
                    entryDate = date,
                    descriptionAr = "سداد التزام سابق: ${payable.descriptionAr} (بدون مصروف مكرر)",
                    sourceModule = "LIABILITY_PAYMENT",
                    lines = listOf(
                        JournalLineDraft(payable.liabilityAccountCode, debitYerMinor = paymentYerMinor, supplierId = payable.supplierId, memoAr = "تخفيض التزام"),
                        JournalLineDraft(fromAccountCode, creditYerMinor = paymentYerMinor, memoAr = "صرف لسداد ${payable.vendorName}"),
                    ),
                    originalAmountMinor = paymentYerMinor,
                    notes = evidenceNote,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data

                val newPaid = payable.paidYerMinor + paymentYerMinor
                val newStatus = if (newPaid >= payable.yerAmountMinor) "PAID" else "PARTIAL"
                payableDao.update(
                    payable.copy(
                        paidYerMinor = newPaid,
                        status = newStatus,
                        evidenceNote = if (evidenceNote.isNotBlank()) "${payable.evidenceNote} | $evidenceNote".trim() else payable.evidenceNote,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر سداد الالتزام.")
        }
    }

    /** Record fixed asset purchase/registration (NOT an operating expense!). */
    suspend fun recordFixedAsset(
        assetCode: String,
        nameAr: String,
        category: String,
        purchaseCostMinor: Long?, // null = valuation unknown
        paymentAccountCode: String?, // null = payable/pending
        location: String = "",
        condition: String = "جيد",
        usefulLifeMonths: Int? = null,
        date: String? = null,
        notes: String = "",
    ): AccountingResult<Long> {
        return try {
            db.withTransaction {
                var entryId: Long? = null
                if (purchaseCostMinor != null && purchaseCostMinor > 0 && paymentAccountCode != null) {
                    val postResult = postJournalEntry(
                        documentRef = "FA-$assetCode",
                        idempotencyKey = "fa-$assetCode-${UUID.randomUUID()}",
                        entryDate = date ?: todayIso(),
                        descriptionAr = "شراء أصل ثابت: $nameAr (ليس مصروفاً تشغيلياً)",
                        sourceModule = "FIXED_ASSET",
                        lines = listOf(
                            JournalLineDraft(AccountCodes.FIXED_ASSETS, debitYerMinor = purchaseCostMinor, memoAr = "إضافة أصل $assetCode"),
                            JournalLineDraft(paymentAccountCode, creditYerMinor = purchaseCostMinor, memoAr = "تمويل شراء الأصل"),
                        ),
                        notes = notes,
                    )
                    if (postResult is AccountingResult.Failure) return@withTransaction postResult
                    entryId = (postResult as AccountingResult.Success).data
                }
                val assetId = fixedAssetDao.insert(
                    FixedAssetEntity(
                        assetCode = assetCode,
                        nameAr = nameAr,
                        category = category,
                        purchaseDate = date,
                        purchaseCostMinor = purchaseCostMinor,
                        costConfirmed = purchaseCostMinor != null && purchaseCostMinor > 0,
                        location = location,
                        condition = condition,
                        usefulLifeMonths = usefulLifeMonths,
                        notes = notes,
                        journalEntryId = entryId,
                    )
                )
                AccountingResult.Success(assetId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل الأصل الثابت.")
        }
    }

    /** Confirm actual debit & fees for Starlink / Partner-paid expense (and optionally approve for settlement). */
    suspend fun confirmPartnerExpenseDetails(
        partnerTxId: Long,
        actualCardDebitMinor: Long,
        feesMinor: Long,
        approveForSettlement: Boolean,
        evidenceNote: String = "",
    ): AccountingResult<Unit> {
        if (actualCardDebitMinor <= 0) return AccountingResult.Failure("قيمة الخصم الفعلي يجب أن تكون أكبر من صفر.")
        if (feesMinor < 0) return AccountingResult.Failure("الرسوم لا يمكن أن تكون سالبة.")
        return try {
            db.withTransaction {
                val tx = partnerDao.getTransactionById(partnerTxId)
                    ?: return@withTransaction AccountingResult.Failure("العملية غير موجودة.")
                val totalConfirmed = actualCardDebitMinor + feesMinor
                val diff = totalConfirmed - tx.yerEquivalentMinor

                if (diff != 0L) {
                    val lines = if (diff > 0) {
                        listOf(
                            JournalLineDraft(AccountCodes.EXP_FX_FEES, debitYerMinor = diff, partnerId = tx.partnerId, memoAr = "فروق صرف / رسوم بطاقة مؤكدة"),
                            JournalLineDraft(AccountCodes.PARTNER_PENDING_SETTLEMENT, creditYerMinor = diff, partnerId = tx.partnerId, memoAr = "تعديل التزام تسوية الشريك"),
                        )
                    } else {
                        val absDiff = -diff
                        listOf(
                            JournalLineDraft(AccountCodes.PARTNER_PENDING_SETTLEMENT, debitYerMinor = absDiff, partnerId = tx.partnerId, memoAr = "تخفيض فرق سعر صرف فعلي"),
                            JournalLineDraft(AccountCodes.EXP_FX_FEES, creditYerMinor = absDiff, partnerId = tx.partnerId, memoAr = "عكس فرق سعر صرف مرجعي"),
                        )
                    }
                    val adjResult = postJournalEntry(
                        documentRef = "ADJ-PTX-${tx.id}",
                        idempotencyKey = "ptx-confirm-${tx.id}-$totalConfirmed",
                        entryDate = todayIso(),
                        descriptionAr = "تسوية فرق الخصم الفعلي ورسوم البطاقة لعملية ${tx.descriptionAr}",
                        sourceModule = "PARTNER_FX_ADJUST",
                        lines = lines,
                    )
                    if (adjResult is AccountingResult.Failure) return@withTransaction adjResult
                }

                if (approveForSettlement && tx.settlementStatus == "PENDING_APPROVAL") {
                    val moveResult = postJournalEntry(
                        documentRef = "APP-PTX-${tx.id}",
                        idempotencyKey = "ptx-approve-${tx.id}",
                        entryDate = todayIso(),
                        descriptionAr = "اعتماد تسوية مصروف مدفوع من الشريك: ${tx.descriptionAr}",
                        sourceModule = "PARTNER_APPROVAL",
                        lines = listOf(
                            JournalLineDraft(AccountCodes.PARTNER_PENDING_SETTLEMENT, debitYerMinor = totalConfirmed, partnerId = tx.partnerId, memoAr = "نقل من معلق إلى معتمد"),
                            JournalLineDraft(AccountCodes.PARTNER_SETTLEMENT_LIABILITY, creditYerMinor = totalConfirmed, partnerId = tx.partnerId, memoAr = "استحقاق تسوية شريك معتمد"),
                        ),
                    )
                    if (moveResult is AccountingResult.Failure) return@withTransaction moveResult
                }

                partnerDao.updateTransaction(
                    tx.copy(
                        actualCardDebitMinor = actualCardDebitMinor,
                        feesMinor = feesMinor,
                        yerEquivalentMinor = totalConfirmed,
                        isAmountConfirmed = true,
                        settlementStatus = if (approveForSettlement) "APPROVED" else tx.settlementStatus,
                        evidenceNote = evidenceNote.ifBlank { tx.evidenceNote },
                    )
                )
                AccountingResult.Success(Unit)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تحديث تأكيد عملية الشريك.")
        }
    }

    /** Reimburse partner for an approved expense — NEVER records the expense twice! */
    suspend fun reimbursePartnerExpense(
        partnerTxId: Long,
        fromAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        evidenceNote: String = "",
    ): AccountingResult<Long> {
        return try {
            db.withTransaction {
                val tx = partnerDao.getTransactionById(partnerTxId)
                    ?: return@withTransaction AccountingResult.Failure("العملية غير موجودة.")
                if (tx.settlementStatus == "SETTLED") {
                    return@withTransaction AccountingResult.Failure("تم تعويض الشريك عن هذه العملية مسبقاً.")
                }
                val liabilityAccount = if (tx.settlementStatus == "APPROVED") {
                    AccountCodes.PARTNER_SETTLEMENT_LIABILITY
                } else {
                    return@withTransaction AccountingResult.Failure("يجب اعتماد العملية وتأكيد مبلغ الخصم الفعلي أولاً قبل التعويض.")
                }
                val postResult = postJournalEntry(
                    documentRef = "REIMB-PTX-${tx.id}",
                    idempotencyKey = "ptx-reimb-${tx.id}",
                    entryDate = date,
                    descriptionAr = "تعويض الشريك عن ${tx.descriptionAr} (بدون تكرار المصروف)",
                    sourceModule = "PARTNER_REIMBURSEMENT",
                    lines = listOf(
                        JournalLineDraft(liabilityAccount, debitYerMinor = tx.yerEquivalentMinor, partnerId = tx.partnerId, memoAr = "إغلاق التزام الشريك"),
                        JournalLineDraft(fromAccountCode, creditYerMinor = tx.yerEquivalentMinor, memoAr = "صرف تعويض للشريك"),
                    ),
                    originalAmountMinor = tx.yerEquivalentMinor,
                    notes = evidenceNote,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data
                partnerDao.updateTransaction(tx.copy(settlementStatus = "SETTLED"))
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل تعويض الشريك.")
        }
    }

    /** Record partner Capital Contribution (Equity, NOT Revenue!). */
    suspend fun recordPartnerCapital(
        partnerId: Long,
        amountMinor: Long,
        toAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        notes: String = "",
    ): AccountingResult<Long> {
        if (amountMinor <= 0) return AccountingResult.Failure("مبلغ رأس المال يجب أن يكون أكبر من صفر.")
        return try {
            db.withTransaction {
                val partner = partnerDao.getPartnerById(partnerId)
                    ?: return@withTransaction AccountingResult.Failure("الشريك غير موجود.")
                val postResult = postJournalEntry(
                    documentRef = "CAP-P$partnerId",
                    idempotencyKey = "cap-$partnerId-${UUID.randomUUID()}",
                    entryDate = date,
                    descriptionAr = "مساهمة رأس مال معتمدة من ${partner.nameAr} (حقوق ملكية — ليس إيراداً)",
                    sourceModule = "PARTNER_CAPITAL",
                    lines = listOf(
                        JournalLineDraft(toAccountCode, debitYerMinor = amountMinor, partnerId = partnerId, memoAr = "توريد رأس مال"),
                        JournalLineDraft(partner.capitalAccountCode, creditYerMinor = amountMinor, partnerId = partnerId, memoAr = "رأس مال ${partner.nameAr}"),
                    ),
                    originalAmountMinor = amountMinor,
                    notes = notes,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data
                partnerDao.updatePartner(partner.copy(capitalConfirmed = true, capitalNote = "مساهمة رأسمالية مؤكدة"))
                partnerDao.insertTransaction(
                    PartnerTransactionEntity(
                        partnerId = partnerId,
                        type = "CAPITAL",
                        descriptionAr = "مساهمة رأسمالية معتمدة",
                        originalAmountMinor = amountMinor,
                        yerEquivalentMinor = amountMinor,
                        settlementStatus = "SETTLED",
                        date = date,
                        journalEntryId = entryId,
                        evidenceNote = notes,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل مساهمة رأس المال.")
        }
    }

    /** Record partner personal withdrawal (Equity Drawings, NOT Operating Expense!). */
    suspend fun recordPartnerWithdrawal(
        partnerId: Long,
        amountMinor: Long,
        fromAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        notes: String = "",
    ): AccountingResult<Long> {
        if (amountMinor <= 0) return AccountingResult.Failure("مبلغ السحب الشخصي يجب أن يكون أكبر من صفر.")
        return try {
            db.withTransaction {
                val partner = partnerDao.getPartnerById(partnerId)
                    ?: return@withTransaction AccountingResult.Failure("الشريك غير موجود.")
                val postResult = postJournalEntry(
                    documentRef = "WDR-P$partnerId",
                    idempotencyKey = "wdr-$partnerId-${UUID.randomUUID()}",
                    entryDate = date,
                    descriptionAr = "مسحوبات شخصية — ${partner.nameAr} (ليست مصروفاً تشغيلياً)",
                    sourceModule = "WITHDRAWAL",
                    lines = listOf(
                        JournalLineDraft(partner.drawingsAccountCode, debitYerMinor = amountMinor, partnerId = partnerId, memoAr = "مسحوبات شخصية"),
                        JournalLineDraft(fromAccountCode, creditYerMinor = amountMinor, memoAr = "صرف مسحوبات"),
                    ),
                    originalAmountMinor = amountMinor,
                    notes = notes,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data
                partnerDao.insertTransaction(
                    PartnerTransactionEntity(
                        partnerId = partnerId,
                        type = "WITHDRAWAL",
                        descriptionAr = "مسحوبات شخصية",
                        originalAmountMinor = amountMinor,
                        yerEquivalentMinor = amountMinor,
                        settlementStatus = "SETTLED",
                        date = date,
                        journalEntryId = entryId,
                        evidenceNote = notes,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل المسحوبات.")
        }
    }

    /** Record loan receipt (Liability, NOT Revenue!). */
    suspend fun recordLoanReceipt(
        lenderName: String,
        isPartnerLoan: Boolean,
        partnerId: Long?,
        currency: String,
        principalOriginalMinor: Long,
        exchangeRateStr: String,
        toAccountCode: String = AccountCodes.CASH_MAIN,
        date: String = todayIso(),
        dueDate: String? = null,
        notes: String = "",
    ): AccountingResult<Long> {
        if (principalOriginalMinor <= 0) return AccountingResult.Failure("مبلغ القرض يجب أن يكون أكبر من صفر.")
        return try {
            val yerMinor = if (currency == "YER") principalOriginalMinor else MoneyMath.convertToYerMinor(principalOriginalMinor, exchangeRateStr)
            db.withTransaction {
                val postResult = postJournalEntry(
                    documentRef = "LOAN-${System.currentTimeMillis()}",
                    idempotencyKey = "loan-${UUID.randomUUID()}",
                    entryDate = date,
                    descriptionAr = "استلام قرض من $lenderName (التزام — ليس إيراداً)",
                    sourceModule = "LOAN",
                    lines = listOf(
                        JournalLineDraft(toAccountCode, debitYerMinor = yerMinor, currency = currency, originalDebitMinor = principalOriginalMinor, partnerId = partnerId, memoAr = "استلام قيمة القرض"),
                        JournalLineDraft(AccountCodes.LOANS_PAYABLE, creditYerMinor = yerMinor, currency = currency, originalCreditMinor = principalOriginalMinor, partnerId = partnerId, memoAr = "التزام قرض: $lenderName"),
                    ),
                    currency = currency,
                    originalAmountMinor = principalOriginalMinor,
                    exchangeRateStr = exchangeRateStr,
                    notes = notes,
                )
                if (postResult is AccountingResult.Failure) return@withTransaction postResult
                val entryId = (postResult as AccountingResult.Success).data
                financeOpsDao.insertLoan(
                    LoanEntity(
                        lenderName = lenderName,
                        isPartnerLoan = isPartnerLoan,
                        partnerId = partnerId,
                        currency = currency,
                        principalOriginalMinor = principalOriginalMinor,
                        exchangeRateStr = exchangeRateStr,
                        yerEquivalentMinor = yerMinor,
                        startDate = date,
                        dueDate = dueDate,
                        notes = notes,
                        journalEntryId = entryId,
                    )
                )
                AccountingResult.Success(entryId)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر تسجيل القرض.")
        }
    }

    /** Record cash/inventory reconciliation entry. */
    suspend fun recordReconciliation(
        kind: String,
        targetId: String,
        targetName: String,
        expectedMinorOrQty: Long,
        actualMinorOrQty: Long,
        notes: String,
        date: String = todayIso(),
    ): AccountingResult<Long> {
        val diff = actualMinorOrQty - expectedMinorOrQty
        val status = if (diff == 0L) "MATCHED" else "DISCREPANCY"
        return try {
            val id = financeOpsDao.insertReconciliation(
                ReconciliationEntity(
                    kind = kind,
                    targetId = targetId,
                    targetName = targetName,
                    expectedMinorOrQty = expectedMinorOrQty,
                    actualMinorOrQty = actualMinorOrQty,
                    differenceMinorOrQty = diff,
                    status = status,
                    notes = notes,
                    date = date,
                )
            )
            financeOpsDao.insertAuditLog(
                AuditLogEntity(
                    action = "RECONCILIATION",
                    module = kind,
                    entityId = targetId,
                    summaryAr = "مطابقة $targetName — ${if (diff == 0L) "مطابق" else "يوجد فرق: $diff"}",
                    details = notes,
                )
            )
            AccountingResult.Success(id)
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر حفظ سجل المطابقة.")
        }
    }

    // -------------------------------------------------------------------------
    // FINANCIAL STATEMENTS & DIAGNOSTICS (Always derived straight from ledger!)
    // -------------------------------------------------------------------------

    suspend fun computeDashboardSnapshot(): AccountingDashboardSnapshot {
        val accounts = accountDao.getAll()
        val balancesMap = journalDao.getAccountBalances().associateBy { it.accountCode }
        val entries = journalDao.getAllEntries()
        val batches = inventoryDao.getBatches()
        val payables = payableDao.getAll()
        val partnerTxs = partnerDao.getTransactions()
        val recs = financeOpsDao.getReconciliations()
        val reservePct = financeOpsDao.getSetting(SETTING_RESERVE_PERCENT)?.value?.toIntOrNull() ?: 10

        val summaries = accounts.map { acc ->
            val row = balancesMap[acc.code]
            val dr = row?.totalDebit ?: 0L
            val cr = row?.totalCredit ?: 0L
            val net = if (acc.normalBalance == NormalBalance.DEBIT) dr - cr else cr - dr
            AccountSummary(acc, dr, cr, net)
        }
        val summaryByCode = summaries.associateBy { it.account.code }

        // 1. Trial Balance
        val tbRows = summaries.filter { it.totalDebitMinor != 0L || it.totalCreditMinor != 0L || it.account.isUnknownOpening }
            .map { s ->
                val isDebit = s.account.normalBalance == NormalBalance.DEBIT
                val drBal = when {
                    isDebit && s.balanceMinor >= 0 -> s.balanceMinor
                    !isDebit && s.balanceMinor < 0 -> -s.balanceMinor
                    else -> 0L
                }
                val crBal = when {
                    !isDebit && s.balanceMinor >= 0 -> s.balanceMinor
                    isDebit && s.balanceMinor < 0 -> -s.balanceMinor
                    else -> 0L
                }
                TrialBalanceRow(s.account.code, s.account.nameAr, s.account.type, drBal, crBal, s.account.isUnknownOpening)
            }
        val totalDr = tbRows.sumOf { it.debitBalanceMinor }
        val totalCr = tbRows.sumOf { it.creditBalanceMinor }
        val trialBalance = TrialBalanceReport(
            rows = tbRows,
            totalDebitsMinor = totalDr,
            totalCreditsMinor = totalCr,
            isBalanced = totalDr == totalCr,
            differenceMinor = totalDr - totalCr,
        )

        // 2. Income Statement
        val directSales = summaryByCode[AccountCodes.REV_DIRECT_SALES]?.balanceMinor ?: 0L
        val wholesaleSales = summaryByCode[AccountCodes.REV_WHOLESALE_SALES]?.balanceMinor ?: 0L
        val otherRev = summaryByCode[AccountCodes.REV_OTHER]?.balanceMinor ?: 0L
        val totalRev = directSales + wholesaleSales + otherRev
        val cogs = summaryByCode[AccountCodes.EXP_COGS_CARDS]?.balanceMinor ?: 0L
        val grossProfit = totalRev - cogs
        val opExItems = summaries.filter { it.account.type == AccountType.EXPENSE && it.account.code != AccountCodes.EXP_COGS_CARDS && it.balanceMinor != 0L }
        val totalOpEx = opExItems.sumOf { it.balanceMinor }
        val netProfit = grossProfit - totalOpEx
        val hasUnconfirmedCosts = batches.any { !it.costConfirmed }
        val incomeStatement = IncomeStatementReport(
            directSalesMinor = directSales,
            wholesaleSalesMinor = wholesaleSales,
            otherRevenueMinor = otherRev,
            totalRevenueMinor = totalRev,
            cogsMinor = cogs,
            grossProfitMinor = grossProfit,
            expenseItems = opExItems,
            totalOperatingExpensesMinor = totalOpEx,
            netProfitMinor = netProfit,
            hasUnconfirmedInventoryCosts = hasUnconfirmedCosts,
        )

        // 3. Balance Sheet
        val assets = summaries.filter { it.account.type == AccountType.ASSET && (it.balanceMinor != 0L || it.account.isUnknownOpening) }
        val liabilities = summaries.filter { it.account.type == AccountType.LIABILITY && (it.balanceMinor != 0L || it.account.isUnknownOpening) }
        val equity = summaries.filter { it.account.type == AccountType.EQUITY && (it.balanceMinor != 0L || it.account.isUnknownOpening) }

        val totalAssets = summaries.filter { it.account.type == AccountType.ASSET }.sumOf { it.balanceMinor }
        val totalLiabilities = summaries.filter { it.account.type == AccountType.LIABILITY }.sumOf { it.balanceMinor }
        // Drawings reduce equity (normalBalance = DEBIT), so subtract them from equity total
        val totalEquityBase = summaries.filter { it.account.type == AccountType.EQUITY }.sumOf {
            if (it.account.normalBalance == NormalBalance.CREDIT) it.balanceMinor else -it.balanceMinor
        }
        val totalEquityWithProfit = totalEquityBase + netProfit
        val unknownCount = accounts.count { it.isUnknownOpening }
        val balanceSheet = BalanceSheetReport(
            assets = assets,
            liabilities = liabilities,
            equity = equity,
            currentPeriodNetProfitMinor = netProfit,
            totalAssetsMinor = totalAssets,
            totalLiabilitiesMinor = totalLiabilities,
            totalEquityIncludingProfitMinor = totalEquityWithProfit,
            isEquationBalanced = totalAssets == (totalLiabilities + totalEquityWithProfit),
            equationDifferenceMinor = totalAssets - (totalLiabilities + totalEquityWithProfit),
            hasUnknownOpeningBalances = unknownCount > 0,
        )

        // 4. Cash Flow (movements on cash/wallet/bank accounts)
        val cashCodes = accounts.filter { it.isCashAccount }.map { it.code }.toSet()
        val cashIn = cashCodes.sumOf { balancesMap[it]?.totalDebit ?: 0L }
        val cashOut = cashCodes.sumOf { balancesMap[it]?.totalCredit ?: 0L }
        val cashFlow = CashFlowReport(
            cashInflowsMinor = cashIn,
            cashOutflowsMinor = cashOut,
            netCashMovementMinor = cashIn - cashOut,
            hasUnconfirmedCashOpening = accounts.any { it.isCashAccount && it.isUnknownOpening },
        )

        // 5. Profit Distribution Readiness
        val blockingReasons = mutableListOf<String>()
        if (unknownCount > 0) blockingReasons.add("توجد $unknownCount حسابات بأرصدة افتتاحية غير مؤكدة.")
        if (hasUnconfirmedCosts) blockingReasons.add("توجد دفعات مخزون بتكلفة شراء غير مؤكدة.")
        val pendingPartnerCount = partnerTxs.count { it.settlementStatus == "PENDING_APPROVAL" }
        if (pendingPartnerCount > 0) blockingReasons.add("توجد $pendingPartnerCount تسويات شركاء معلقة (مثل اشتراك ستارلينك).")
        if (recs.any { it.status == "DISCREPANCY" }) blockingReasons.add("توجد فروقات مطابقة نقدية/مخزنية غير محلولة.")
        if (!balanceSheet.isEquationBalanced) blockingReasons.add("المعادلة المحاسبية غير متوازنة.")
        if (netProfit <= 0) blockingReasons.add("صافي الربح المحاسبي غير موجب (${MoneyMath.formatMoney(netProfit)}).")

        val reserves = if (netProfit > 0) MoneyMath.percentageOf(netProfit, reservePct) else 0L
        val distributable = if (netProfit > 0) (netProfit - reserves).coerceAtLeast(0L) else 0L
        val p1Share = distributable / 2L
        val p2Share = distributable - p1Share
        val distribution = ProfitDistributionReport(
            grossSalesMinor = totalRev,
            recognizedRevenueMinor = totalRev,
            cogsMinor = cogs,
            grossProfitMinor = grossProfit,
            operatingExpensesMinor = totalOpEx,
            netAccountingProfitMinor = netProfit,
            requiredReservesMinor = reserves,
            proposedDistributableMinor = distributable,
            partner1ShareMinor = p1Share,
            partner2ShareMinor = p2Share,
            isDistributionAllowed = blockingReasons.isEmpty(),
            blockingReasonsAr = blockingReasons,
        )

        // 6. Key metrics
        val unpaidLiabilities = payables.filter { it.status != "PAID" }.sumOf { it.yerAmountMinor - it.paidYerMinor }
        val starlinkTx = partnerTxs.firstOrNull { it.settlementStatus == "PENDING_APPROVAL" && it.currency == "USD" }
        val posReceivable = summaryByCode[AccountCodes.POS_RECEIVABLES]?.balanceMinor ?: 0L
        val totalCash = summaries.filter { it.account.isCashAccount }.sumOf { it.balanceMinor }

        // 7. Alerts & Diagnostics
        val alerts = mutableListOf<ErpAlert>()
        if (unpaidLiabilities > 0) {
            alerts.add(
                ErpAlert(
                    id = "unpaid_liabilities",
                    severity = AlertSeverity.WARNING,
                    titleAr = "التزامات مستحقة غير مدفوعة",
                    descriptionAr = "يوجد ${MoneyMath.formatMoney(unpaidLiabilities)} التزامات مسجلة (الإيجار والكهرباء وغيرها) بانتظار السداد.",
                    moduleRoute = "payables",
                )
            )
        }
        if (starlinkTx != null) {
            alerts.add(
                ErpAlert(
                    id = "starlink_pending",
                    severity = AlertSeverity.WARNING,
                    titleAr = "تسوية ستارلينك بانتظار التأكيد والاعتماد",
                    descriptionAr = "مبلغ مرجعي ${MoneyMath.formatMoney(starlinkTx.yerEquivalentMinor)} (${MoneyMath.formatMoney(starlinkTx.originalAmountMinor, starlinkTx.currency)}) — الخصم الفعلي والرسوم غير مؤكدين.",
                    moduleRoute = "partners",
                )
            )
        }
        if (unknownCount > 0) {
            alerts.add(
                ErpAlert(
                    id = "unknown_openings",
                    severity = AlertSeverity.INFO,
                    titleAr = "أرصدة افتتاحية غير مؤكدة ($unknownCount حسابات)",
                    descriptionAr = "لم يتم تحويل أي رصيد مجهول إلى صفر تلقائياً. استخدم معالج الإعداد الأولي لتأكيد الأرصدة الفعلية.",
                    moduleRoute = "setup",
                )
            )
        }
        if (!trialBalance.isBalanced) {
            alerts.add(
                ErpAlert(
                    id = "unbalanced_tb",
                    severity = AlertSeverity.CRITICAL,
                    titleAr = "تحذير حرج: ميزان المراجعة غير متوازن",
                    descriptionAr = "الفرق: ${MoneyMath.formatMoney(kotlin.math.abs(trialBalance.differenceMinor))}",
                    moduleRoute = "ledger",
                )
            )
        }
        summaries.filter { it.account.isCashAccount && it.balanceMinor < 0 }.forEach { neg ->
            alerts.add(
                ErpAlert(
                    id = "neg_cash_${neg.account.code}",
                    severity = AlertSeverity.CRITICAL,
                    titleAr = "رصيد سالب في ${neg.account.nameAr}",
                    descriptionAr = "الرصيد الحالي ${MoneyMath.formatMoney(neg.balanceMinor)} — يرجى التحقق من الرصيد الافتتاحي أو الحركات.",
                    moduleRoute = "cash",
                )
            )
        }

        val totalDebitsCheck = journalDao.totalDebits()
        val totalCreditsCheck = journalDao.totalCredits()
        val diagnostics = listOf(
            DiagnosticCheck(
                "eq_tb",
                "توازن ميزان المراجعة (المدين = الدائن)",
                totalDebitsCheck == totalCreditsCheck,
                "إجمالي المدين ${MoneyMath.formatMoney(totalDebitsCheck)} | إجمالي الدائن ${MoneyMath.formatMoney(totalCreditsCheck)}",
            ),
            DiagnosticCheck(
                "eq_bs",
                "المعادلة المحاسبية (الأصول = الالتزامات + حقوق الملكية)",
                balanceSheet.isEquationBalanced,
                "الأصول ${MoneyMath.formatMoney(totalAssets)} | الالتزامات + الملكية ${MoneyMath.formatMoney(totalLiabilities + totalEquityWithProfit)}",
            ),
            DiagnosticCheck(
                "inv_neg",
                "حماية المخزون من القيم السالبة",
                batches.none { it.remainingQty < 0 || it.consignedQty < 0 },
                if (batches.isEmpty()) "لا توجد دفعات مسجلة بعد (غير مؤكد)" else "تم فحص ${batches.size} دفعات — لا توجد قيم سالبة",
            ),
            DiagnosticCheck(
                "offline_db",
                "قاعدة البيانات المحلية (Room SQLite)",
                true,
                "وضع العمل دون إنترنت نشط — ${entries.size} قيد محاسبي محفوظ محلياً.",
            ),
            DiagnosticCheck(
                "pending_partner",
                "تسويات الشركاء المعلقة",
                pendingPartnerCount == 0,
                if (pendingPartnerCount == 0) "لا توجد عمليات معلقة" else "$pendingPartnerCount عملية بانتظار اعتماد التسوية وتأكيد الخصم الفعلي",
            ),
        )

        return AccountingDashboardSnapshot(
            trialBalance = trialBalance,
            incomeStatement = incomeStatement,
            balanceSheet = balanceSheet,
            cashFlow = cashFlow,
            distribution = distribution,
            accountSummaries = summaries,
            alerts = alerts,
            diagnostics = diagnostics,
            knownUnpaidLiabilitiesMinor = unpaidLiabilities,
            starlinkPendingYerMinor = starlinkTx?.yerEquivalentMinor ?: 0L,
            starlinkPendingUsdMinor = starlinkTx?.originalAmountMinor ?: 0L,
            unconfirmedAccountsCount = unknownCount,
            postedEntriesCount = entries.count { it.status == EntryStatus.POSTED },
            pendingApprovalCount = entries.count { it.status == EntryStatus.PENDING_APPROVAL },
            warehouseCardsQty = batches.sumOf { it.remainingQty },
            consignedCardsQty = batches.sumOf { it.consignedQty },
            soldCardsQty = batches.sumOf { it.soldRetailQty + it.soldWholesaleQty },
            posOutstandingMinor = posReceivable,
            totalCashAccountsMinor = totalCash,
        )
    }

    suspend fun getGeneralLedger(accountCode: String): List<GeneralLedgerRow> {
        val account = accountDao.getByCode(accountCode) ?: return emptyList()
        val lines = journalDao.getLinesForAccount(accountCode)
        val entriesMap = journalDao.getAllEntries().associateBy { it.id }
        var running = 0L
        return lines.mapNotNull { line ->
            val entry = entriesMap[line.entryId] ?: return@mapNotNull null
            if (entry.status == EntryStatus.REVERSED && entry.reversalOfEntryId == null) {
                // Keep visible in ledger with REVERSED badge so audit trail is transparent
            }
            val delta = if (account.normalBalance == NormalBalance.DEBIT) {
                line.debitYerMinor - line.creditYerMinor
            } else {
                line.creditYerMinor - line.debitYerMinor
            }
            running += delta
            GeneralLedgerRow(
                entryId = entry.id,
                entryNumber = entry.entryNumber,
                entryDate = entry.entryDate,
                descriptionAr = entry.descriptionAr,
                sourceModule = entry.sourceModule,
                debitMinor = line.debitYerMinor,
                creditMinor = line.creditYerMinor,
                runningBalanceMinor = running,
                status = entry.status,
            )
        }
    }

    suspend fun computePosStatements(): List<PosStatementSummary> {
        val locations = posDao.getPosLocations()
        val allTx = posDao.getAllTransactions().groupBy { it.posId }
        return locations.map { pos ->
            val txs = allTx[pos.id].orEmpty()
            val delivered = txs.filter { it.type == "CONSIGNMENT_DELIVERY" }.sumOf { it.quantity }
            val confirmedSold = txs.filter { it.type == "CONSIGNMENT_SALE_CONFIRM" || it.type == "WHOLESALE_SALE" }.sumOf { it.quantity }
            val returned = txs.filter { it.type == "RETURN" }.sumOf { it.quantity }
            val damaged = txs.filter { it.type == "DAMAGE" }.sumOf { it.quantity }
            val salesVal = txs.sumOf { it.saleAmountMinor }
            val collected = txs.sumOf { it.collectedAmountMinor }
            PosStatementSummary(
                posId = pos.id,
                nameAr = pos.nameAr,
                model = pos.model,
                totalDeliveredQty = delivered,
                totalConfirmedSoldQty = confirmedSold,
                totalReturnedQty = returned,
                totalDamagedQty = damaged,
                remainingConsignedQty = (delivered - txs.filter { it.type == "CONSIGNMENT_SALE_CONFIRM" }.sumOf { it.quantity } - returned - damaged).coerceAtLeast(0),
                totalSalesValueMinor = salesVal,
                totalCollectedMinor = collected,
                outstandingBalanceMinor = (salesVal - collected).coerceAtLeast(0L),
            )
        }
    }

    /** Generates a concise, grounded Arabic ledger summary string for AI analysis. */
    suspend fun buildGroundedAiContext(): String {
        val snap = computeDashboardSnapshot()
        val payables = payableDao.getAll().filter { it.status != "PAID" }
        val partnerTxs = partnerDao.getTransactions()
        val sb = StringBuilder()
        sb.appendLine("بيانات النظام المحاسبي الفعلية لشبكة سبايدر نت (SPIDER NET) — تاريخ البدء: $ACCOUNTING_START_DATE")
        sb.appendLine("العملة الأساسية: YER | إجمالي الإيرادات: ${MoneyMath.formatMoney(snap.incomeStatement.totalRevenueMinor)}")
        sb.appendLine("تكلفة المبيعات: ${MoneyMath.formatMoney(snap.incomeStatement.cogsMinor)} | مجمل الربح: ${MoneyMath.formatMoney(snap.incomeStatement.grossProfitMinor)}")
        sb.appendLine("المصروفات التشغيلية: ${MoneyMath.formatMoney(snap.incomeStatement.totalOperatingExpensesMinor)} | صافي الربح المحاسبي: ${MoneyMath.formatMoney(snap.incomeStatement.netProfitMinor)}")
        sb.appendLine("إجمالي الأصول: ${MoneyMath.formatMoney(snap.balanceSheet.totalAssetsMinor)} | الالتزامات: ${MoneyMath.formatMoney(snap.balanceSheet.totalLiabilitiesMinor)} | حقوق الملكية مع صافي الربح: ${MoneyMath.formatMoney(snap.balanceSheet.totalEquityIncludingProfitMinor)}")
        sb.appendLine("حالة ميزان المراجعة: ${if (snap.trialBalance.isBalanced) "متوازن" else "غير متوازن"} (مدين: ${MoneyMath.formatMoney(snap.trialBalance.totalDebitsMinor)}, دائن: ${MoneyMath.formatMoney(snap.trialBalance.totalCreditsMinor)})")
        sb.appendLine("حسابات بأرصدة افتتاحية غير مؤكدة: ${snap.unconfirmedAccountsCount}")
        sb.appendLine("المخزون بالمستودع: ${snap.warehouseCardsQty} كرت | بالتصريف: ${snap.consignedCardsQty} كرت | مباع: ${snap.soldCardsQty} كرت")
        sb.appendLine("ذمم نقاط البيع: ${MoneyMath.formatMoney(snap.posOutstandingMinor)}")
        sb.appendLine("الالتزامات غير المدفوعة:")
        payables.forEach {
            sb.appendLine("  - ${it.descriptionAr}: ${MoneyMath.formatMoney(it.yerAmountMinor - it.paidYerMinor)} (الحالة: ${it.status}, الفترة: ${it.accountingPeriod ?: "غير معروفة"})")
        }
        sb.appendLine("معاملات الشركاء المعلقة:")
        partnerTxs.filter { it.settlementStatus == "PENDING_APPROVAL" }.forEach {
            sb.appendLine("  - ${it.descriptionAr}: ${MoneyMath.formatMoney(it.originalAmountMinor, it.currency)} بسعر مرجعي ${it.exchangeRateStr} = ${MoneyMath.formatMoney(it.yerEquivalentMinor)} (مبلغ الخصم الفعلي والرسوم: ${if (it.isAmountConfirmed) "مؤكد" else "غير مؤكد"})")
        }
        sb.appendLine("جاهزية توزيع الأرباح: ${if (snap.distribution.isDistributionAllowed) "مسموح" else "محظور"} | الأسباب: ${snap.distribution.blockingReasonsAr.joinToString("؛ ")}")
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // MONTHLY ACCOUNTING PERIODS (Close Month, Distribute Cash, Clean Next Month)
    // -------------------------------------------------------------------------

    /**
     * Closes the currently active accounting month, optionally distributes/withdraws cash 50/50
     * to Partner 1 and Partner 2, snapshots remaining inventory and unpaid POS debts as belonging
     * to the closed month, and opens a fresh clean next month!
     */
    suspend fun closeMonthAndOpenNext(
        cashWithdrawnToDistributeMinor: Long,
        fromAccountCode: String = AccountCodes.CASH_MAIN,
        notes: String = "",
    ): AccountingResult<String> {
        if (cashWithdrawnToDistributeMinor < 0) {
            return AccountingResult.Failure("المبلغ الموزع لا يمكن أن يكون سالباً.")
        }
        return try {
            db.withTransaction {
                val active = getActivePeriod()
                val p1Share = cashWithdrawnToDistributeMinor / 2L
                val p2Share = cashWithdrawnToDistributeMinor - p1Share

                if (cashWithdrawnToDistributeMinor > 0L) {
                    val distResult = postJournalEntry(
                        documentRef = "CLOSE-DIST-${active.periodKey}",
                        idempotencyKey = "close-dist-${active.periodKey}",
                        entryDate = todayIso(),
                        descriptionAr = "توزيع وسحب نقدية نهاية شهر ${active.titleAr} (50% / 50%) — إقفال شهري",
                        sourceModule = "MONTHLY_CLOSE_DIST",
                        lines = listOf(
                            JournalLineDraft(AccountCodes.PARTNER_1_DRAWINGS, debitYerMinor = p1Share, partnerId = 1L, memoAr = "حصة الشريك الأول (50%)"),
                            JournalLineDraft(AccountCodes.PARTNER_2_DRAWINGS, debitYerMinor = p2Share, partnerId = 2L, memoAr = "حصة الشريك الثاني (50%)"),
                            JournalLineDraft(fromAccountCode, creditYerMinor = cashWithdrawnToDistributeMinor, memoAr = "تصفير/سحب نقدية نهاية الشهر"),
                        ),
                        originalAmountMinor = cashWithdrawnToDistributeMinor,
                        notes = notes,
                        periodKeyOverride = active.periodKey,
                    )
                    if (distResult is AccountingResult.Failure) return@withTransaction distResult
                }

                // Snapshot remaining inventory & unpaid receivables tied to this closed period
                val monthBatches = inventoryDao.getBatches().filter { it.periodKey == active.periodKey }
                val closingInvQty = monthBatches.sumOf { it.remainingQty + it.consignedQty }
                val closingInvVal = monthBatches.sumOf { b ->
                    if (b.costConfirmed && b.unitCostMinor != null) {
                        MoneyMath.multiplyMinorByQty(b.unitCostMinor, b.remainingQty + b.consignedQty)
                    } else 0L
                }
                val posTxs = posDao.getAllTransactions()
                val monthSales = posTxs.filter { it.originPeriodKey == active.periodKey }.sumOf { it.saleAmountMinor }
                val monthCollected = posTxs.filter { it.originPeriodKey == active.periodKey }.sumOf { it.collectedAmountMinor }
                val closingRec = (monthSales - monthCollected).coerceAtLeast(0L)

                periodDao.update(
                    active.copy(
                        status = "CLOSED",
                        endDate = todayIso(),
                        cashWithdrawnOnCloseMinor = cashWithdrawnToDistributeMinor,
                        profitDistributedP1Minor = p1Share,
                        profitDistributedP2Minor = p2Share,
                        closingInventoryQty = closingInvQty,
                        closingInventoryValueMinor = closingInvVal,
                        closingReceivablesMinor = closingRec,
                        notes = notes.ifBlank { active.notes },
                        closedAt = System.currentTimeMillis(),
                    )
                )

                val nextKey = PeriodKeyHelper.nextPeriodKey(active.periodKey)
                val nextTitle = PeriodKeyHelper.titleArFor(nextKey)
                if (periodDao.getByKey(nextKey) == null) {
                    periodDao.insert(
                        AccountingPeriodEntity(
                            periodKey = nextKey,
                            titleAr = nextTitle,
                            startDate = PeriodKeyHelper.firstDayOf(nextKey),
                            status = "OPEN",
                            notes = "شهر جديد نظيف بعد إقفال ${active.titleAr}. تحصيل ديون الأشهر السابقة يُخصّص لشهرها الأصلي.",
                        )
                    )
                }

                financeOpsDao.insertAuditLog(
                    AuditLogEntity(
                        action = "MONTH_CLOSED",
                        module = "PERIODS",
                        entityId = active.periodKey,
                        summaryAr = "إقفال شهر ${active.titleAr} وفتح شهر جديد: $nextTitle",
                        details = "المسحوب والموزع للشركاء: ${MoneyMath.formatMoney(cashWithdrawnToDistributeMinor)} | ديون مرحّلة للشهر: ${MoneyMath.formatMoney(closingRec)} | مخزون متبقي: $closingInvQty كرت",
                    )
                )
                AccountingResult.Success(nextKey)
            }
        } catch (e: Exception) {
            AccountingResult.Failure(e.message ?: "تعذّر إقفال الشهر الحالي.")
        }
    }

    suspend fun computeAllPeriodSummaries(): List<PeriodFinancialSummary> {
        val periods = periodDao.getAll()
        val entriesById = journalDao.getAllEntries().associateBy { it.id }
        val lines = journalDao.getAllLines()
        val accountsByCode = accountDao.getAll().associateBy { it.code }
        val batches = inventoryDao.getBatches()
        val posTxs = posDao.getAllTransactions()

        return periods.map { period ->
            val pLines = lines.filter { line ->
                val e = entriesById[line.entryId] ?: return@filter false
                e.periodKey == period.periodKey && e.status in listOf(EntryStatus.POSTED, EntryStatus.PENDING_APPROVAL)
            }
            var rev = 0L
            var cogs = 0L
            var opEx = 0L
            for (l in pLines) {
                val acc = accountsByCode[l.accountCode] ?: continue
                when {
                    acc.type == AccountType.REVENUE -> rev += (l.creditYerMinor - l.debitYerMinor)
                    acc.code == AccountCodes.EXP_COGS_CARDS -> cogs += (l.debitYerMinor - l.creditYerMinor)
                    acc.type == AccountType.EXPENSE -> opEx += (l.debitYerMinor - l.creditYerMinor)
                }
            }
            val monthSales = posTxs.filter { it.originPeriodKey == period.periodKey }.sumOf { it.saleAmountMinor }
            val collectedSameMonth = posTxs.filter {
                it.type == "COLLECTION" && it.periodKey == period.periodKey && it.originPeriodKey == period.periodKey
            }.sumOf { it.collectedAmountMinor }
            val collectedFromPrior = posTxs.filter {
                it.type == "COLLECTION" && it.periodKey == period.periodKey && it.originPeriodKey != period.periodKey
            }.sumOf { it.collectedAmountMinor }
            val totalCollectedForOrigin = posTxs.filter {
                it.type == "COLLECTION" && it.originPeriodKey == period.periodKey
            }.sumOf { it.collectedAmountMinor }

            val pBatches = batches.filter { it.periodKey == period.periodKey }
            val recQty = pBatches.sumOf { it.receivedQty }
            val remQty = pBatches.sumOf { it.remainingQty }
            val consQty = pBatches.sumOf { it.consignedQty }
            val remVal = pBatches.sumOf { b ->
                if (b.costConfirmed && b.unitCostMinor != null) {
                    MoneyMath.multiplyMinorByQty(b.unitCostMinor, b.remainingQty + b.consignedQty)
                } else 0L
            }

            PeriodFinancialSummary(
                period = period,
                revenueMinor = rev,
                cogsMinor = cogs,
                operatingExpensesMinor = opEx,
                netProfitMinor = rev - cogs - opEx,
                monthPosSalesMinor = monthSales,
                monthCurrentDebtCollectedMinor = collectedSameMonth,
                priorMonthsDebtCollectedThisMonthMinor = collectedFromPrior,
                totalCollectedAgainstThisMonthDebtsMinor = totalCollectedForOrigin,
                remainingDebtsFromThisMonthMinor = (monthSales - totalCollectedForOrigin).coerceAtLeast(0L),
                monthBatchReceivedQty = recQty,
                monthBatchRemainingQty = remQty,
                monthBatchConsignedQty = consQty,
                monthBatchValueMinor = remVal,
            )
        }
    }

    /** Breaks down every POS's unpaid debts by ORIGIN month so prior-month debts can be settled cleanly! */
    suspend fun computePeriodDebtBuckets(): List<PeriodDebtBucket> {
        val activeKey = getActivePeriod().periodKey
        val locations = posDao.getPosLocations().associateBy { it.id }
        val posTxs = posDao.getAllTransactions()
        return posTxs
            .groupBy { it.posId to it.originPeriodKey }
            .mapNotNull { (key, list) ->
                val (posId, originKey) = key
                val pos = locations[posId] ?: return@mapNotNull null
                val sales = list.sumOf { it.saleAmountMinor }
                val collected = list.sumOf { it.collectedAmountMinor }
                val remaining = (sales - collected).coerceAtLeast(0L)
                if (sales == 0L && collected == 0L) return@mapNotNull null
                PeriodDebtBucket(
                    posId = posId,
                    posNameAr = pos.nameAr,
                    originPeriodKey = originKey,
                    originPeriodTitleAr = PeriodKeyHelper.titleArFor(originKey),
                    totalSalesMinor = sales,
                    totalCollectedMinor = collected,
                    remainingDebtMinor = remaining,
                    isPriorMonthDebt = originKey != activeKey,
                )
            }
            .sortedWith(compareBy<PeriodDebtBucket> { it.originPeriodKey }.thenBy { it.posNameAr })
    }
}
