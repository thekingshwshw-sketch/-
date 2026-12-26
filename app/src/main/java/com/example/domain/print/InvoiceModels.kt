package com.example.domain.print

/**
 * The 3 Invoice / Voucher Templates requested by SPIDER NET.
 */
enum class DocumentTemplate(val labelAr: String, val descriptionAr: String) {
    SALE_INVOICE(
        "فاتورة بيع",
        "تسليم الكروت أو المنتجات لنقطة البيع",
    ),
    COLLECTION_RECEIPT(
        "سند تحصيل",
        "إثبات استلام مبلغ وتخصيصه للشهر أو لدين سابق",
    ),
    ACCOUNT_STATEMENT(
        "كشف حساب",
        "جميع الحركات والديون والتحصيلات مجمّعة بالشهر",
    ),
}

/**
 * The 3 Paper Sizes for EVERY template.
 * Note: Thermal compact printers use standard 58mm roll width.
 */
enum class PaperSize(val labelAr: String, val cssPageSize: String, val cssWidth: String, val isThermal: Boolean) {
    MM_58("58mm حراري", "58mm auto", "54mm", true),
    MM_80("80mm حراري", "80mm auto", "74mm", true),
    A4("A4 رسمي", "A4 portrait", "190mm", false),
}

data class InvoiceLineItem(
    val titleAr: String,
    val quantity: Int,
    val unitPriceMinor: Long,
    val totalMinor: Long,
    val periodLabelAr: String = "",
)

data class PrintableDocumentData(
    val template: DocumentTemplate,
    val documentNumber: String,
    val date: String,
    val posNameAr: String,
    val posPhone: String = "",
    val periodKey: String,
    val periodTitleAr: String,
    val originPeriodKey: String? = null,
    val originPeriodTitleAr: String? = null,
    val paymentMethodAr: String = "نقدي (الصندوق الرئيسي)",
    val saleModelAr: String = "تصريف / جملة",
    val items: List<InvoiceLineItem> = emptyList(),
    val totalAmountMinor: Long = 0,
    val collectedAmountMinor: Long = 0,
    val previousBalanceMinor: Long = 0,
    val remainingBalanceMinor: Long = 0,
    val notes: String = "",
    val statementRows: List<StatementPrintRow> = emptyList(),
)

data class StatementPrintRow(
    val date: String,
    val typeAr: String,
    val periodBadgeAr: String,
    val qty: Int,
    val debitMinor: Long,
    val creditMinor: Long,
    val runningMinor: Long,
)
