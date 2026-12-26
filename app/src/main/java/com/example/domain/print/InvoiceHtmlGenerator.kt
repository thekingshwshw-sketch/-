package com.example.domain.print

import com.example.domain.accounting.MoneyMath

/**
 * Generates clean, RTL Arabic print-ready HTML for all 3 templates × 3 paper sizes (58mm, 80mm, A4).
 * Uses high-contrast monochrome styling for 58mm/80mm thermal printers and official SPIDER NET branding for A4.
 */
object InvoiceHtmlGenerator {

    fun generateHtml(doc: PrintableDocumentData, size: PaperSize): String {
        return when (size) {
            PaperSize.MM_58, PaperSize.MM_80 -> buildThermalHtml(doc, size)
            PaperSize.A4 -> buildA4Html(doc)
        }
    }

    fun generateShareText(doc: PrintableDocumentData): String {
        return buildString {
            appendLine("شبكة سبايدر نت | SPIDER NET")
            appendLine("${doc.template.labelAr} رقم: ${doc.documentNumber}")
            appendLine("التاريخ: ${doc.date}")
            appendLine("نقطة البيع: ${doc.posNameAr}")
            appendLine("الشهر المحاسبي: ${doc.periodTitleAr} (${doc.periodKey})")
            if (!doc.originPeriodTitleAr.isNullOrBlank() && doc.originPeriodKey != doc.periodKey) {
                appendLine("تخصيص السداد: مديونية سابقة من شهر ${doc.originPeriodTitleAr} (${doc.originPeriodKey})")
            }
            appendLine("--------------------------------")
            when (doc.template) {
                DocumentTemplate.SALE_INVOICE -> {
                    doc.items.forEach {
                        appendLine("• ${it.titleAr} × ${it.quantity} = ${MoneyMath.formatMoney(it.totalMinor)}")
                    }
                    appendLine("الإجمالي: ${MoneyMath.formatMoney(doc.totalAmountMinor)}")
                    appendLine("الرصيد المتبقي: ${MoneyMath.formatMoney(doc.remainingBalanceMinor)}")
                }
                DocumentTemplate.COLLECTION_RECEIPT -> {
                    appendLine("المبلغ المستلم: ${MoneyMath.formatMoney(doc.collectedAmountMinor)}")
                    appendLine("طريقة الدفع: ${doc.paymentMethodAr}")
                    appendLine("الرصيد قبل السداد: ${MoneyMath.formatMoney(doc.previousBalanceMinor)}")
                    appendLine("الرصيد بعد السداد: ${MoneyMath.formatMoney(doc.remainingBalanceMinor)}")
                }
                DocumentTemplate.ACCOUNT_STATEMENT -> {
                    doc.statementRows.forEach {
                        appendLine("${it.date} | ${it.typeAr} (${it.periodBadgeAr}) | مدين: ${MoneyMath.formatNumber(it.debitMinor)} | دائن: ${MoneyMath.formatNumber(it.creditMinor)}")
                    }
                    appendLine("الرصيد المستحق النهائي: ${MoneyMath.formatMoney(doc.remainingBalanceMinor)}")
                }
            }
            if (doc.notes.isNotBlank()) appendLine("ملاحظات: ${doc.notes}")
        }
    }

    private fun escape(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun buildThermalHtml(doc: PrintableDocumentData, size: PaperSize): String {
        val fontSize = if (size == PaperSize.MM_58) "10px" else "12px"
        val headingSize = if (size == PaperSize.MM_58) "13px" else "15px"
        val isPrior = !doc.originPeriodKey.isNullOrBlank() && doc.originPeriodKey != doc.periodKey

        val bodyContent = when (doc.template) {
            DocumentTemplate.SALE_INVOICE -> buildString {
                append("""<div class="sep"></div>""")
                append("""<table><thead><tr><th>الصنف</th><th>العدد</th><th>الإجمالي</th></tr></thead><tbody>""")
                doc.items.forEach { item ->
                    append("""<tr><td>${escape(item.titleAr)}</td><td>${item.quantity}</td><td>${MoneyMath.formatNumber(item.totalMinor)}</td></tr>""")
                }
                append("""</tbody></table>""")
                append("""<div class="sep"></div>""")
                append("""<div class="row bold"><span>إجمالي الفاتورة:</span><span>${MoneyMath.formatMoney(doc.totalAmountMinor)}</span></div>""")
                append("""<div class="row"><span>نوع التعامل:</span><span>${escape(doc.saleModelAr)}</span></div>""")
                append("""<div class="row bold"><span>الرصيد المتبقي:</span><span>${MoneyMath.formatMoney(doc.remainingBalanceMinor)}</span></div>""")
            }

            DocumentTemplate.COLLECTION_RECEIPT -> buildString {
                append("""<div class="sep"></div>""")
                append("""<div class="box center bold">المبلغ المستلم<br><span style="font-size:15px">${MoneyMath.formatMoney(doc.collectedAmountMinor)}</span></div>""")
                append("""<div class="row"><span>طريقة التحصيل:</span><span>${escape(doc.paymentMethodAr)}</span></div>""")
                append(
                    """<div class="row bold"><span>تخصيص السداد:</span><span>${
                        if (isPrior) "دين سابق: ${escape(doc.originPeriodTitleAr.orEmpty())}"
                        else "شهر حالي: ${escape(doc.periodTitleAr)}"
                    }</span></div>"""
                )
                append("""<div class="sep"></div>""")
                append("""<div class="row"><span>الرصيد قبل السداد:</span><span>${MoneyMath.formatMoney(doc.previousBalanceMinor)}</span></div>""")
                append("""<div class="row bold"><span>الرصيد بعد السداد:</span><span>${MoneyMath.formatMoney(doc.remainingBalanceMinor)}</span></div>""")
            }

            DocumentTemplate.ACCOUNT_STATEMENT -> buildString {
                append("""<div class="sep"></div>""")
                append("""<table><thead><tr><th>التاريخ/الشهر</th><th>الحركة</th><th>المبلغ</th></tr></thead><tbody>""")
                doc.statementRows.forEach { r ->
                    val amt = if (r.debitMinor > 0) "+${MoneyMath.formatNumber(r.debitMinor)}" else "-${MoneyMath.formatNumber(r.creditMinor)}"
                    append("""<tr><td>${escape(r.date)}<br><small>${escape(r.periodBadgeAr)}</small></td><td>${escape(r.typeAr)}</td><td>$amt</td></tr>""")
                }
                append("""</tbody></table>""")
                append("""<div class="sep"></div>""")
                append("""<div class="row bold"><span>الرصيد المستحق:</span><span>${MoneyMath.formatMoney(doc.remainingBalanceMinor)}</span></div>""")
            }
        }

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
              <meta charset="utf-8"/>
              <style>
                @page { size: ${size.cssPageSize}; margin: 2mm; }
                body { font-family: sans-serif; width: ${size.cssWidth}; margin: 0 auto; color: #000; font-size: $fontSize; line-height: 1.45; }
                .center { text-align: center; }
                .bold { font-weight: bold; }
                .title { font-size: $headingSize; font-weight: bold; margin: 2px 0; }
                .sep { border-top: 1px dashed #000; margin: 6px 0; }
                .row { display: flex; justify-content: space-between; margin: 2px 0; }
                .box { border: 1px solid #000; padding: 6px; margin: 6px 0; }
                table { width: 100%; border-collapse: collapse; font-size: $fontSize; }
                th, td { text-align: right; padding: 2px 1px; border-bottom: 1px dotted #999; }
                .footer { margin-top: 8px; text-align: center; font-size: 9px; }
              </style>
            </head>
            <body>
              <div class="center">
                <div class="title">SPIDER NET | سبايدر نت</div>
                <div>${escape(doc.template.labelAr)} (${size.labelAr})</div>
              </div>
              <div class="sep"></div>
              <div class="row"><span>رقم المستند:</span><span>${escape(doc.documentNumber)}</span></div>
              <div class="row"><span>التاريخ:</span><span>${escape(doc.date)}</span></div>
              <div class="row"><span>نقطة البيع:</span><span>${escape(doc.posNameAr)}</span></div>
              <div class="row"><span>الشهر:</span><span>${escape(doc.periodTitleAr)}</span></div>
              ${if (doc.posPhone.isNotBlank()) """<div class="row"><span>الهاتف:</span><span>${escape(doc.posPhone)}</span></div>""" else ""}
              $bodyContent
              ${if (doc.notes.isNotBlank()) """<div class="sep"></div><div>ملاحظات: ${escape(doc.notes)}</div>""" else ""}
              <div class="footer">
                شكراً لتعاملكم مع شبكة سبايدر نت<br>نظام سبايدر نت الذكي للمحاسبة
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildA4Html(doc: PrintableDocumentData): String {
        val isPrior = !doc.originPeriodKey.isNullOrBlank() && doc.originPeriodKey != doc.periodKey

        val bodyHtml = when (doc.template) {
            DocumentTemplate.SALE_INVOICE -> buildString {
                append("""<table class="data"><thead><tr><th>#</th><th>الوصف / فئة الكرت</th><th>الشهر</th><th>الكمية</th><th>سعر الوحدة</th><th>الإجمالي (ر.ي)</th></tr></thead><tbody>""")
                doc.items.forEachIndexed { idx, item ->
                    append("""<tr><td>${idx + 1}</td><td>${escape(item.titleAr)}</td><td>${escape(item.periodLabelAr.ifBlank { doc.periodTitleAr })}</td><td>${item.quantity}</td><td>${MoneyMath.formatNumber(item.unitPriceMinor)}</td><td><b>${MoneyMath.formatNumber(item.totalMinor)}</b></td></tr>""")
                }
                append("""</tbody></table>""")
                append(
                    """
                    <div class="totals">
                      <div><span>نوع العملية:</span><b>${escape(doc.saleModelAr)}</b></div>
                      <div><span>إجمالي الفاتورة:</span><b>${MoneyMath.formatMoney(doc.totalAmountMinor)}</b></div>
                      <div class="grand"><span>الرصيد المتبقي على النقطة:</span><b>${MoneyMath.formatMoney(doc.remainingBalanceMinor)}</b></div>
                    </div>
                    """.trimIndent()
                )
            }

            DocumentTemplate.COLLECTION_RECEIPT -> buildString {
                append(
                    """
                    <div class="receipt-highlight">
                      <div>استلمنا من السيد / نقطة البيع: <b>${escape(doc.posNameAr)}</b></div>
                      <div class="amount">${MoneyMath.formatMoney(doc.collectedAmountMinor)}</div>
                      <div>طريقة الدفع: <b>${escape(doc.paymentMethodAr)}</b></div>
                      <div class="alloc">
                        تخصيص السداد: <b>${
                            if (isPrior) "مديونية سابقة تابعة لشهر ${escape(doc.originPeriodTitleAr.orEmpty())} (${escape(doc.originPeriodKey.orEmpty())})"
                            else "تابعة لشهر ${escape(doc.periodTitleAr)} (${escape(doc.periodKey)})"
                        }</b>
                      </div>
                    </div>
                    <div class="totals">
                      <div><span>الرصيد قبل السداد:</span><b>${MoneyMath.formatMoney(doc.previousBalanceMinor)}</b></div>
                      <div><span>المبلغ المسدد:</span><b>${MoneyMath.formatMoney(doc.collectedAmountMinor)}</b></div>
                      <div class="grand"><span>الرصيد المتبقي بعد السداد:</span><b>${MoneyMath.formatMoney(doc.remainingBalanceMinor)}</b></div>
                    </div>
                    """.trimIndent()
                )
            }

            DocumentTemplate.ACCOUNT_STATEMENT -> buildString {
                append("""<table class="data"><thead><tr><th>التاريخ</th><th>البيان / الحركة</th><th>الشهر المخصّص</th><th>الكمية</th><th>مدين (+)</th><th>دائن (-)</th><th>الرصيد</th></tr></thead><tbody>""")
                doc.statementRows.forEach { r ->
                    append("""<tr><td>${escape(r.date)}</td><td>${escape(r.typeAr)}</td><td>${escape(r.periodBadgeAr)}</td><td>${if (r.qty > 0) r.qty else "-"}</td><td>${MoneyMath.formatNumber(r.debitMinor)}</td><td>${MoneyMath.formatNumber(r.creditMinor)}</td><td><b>${MoneyMath.formatNumber(r.runningMinor)}</b></td></tr>""")
                }
                append("""</tbody></table>""")
                append(
                    """
                    <div class="totals">
                      <div class="grand"><span>صافي الرصيد المستحق للشبكة:</span><b>${MoneyMath.formatMoney(doc.remainingBalanceMinor)}</b></div>
                    </div>
                    """.trimIndent()
                )
            }
        }

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
              <meta charset="utf-8"/>
              <style>
                @page { size: A4 portrait; margin: 12mm; }
                body { font-family: sans-serif; color: #172B4D; margin: 0; padding: 0; font-size: 13px; line-height: 1.5; }
                .header { background: #0B1F3A; color: #fff; padding: 18px 22px; border-radius: 10px; display: flex; justify-content: space-between; align-items: center; border-bottom: 4px solid #00C2FF; }
                .brand h1 { margin: 0; font-size: 22px; letter-spacing: 0.5px; }
                .brand p { margin: 2px 0 0; color: #56D8FF; font-size: 12px; }
                .doc-badge { background: #145DA0; padding: 8px 16px; border-radius: 8px; text-align: center; }
                .meta { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 24px; background: #EAF5FF; border: 1px solid #B5C4D6; padding: 12px 16px; border-radius: 8px; margin: 14px 0; }
                table.data { width: 100%; border-collapse: collapse; margin-top: 12px; }
                table.data th { background: #145DA0; color: #fff; padding: 8px; text-align: right; font-size: 12px; }
                table.data td { border-bottom: 1px solid #D5DFEB; padding: 8px; text-align: right; font-size: 12px; }
                table.data tr:nth-child(even) td { background: #F5F8FC; }
                .receipt-highlight { background: #F5F8FC; border: 2px solid #145DA0; border-radius: 10px; padding: 18px; text-align: center; margin: 14px 0; }
                .receipt-highlight .amount { font-size: 28px; font-weight: bold; color: #0B1F3A; margin: 10px 0; }
                .receipt-highlight .alloc { background: #FEF3E2; color: #D97706; padding: 6px 12px; border-radius: 6px; display: inline-block; margin-top: 8px; }
                .totals { margin-top: 16px; margin-right: auto; width: 320px; border: 1px solid #D5DFEB; border-radius: 8px; overflow: hidden; }
                .totals div { display: flex; justify-content: space-between; padding: 8px 12px; border-bottom: 1px solid #E5ECF4; }
                .totals .grand { background: #0B1F3A; color: #fff; border-bottom: none; font-size: 14px; }
                .notes { margin-top: 14px; padding: 10px 14px; background: #F5F8FC; border-right: 4px solid #00C2FF; }
                .sigs { display: flex; justify-content: space-between; margin-top: 42px; padding-top: 12px; }
                .sig-box { width: 40%; text-align: center; border-top: 1px solid #667085; padding-top: 6px; color: #667085; font-size: 12px; }
                .footer { margin-top: 28px; text-align: center; font-size: 11px; color: #667085; border-top: 1px solid #D5DFEB; padding-top: 8px; }
              </style>
            </head>
            <body>
              <div class="header">
                <div class="brand">
                  <h1>SPIDER NET | سبايدر نت</h1>
                  <p>النظام الذكي للإدارة المالية والمحاسبية لمزودي خدمات الإنترنت</p>
                </div>
                <div class="doc-badge">
                  <div style="font-size:15px;font-weight:bold">${escape(doc.template.labelAr)}</div>
                  <div style="font-size:11px;color:#56D8FF">A4 رسمي</div>
                </div>
              </div>
              <div class="meta">
                <div>رقم المستند: <b>${escape(doc.documentNumber)}</b></div>
                <div>التاريخ: <b>${escape(doc.date)}</b></div>
                <div>نقطة البيع: <b>${escape(doc.posNameAr)}</b></div>
                <div>الشهر المحاسبي: <b>${escape(doc.periodTitleAr)} (${escape(doc.periodKey)})</b></div>
                ${if (doc.posPhone.isNotBlank()) "<div>الهاتف: <b>${escape(doc.posPhone)}</b></div>" else ""}
              </div>
              $bodyHtml
              ${if (doc.notes.isNotBlank()) """<div class="notes"><b>ملاحظات:</b> ${escape(doc.notes)}</div>""" else ""}
              <div class="sigs">
                <div class="sig-box">توقيع المحاسب / المسلّم</div>
                <div class="sig-box">توقيع المستلم / نقطة البيع</div>
              </div>
              <div class="footer">تم الإصدار من نظام سبايدر نت المحاسبي الذكي — سجل مرتبط بدفتر القيد المزدوج</div>
            </body>
            </html>
        """.trimIndent()
    }
}
