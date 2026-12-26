package com.example.domain.accounting

import com.example.data.local.AccountingPeriodEntity

data class PeriodFinancialSummary(
    val period: AccountingPeriodEntity,
    val revenueMinor: Long,
    val cogsMinor: Long,
    val operatingExpensesMinor: Long,
    val netProfitMinor: Long,
    // Sales/Debt generated specifically in this month
    val monthPosSalesMinor: Long,
    // Cash collected during this month for THIS month's sales
    val monthCurrentDebtCollectedMinor: Long,
    // Cash collected during THIS month that belonged to PREVIOUS closed months!
    val priorMonthsDebtCollectedThisMonthMinor: Long,
    // Total cash collected FROM this month's sales (including collections received in later months!)
    val totalCollectedAgainstThisMonthDebtsMinor: Long,
    // Remaining unpaid debts originating from THIS month
    val remainingDebtsFromThisMonthMinor: Long,
    // Inventory belonging specifically to this month's batches
    val monthBatchReceivedQty: Int,
    val monthBatchRemainingQty: Int,
    val monthBatchConsignedQty: Int,
    val monthBatchValueMinor: Long,
)

data class PeriodDebtBucket(
    val posId: Long,
    val posNameAr: String,
    val originPeriodKey: String,
    val originPeriodTitleAr: String,
    val totalSalesMinor: Long,
    val totalCollectedMinor: Long,
    val remainingDebtMinor: Long,
    val isPriorMonthDebt: Boolean,
)

object PeriodKeyHelper {
    private val ARABIC_MONTHS = mapOf(
        1 to "يناير",
        2 to "فبراير",
        3 to "مارس",
        4 to "أبريل",
        5 to "مايو",
        6 to "يونيو",
        7 to "يوليو",
        8 to "أغسطس",
        9 to "سبتمبر",
        10 to "أكتوبر",
        11 to "نوفمبر",
        12 to "ديسمبر",
    )

    fun titleArFor(periodKey: String): String {
        val parts = periodKey.split("-")
        if (parts.size != 2) return periodKey
        val year = parts[0]
        val month = parts[1].toIntOrNull() ?: return periodKey
        val name = ARABIC_MONTHS[month] ?: return periodKey
        return "$name $year"
    }

    fun nextPeriodKey(currentKey: String): String {
        val parts = currentKey.split("-")
        if (parts.size != 2) return currentKey
        var year = parts[0].toIntOrNull() ?: 2026
        var month = (parts[1].toIntOrNull() ?: 10) + 1
        if (month > 12) {
            month = 1
            year += 1
        }
        return "%04d-%02d".format(year, month)
    }

    fun firstDayOf(periodKey: String): String = "$periodKey-01"
}
