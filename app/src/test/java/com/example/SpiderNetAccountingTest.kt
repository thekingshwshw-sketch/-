package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupManager
import com.example.data.local.*
import com.example.domain.accounting.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.room.Room

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpiderNetAccountingTest {

    private lateinit var context: Context
    private lateinit var db: SpiderNetDatabase
    private lateinit var engine: AccountingEngine

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SpiderNetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        engine = AccountingEngine(db)
        DatabaseSeeder.seedIfEmpty(db, engine)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun initial_seed_matches_verified_business_data_exactly() = runTest {
        val snap = engine.computeDashboardSnapshot()
        // Rent 25,000 + Electricity 20,000 = 45,000 YER unpaid
        assertEquals(45_000_00L, snap.knownUnpaidLiabilitiesMinor)
        // Starlink 52 USD @ 1,562 = 81,224 YER pending approval
        assertEquals(52_00L, snap.starlinkPendingUsdMinor)
        assertEquals(81_224_00L, snap.starlinkPendingYerMinor)
        // Unknown opening balances are NOT silently turned into zero
        assertTrue(snap.unconfirmedAccountsCount > 0)
        // Trial balance and balance sheet equations MUST hold
        assertTrue(snap.trialBalance.isBalanced)
        assertTrue(snap.balanceSheet.isEquationBalanced)
        // Distribution MUST be blocked until data is verified
        assertFalse(snap.distribution.isDistributionAllowed)
    }

    @Test
    fun self_test_runner_passes_all_10_checks() = runTest {
        val runner = SelfTestRunner(context)
        val results = runner.runAllChecks()
        assertEquals(10, results.size)
        val failures = results.filter { !it.passed }
        assertTrue("Failed checks: $failures", failures.isEmpty())
    }

    @Test
    fun starlink_confirm_and_reimburse_does_not_duplicate_expense() = runTest {
        val tx = db.partnerDao().getTransactions().first()
        val expBefore = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor

        // Confirm actual card debit 81,500 + 500 fees = 82,000 (diff = +776 FX/fees)
        val confirmRes = engine.confirmPartnerExpenseDetails(
            partnerTxId = tx.id,
            actualCardDebitMinor = 81_500_00L,
            feesMinor = 500_00L,
            approveForSettlement = true,
            evidenceNote = "كشف بطاقة فيزا الكريمي",
        )
        assertTrue(confirmRes is AccountingResult.Success)
        val expAfterConfirm = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor
        assertEquals(expBefore + 776_00L, expAfterConfirm)

        // Reimburse partner: expense MUST NOT increase again!
        val reimbRes = engine.reimbursePartnerExpense(tx.id, AccountCodes.CASH_MAIN)
        assertTrue(reimbRes is AccountingResult.Success)
        val expAfterReimb = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor
        assertEquals(expAfterConfirm, expAfterReimb)
        assertTrue(engine.computeDashboardSnapshot().balanceSheet.isEquationBalanced)
    }

    @Test
    fun reversal_entry_preserves_original_and_keeps_ledger_balanced() = runTest {
        val res = engine.recordInternalTransfer(AccountCodes.CASH_MAIN, AccountCodes.WALLET_MAIN, 10_000_00L)
        val entryId = (res as AccountingResult.Success).data
        val revRes = engine.reverseJournalEntry(entryId, "خطأ إدخال")
        assertTrue(revRes is AccountingResult.Success)

        val original = db.journalDao().getEntryById(entryId)
        assertNotNull(original)
        assertEquals(EntryStatus.REVERSED, original?.status)
        val snap = engine.computeDashboardSnapshot()
        assertTrue(snap.trialBalance.isBalanced)
        assertTrue(snap.balanceSheet.isEquationBalanced)
    }

    @Test
    fun fixed_asset_purchase_is_not_operating_expense() = runTest {
        val expBefore = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor
        val res = engine.recordFixedAsset(
            assetCode = "MTK-01",
            nameAr = "راوتر ميكروتيك RB4011",
            category = "MIKROTIK",
            purchaseCostMinor = 150_000_00L,
            paymentAccountCode = AccountCodes.CASH_MAIN,
        )
        assertTrue(res is AccountingResult.Success)
        val snap = engine.computeDashboardSnapshot()
        assertEquals(expBefore, snap.incomeStatement.totalOperatingExpensesMinor)
        assertTrue(snap.balanceSheet.isEquationBalanced)
    }

    @Test
    fun consignment_return_and_wholesale_cycle_reconcile() = runTest {
        val prodId = db.inventoryDao().insertProduct(CardProductEntity(nameAr = "باقة 1000", denominationMinor = 1000_00L))
        val batchRes = engine.recordInventoryPurchase(prodId, "B-WS-1", 20, 16_000_00L, AccountCodes.CASH_MAIN)
        val batchId = (batchRes as AccountingResult.Success).data
        val posId = db.posDao().insertPos(PosLocationEntity(nameAr = "بقالة الأمل", model = PosModel.CONSIGNMENT))

        // Deliver 10 on consignment -> zero revenue
        engine.recordConsignmentDelivery(posId, batchId, 10)
        assertEquals(0L, engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor)
        // Return 3 -> still zero revenue
        engine.recordConsignmentReturn(posId, batchId, 3)
        assertEquals(0L, engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor)
        // Confirm 5 sold at 5,000 -> revenue = 5,000, COGS = 4,000
        engine.confirmConsignmentSale(posId, batchId, 5, 5_000_00L)
        val snapAfterSale = engine.computeDashboardSnapshot()
        assertEquals(5_000_00L, snapAfterSale.incomeStatement.totalRevenueMinor)
        assertEquals(4_000_00L, snapAfterSale.incomeStatement.cogsMinor)
        // Collect 3,000 -> revenue stays 5,000, POS outstanding = 2,000
        engine.recordPosCollection(posId, 3_000_00L, AccountCodes.CASH_MAIN)
        val snapAfterCol = engine.computeDashboardSnapshot()
        assertEquals(5_000_00L, snapAfterCol.incomeStatement.totalRevenueMinor)
        assertEquals(2_000_00L, snapAfterCol.posOutstandingMinor)
        assertTrue(snapAfterCol.balanceSheet.isEquationBalanced)

        val stmt = engine.computePosStatements().first { it.posId == posId }
        assertEquals(2, stmt.remainingConsignedQty) // 10 - 3 - 5
        assertEquals(2_000_00L, stmt.outstandingBalanceMinor)
    }

    @Test
    fun backup_json_export_and_balance_validation_succeed() = runTest {
        val backupMgr = BackupManager(context, db)
        val json = backupMgr.exportBackupJson()
        val (valid, msg) = backupMgr.validateBackupJson(json)
        assertTrue("Expected valid backup: $msg", valid)
    }

    @Test
    fun monthly_close_and_prior_month_debt_collection_allocate_cleanly() = runTest {
        val prodId = db.inventoryDao().insertProduct(CardProductEntity(nameAr = "كرت 500", denominationMinor = 500_00L))
        val batchRes = engine.recordInventoryPurchase(prodId, "OCT-B1", 10, 4_000_00L, AccountCodes.CASH_MAIN)
        val batchId = (batchRes as AccountingResult.Success).data
        val posId = db.posDao().insertPos(PosLocationEntity(nameAr = "بقالة النور", model = PosModel.WHOLESALE))

        // Wholesale sale in October (2026-10) = 5,000 YER on credit
        engine.recordWholesaleSale(posId, batchId, 10, 5_000_00L)
        // Collect 2,000 in October
        engine.recordPosCollection(posId, 2_000_00L, AccountCodes.CASH_MAIN)

        // Close October with 2,000 cash withdrawn 50/50 for partners
        val closeRes = engine.closeMonthAndOpenNext(2_000_00L, AccountCodes.CASH_MAIN, "إقفال أكتوبر")
        assertTrue(closeRes is AccountingResult.Success)
        assertEquals("2026-11", (closeRes as AccountingResult.Success).data)
        assertEquals("2026-11", engine.getActivePeriod().periodKey)

        // In November, POS pays remaining 3,000 belonging to OCTOBER (2026-10)!
        val payPrior = engine.recordPosCollection(
            posId = posId,
            amountMinor = 3_000_00L,
            toAccountCode = AccountCodes.CASH_MAIN,
            originPeriodKey = "2026-10",
        )
        assertTrue(payPrior is AccountingResult.Success)

        val summaries = engine.computeAllPeriodSummaries().associateBy { it.period.periodKey }
        val oct = summaries["2026-10"]!!
        val nov = summaries["2026-11"]!!

        // October debt is now FULLY CLEARED (0 remaining)!
        assertEquals(5_000_00L, oct.monthPosSalesMinor)
        assertEquals(5_000_00L, oct.totalCollectedAgainstThisMonthDebtsMinor)
        assertEquals(0L, oct.remainingDebtsFromThisMonthMinor)
        assertEquals(1_000_00L, oct.period.profitDistributedP1Minor)
        assertEquals(1_000_00L, oct.period.profitDistributedP2Minor)

        // November stays CLEAN: 0 revenue, 3,000 clearly tracked as prior-month debt collection!
        assertEquals(0L, nov.revenueMinor)
        assertEquals(3_000_00L, nov.priorMonthsDebtCollectedThisMonthMinor)
        assertTrue(engine.computeDashboardSnapshot().balanceSheet.isEquationBalanced)
    }

    @Test
    fun invoice_templates_generate_valid_html_for_all_sizes() {
        val doc = com.example.domain.print.PrintableDocumentData(
            template = com.example.domain.print.DocumentTemplate.COLLECTION_RECEIPT,
            documentNumber = "RCP-202611-001",
            date = "2026-11-05",
            posNameAr = "بقالة النور",
            periodKey = "2026-11",
            periodTitleAr = "نوفمبر 2026",
            originPeriodKey = "2026-10",
            originPeriodTitleAr = "أكتوبر 2026",
            collectedAmountMinor = 3_000_00L,
            previousBalanceMinor = 3_000_00L,
            remainingBalanceMinor = 0L,
        )
        for (tpl in com.example.domain.print.DocumentTemplate.entries) {
            for (sz in com.example.domain.print.PaperSize.entries) {
                val html = com.example.domain.print.InvoiceHtmlGenerator.generateHtml(doc.copy(template = tpl), sz)
                assertTrue(html.contains(sz.cssPageSize))
                assertTrue(html.contains("بقالة النور"))
                if (tpl == com.example.domain.print.DocumentTemplate.COLLECTION_RECEIPT) {
                    assertTrue(html.contains("أكتوبر 2026"))
                }
            }
        }
    }
}
