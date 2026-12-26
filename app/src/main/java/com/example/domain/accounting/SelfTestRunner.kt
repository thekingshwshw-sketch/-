package com.example.domain.accounting

import android.content.Context
import androidx.room.Room
import com.example.data.local.*

/**
 * Runs deterministic accounting integrity tests against an isolated in-memory Room database.
 * NEVER touches or pollutes production ledger records!
 */
class SelfTestRunner(private val context: Context) {

    suspend fun runAllChecks(): List<SelfTestResult> {
        val testDb = Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            SpiderNetDatabase::class.java,
        ).allowMainThreadQueries().build()

        val results = mutableListOf<SelfTestResult>()
        try {
            val engine = AccountingEngine(testDb)
            DatabaseSeeder.seedIfEmpty(testDb, engine)

            // T1: Initial Seed Balance Sheet Equation + Known Liabilities = 45,000 YER
            val seedSnap = engine.computeDashboardSnapshot()
            results.add(
                SelfTestResult(
                    testId = "T01",
                    titleAr = "التزامات الإيجار والكهرباء الأولية = 45,000 ر.ي",
                    expectedAr = "45,000 ر.ي",
                    actualAr = MoneyMath.formatMoney(seedSnap.knownUnpaidLiabilitiesMinor),
                    passed = seedSnap.knownUnpaidLiabilitiesMinor == MoneyMath.majorToMinor(45_000L),
                )
            )
            results.add(
                SelfTestResult(
                    testId = "T02",
                    titleAr = "اشتراك ستارلينك المرجعي (52$ × 1,562 = 81,224 ر.ي)",
                    expectedAr = "81,224 ر.ي",
                    actualAr = MoneyMath.formatMoney(seedSnap.starlinkPendingYerMinor),
                    passed = seedSnap.starlinkPendingYerMinor == MoneyMath.majorToMinor(81_224L),
                )
            )
            results.add(
                SelfTestResult(
                    testId = "T03",
                    titleAr = "توازن ميزان المراجعة والمعادلة المحاسبية الأولية",
                    expectedAr = "متوازن (الفرق = 0)",
                    actualAr = "فرق الميزان: ${seedSnap.trialBalance.differenceMinor} | فرق الميزانية: ${seedSnap.balanceSheet.equationDifferenceMinor}",
                    passed = seedSnap.trialBalance.isBalanced && seedSnap.balanceSheet.isEquationBalanced,
                )
            )

            // T04: Reject unbalanced journal entry
            val unbal = engine.postJournalEntry(
                documentRef = "TEST-UNBAL",
                idempotencyKey = "test-unbal-1",
                entryDate = "2026-10-12",
                descriptionAr = "اختبار قيد غير متوازن",
                sourceModule = "TEST",
                lines = listOf(
                    JournalLineDraft(AccountCodes.CASH_MAIN, debitYerMinor = 1000_00),
                    JournalLineDraft(AccountCodes.REV_DIRECT_SALES, creditYerMinor = 900_00),
                ),
            )
            results.add(
                SelfTestResult(
                    testId = "T04",
                    titleAr = "رفض القيد المحاسبي غير المتوازن",
                    expectedAr = "مرفوض (UNBALANCED_ENTRY)",
                    actualAr = if (unbal is AccountingResult.Failure) "مرفوض (${unbal.code})" else "مقبول (خطأ!)",
                    passed = unbal is AccountingResult.Failure && unbal.code == "UNBALANCED_ENTRY",
                )
            )

            // T05: Idempotency duplicate prevention
            val p1 = engine.recordInternalTransfer(AccountCodes.CASH_MAIN, AccountCodes.WALLET_MAIN, 500_00, idempotencyKey = "dup-key-test")
            val p2 = engine.recordInternalTransfer(AccountCodes.CASH_MAIN, AccountCodes.WALLET_MAIN, 500_00, idempotencyKey = "dup-key-test")
            results.add(
                SelfTestResult(
                    testId = "T05",
                    titleAr = "منع الترحيل المكرر لنفس العملية (Idempotency)",
                    expectedAr = "قبول الأول ورفض الثاني",
                    actualAr = "الأول: ${p1 is AccountingResult.Success} | الثاني مرفوض: ${p2 is AccountingResult.Failure}",
                    passed = p1 is AccountingResult.Success && p2 is AccountingResult.Failure && p2.code == "DUPLICATE_IDEMPOTENCY",
                )
            )

            // T06: Internal transfer creates ZERO revenue/expense
            val revBefore = engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor
            val expBefore = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor
            engine.recordInternalTransfer(AccountCodes.WALLET_MAIN, AccountCodes.BANK_MAIN, 200_00)
            val afterTrf = engine.computeDashboardSnapshot()
            results.add(
                SelfTestResult(
                    testId = "T06",
                    titleAr = "التحويل الداخلي لا يولّد إيراداً أو مصروفاً",
                    expectedAr = "إيراد ومصروف ثابتين",
                    actualAr = "تغير الإيراد: ${afterTrf.incomeStatement.totalRevenueMinor - revBefore} | المصروف: ${afterTrf.incomeStatement.totalOperatingExpensesMinor - expBefore}",
                    passed = afterTrf.incomeStatement.totalRevenueMinor == revBefore &&
                        afterTrf.incomeStatement.totalOperatingExpensesMinor == expBefore,
                )
            )

            // T07: Negative inventory prevention + consignment zero-revenue
            val prodId = testDb.inventoryDao().insertProduct(
                CardProductEntity(nameAr = "كرت اختبار 500", denominationMinor = 500_00)
            )
            val batchRes = engine.recordInventoryPurchase(
                productId = prodId,
                batchCode = "TEST-B1",
                quantity = 10,
                totalCostMinor = 4000_00,
                paymentAccountCode = AccountCodes.CASH_MAIN,
            )
            val batchId = (batchRes as AccountingResult.Success).data
            val negRes = engine.recordDirectSale(batchId, 15, 7500_00)
            val posId = testDb.posDao().insertPos(PosLocationEntity(nameAr = "نقطة اختبار"))
            val revBeforeCons = engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor
            engine.recordConsignmentDelivery(posId, batchId, 4)
            val revAfterCons = engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor
            results.add(
                SelfTestResult(
                    testId = "T07",
                    titleAr = "منع المخزون السالب + تسليم التصريف بدون إيراد",
                    expectedAr = "رفض البيع الزائد + الإيراد لا يتغير بالتصريف",
                    actualAr = "رفض السالب: ${negRes is AccountingResult.Failure} | تغير الإيراد: ${revAfterCons - revBeforeCons}",
                    passed = negRes is AccountingResult.Failure && revAfterCons == revBeforeCons,
                )
            )

            // T08: Paying accrued Rent (25,000) does NOT create a second expense
            val rentPayable = testDb.payableDao().getAll().first { it.descriptionAr.contains("إيجار") }
            val expBeforePay = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor
            engine.payLiability(rentPayable.id, rentPayable.yerAmountMinor, AccountCodes.CASH_MAIN)
            val expAfterPay = engine.computeDashboardSnapshot().incomeStatement.totalOperatingExpensesMinor
            results.add(
                SelfTestResult(
                    testId = "T08",
                    titleAr = "سداد التزام الإيجار السابق لا يكرر المصروف",
                    expectedAr = "تغير المصروف = 0 ر.ي",
                    actualAr = "تغير المصروف = ${MoneyMath.formatMoney(expAfterPay - expBeforePay)}",
                    passed = expAfterPay == expBeforePay,
                )
            )

            // T09: Capital & Loan do NOT inflate revenue; Withdrawal does NOT inflate expenses
            val snapPreEq = engine.computeDashboardSnapshot()
            engine.recordPartnerCapital(1L, 100_000_00, AccountCodes.CASH_MAIN)
            engine.recordLoanReceipt("مقرض اختبار", false, null, "YER", 50_000_00, "1", AccountCodes.CASH_MAIN)
            engine.recordPartnerWithdrawal(2L, 10_000_00, AccountCodes.CASH_MAIN)
            val snapPostEq = engine.computeDashboardSnapshot()
            results.add(
                SelfTestResult(
                    testId = "T09",
                    titleAr = "رأس المال والقرض لا يخلقان إيراداً والسحب لا يخلق مصروفاً",
                    expectedAr = "ثبات الإيراد والمصروف + توازن الميزانية",
                    actualAr = "إيراد تغير: ${snapPostEq.incomeStatement.totalRevenueMinor - snapPreEq.incomeStatement.totalRevenueMinor} | متوازن: ${snapPostEq.balanceSheet.isEquationBalanced}",
                    passed = snapPostEq.incomeStatement.totalRevenueMinor == snapPreEq.incomeStatement.totalRevenueMinor &&
                        snapPostEq.incomeStatement.totalOperatingExpensesMinor == snapPreEq.incomeStatement.totalOperatingExpensesMinor &&
                        snapPostEq.balanceSheet.isEquationBalanced,
                )
            )

            // T10: Collecting POS receivable after confirmed consignment sale does NOT duplicate revenue
            engine.confirmConsignmentSale(posId, batchId, 2, 1000_00)
            val revAfterSale = engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor
            engine.recordPosCollection(posId, 600_00, AccountCodes.CASH_MAIN)
            val revAfterCol = engine.computeDashboardSnapshot().incomeStatement.totalRevenueMinor
            results.add(
                SelfTestResult(
                    testId = "T10",
                    titleAr = "تحصيل ذمم نقطة البيع لا يكرر الإيراد",
                    expectedAr = "تغير الإيراد عند التحصيل = 0 ر.ي",
                    actualAr = "تغير الإيراد: ${MoneyMath.formatMoney(revAfterCol - revAfterSale)}",
                    passed = revAfterCol == revAfterSale && engine.computeDashboardSnapshot().balanceSheet.isEquationBalanced,
                )
            )
        } finally {
            testDb.close()
        }
        return results
    }
}
