package com.example.domain.accounting

import com.example.data.local.AccountEntity

sealed class AccountingResult<out T> {
    data class Success<T>(val data: T) : AccountingResult<T>()
    data class Failure(val reasonAr: String, val code: String = "VALIDATION_ERROR") : AccountingResult<Nothing>()
}

data class JournalLineDraft(
    val accountCode: String,
    val debitYerMinor: Long = 0,
    val creditYerMinor: Long = 0,
    val currency: String = "YER",
    val originalDebitMinor: Long = debitYerMinor,
    val originalCreditMinor: Long = creditYerMinor,
    val memoAr: String = "",
    val partnerId: Long? = null,
    val posId: Long? = null,
    val supplierId: Long? = null,
)

data class AccountSummary(
    val account: AccountEntity,
    val totalDebitMinor: Long,
    val totalCreditMinor: Long,
    val balanceMinor: Long, // Signed according to account's normal balance (positive = normal)
)

data class TrialBalanceRow(
    val accountCode: String,
    val accountNameAr: String,
    val accountType: String,
    val debitBalanceMinor: Long,
    val creditBalanceMinor: Long,
    val isUnknownOpening: Boolean,
)

data class TrialBalanceReport(
    val rows: List<TrialBalanceRow>,
    val totalDebitsMinor: Long,
    val totalCreditsMinor: Long,
    val isBalanced: Boolean,
    val differenceMinor: Long,
)

data class GeneralLedgerRow(
    val entryId: Long,
    val entryNumber: String,
    val entryDate: String,
    val descriptionAr: String,
    val sourceModule: String,
    val debitMinor: Long,
    val creditMinor: Long,
    val runningBalanceMinor: Long,
    val status: String,
)

data class IncomeStatementReport(
    val directSalesMinor: Long,
    val wholesaleSalesMinor: Long,
    val otherRevenueMinor: Long,
    val totalRevenueMinor: Long,
    val cogsMinor: Long,
    val grossProfitMinor: Long,
    val expenseItems: List<AccountSummary>,
    val totalOperatingExpensesMinor: Long,
    val netProfitMinor: Long,
    val hasUnconfirmedInventoryCosts: Boolean,
)

data class BalanceSheetReport(
    val assets: List<AccountSummary>,
    val liabilities: List<AccountSummary>,
    val equity: List<AccountSummary>,
    val currentPeriodNetProfitMinor: Long,
    val totalAssetsMinor: Long,
    val totalLiabilitiesMinor: Long,
    val totalEquityIncludingProfitMinor: Long,
    val isEquationBalanced: Boolean,
    val equationDifferenceMinor: Long,
    val hasUnknownOpeningBalances: Boolean,
)

data class CashFlowReport(
    val cashInflowsMinor: Long,
    val cashOutflowsMinor: Long,
    val netCashMovementMinor: Long,
    val hasUnconfirmedCashOpening: Boolean,
)

data class ProfitDistributionReport(
    val grossSalesMinor: Long,
    val recognizedRevenueMinor: Long,
    val cogsMinor: Long,
    val grossProfitMinor: Long,
    val operatingExpensesMinor: Long,
    val netAccountingProfitMinor: Long,
    val requiredReservesMinor: Long,
    val proposedDistributableMinor: Long,
    val partner1ShareMinor: Long,
    val partner2ShareMinor: Long,
    val isDistributionAllowed: Boolean,
    val blockingReasonsAr: List<String>,
)

enum class AlertSeverity { CRITICAL, WARNING, INFO }

data class ErpAlert(
    val id: String,
    val severity: AlertSeverity,
    val titleAr: String,
    val descriptionAr: String,
    val moduleRoute: String? = null,
)

data class DiagnosticCheck(
    val id: String,
    val titleAr: String,
    val passed: Boolean,
    val detailAr: String,
)

data class PosStatementSummary(
    val posId: Long,
    val nameAr: String,
    val model: String,
    val totalDeliveredQty: Int,
    val totalConfirmedSoldQty: Int,
    val totalReturnedQty: Int,
    val totalDamagedQty: Int,
    val remainingConsignedQty: Int,
    val totalSalesValueMinor: Long,
    val totalCollectedMinor: Long,
    val outstandingBalanceMinor: Long,
)

data class AccountingDashboardSnapshot(
    val trialBalance: TrialBalanceReport,
    val incomeStatement: IncomeStatementReport,
    val balanceSheet: BalanceSheetReport,
    val cashFlow: CashFlowReport,
    val distribution: ProfitDistributionReport,
    val accountSummaries: List<AccountSummary>,
    val alerts: List<ErpAlert>,
    val diagnostics: List<DiagnosticCheck>,
    val knownUnpaidLiabilitiesMinor: Long,
    val starlinkPendingYerMinor: Long,
    val starlinkPendingUsdMinor: Long,
    val unconfirmedAccountsCount: Int,
    val postedEntriesCount: Int,
    val pendingApprovalCount: Int,
    val warehouseCardsQty: Int,
    val consignedCardsQty: Int,
    val soldCardsQty: Int,
    val posOutstandingMinor: Long,
    val totalCashAccountsMinor: Long,
)

data class SelfTestResult(
    val testId: String,
    val titleAr: String,
    val expectedAr: String,
    val actualAr: String,
    val passed: Boolean,
)
