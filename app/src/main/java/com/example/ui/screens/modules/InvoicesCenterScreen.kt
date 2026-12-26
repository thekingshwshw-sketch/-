package com.example.ui.screens.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CardProductEntity
import com.example.data.local.PosLocationEntity
import com.example.data.local.PosTransactionEntity
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.MoneyMath
import com.example.domain.accounting.PeriodKeyHelper
import com.example.domain.print.*
import com.example.ui.components.InfoBanner
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun InvoicesCenterScreen(
    posLocations: List<PosLocationEntity>,
    posTransactions: List<PosTransactionEntity>,
    products: List<CardProductEntity>,
    activePeriodKey: String,
    initialPosId: Long? = null,
    initialOriginPeriodKey: String? = null,
    onShowError: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    var selectedTemplate by remember { mutableStateOf(DocumentTemplate.SALE_INVOICE) }
    var selectedSize by remember { mutableStateOf(PaperSize.A4) }
    var selectedPosId by remember(posLocations, initialPosId) {
        mutableStateOf(initialPosId ?: posLocations.firstOrNull()?.id ?: 0L)
    }
    var customPosName by remember { mutableStateOf("") }
    var customAmountStr by remember { mutableStateOf("5000") }
    var customNotes by remember { mutableStateOf("") }
    var selectedOriginPeriod by remember(initialOriginPeriodKey, activePeriodKey) {
        mutableStateOf(initialOriginPeriodKey ?: activePeriodKey)
    }

    val selectedPos = posLocations.firstOrNull { it.id == selectedPosId }
    val posTxs = remember(posTransactions, selectedPosId) {
        posTransactions.filter { it.posId == selectedPosId }.sortedBy { it.id }
    }

    // Build real PrintableDocumentData from actual POS transactions (or custom preview if empty)
    val docData = remember(
        selectedTemplate, selectedPos, posTxs, products, activePeriodKey,
        selectedOriginPeriod, customPosName, customAmountStr, customNotes,
    ) {
        val posName = selectedPos?.nameAr ?: customPosName.ifBlank { "نقطة بيع تجريبية (معاينة)" }
        val posPhone = selectedPos?.phone.orEmpty()
        val totalSales = posTxs.sumOf { it.saleAmountMinor }
        val totalCollected = posTxs.sumOf { it.collectedAmountMinor }
        val currentBal = (totalSales - totalCollected).coerceAtLeast(0L)
        val fallbackMinor = MoneyMath.toMinorUnits(customAmountStr) ?: 5000_00L

        val invoiceLines = posTxs
            .filter { it.type in listOf("WHOLESALE_SALE", "CONSIGNMENT_DELIVERY", "CONSIGNMENT_SALE_CONFIRM") }
            .takeLast(8)
            .map { tx ->
                val pName = products.firstOrNull { it.id == tx.productId }?.nameAr ?: "كروت إنترنت سبايدر نت"
                val unit = if (tx.quantity > 0 && tx.saleAmountMinor > 0) MoneyMath.divideMinorByQty(tx.saleAmountMinor, tx.quantity) else 0L
                InvoiceLineItem(
                    titleAr = pName,
                    quantity = tx.quantity.coerceAtLeast(1),
                    unitPriceMinor = unit,
                    totalMinor = tx.saleAmountMinor,
                    periodLabelAr = PeriodKeyHelper.titleArFor(tx.originPeriodKey),
                )
            }
            .ifEmpty {
                listOf(
                    InvoiceLineItem(
                        titleAr = "كروت إنترنت (معاينة قالب)",
                        quantity = 10,
                        unitPriceMinor = fallbackMinor / 10L,
                        totalMinor = fallbackMinor,
                        periodLabelAr = PeriodKeyHelper.titleArFor(activePeriodKey),
                    )
                )
            }

        val latestCol = posTxs.lastOrNull { it.type == "COLLECTION" }
        val recAmount = latestCol?.collectedAmountMinor ?: fallbackMinor
        val recOriginKey = latestCol?.originPeriodKey ?: selectedOriginPeriod

        var running = 0L
        val stmtRows = posTxs.map { tx ->
            val debit = tx.saleAmountMinor
            val credit = tx.collectedAmountMinor
            running += (debit - credit)
            val typeAr = when (tx.type) {
                "WHOLESALE_SALE" -> "بيع جملة"
                "CONSIGNMENT_DELIVERY" -> "تسليم تصريف"
                "CONSIGNMENT_SALE_CONFIRM" -> "تأكيد بيع تصريف"
                "RETURN" -> "مرتجع"
                "COLLECTION" -> if (tx.originPeriodKey != tx.periodKey) "تحصيل دين سابق" else "سند تحصيل"
                else -> tx.type
            }
            StatementPrintRow(
                date = tx.date,
                typeAr = typeAr,
                periodBadgeAr = PeriodKeyHelper.titleArFor(tx.originPeriodKey),
                qty = tx.quantity,
                debitMinor = debit,
                creditMinor = credit,
                runningMinor = running,
            )
        }

        val prefix = when (selectedTemplate) {
            DocumentTemplate.SALE_INVOICE -> "INV"
            DocumentTemplate.COLLECTION_RECEIPT -> "RCP"
            DocumentTemplate.ACCOUNT_STATEMENT -> "STM"
        }

        PrintableDocumentData(
            template = selectedTemplate,
            documentNumber = "$prefix-${activePeriodKey.replace("-", "")}-${(selectedPos?.id ?: 0).toString().padStart(3, '0')}",
            date = AccountingEngine.todayIso(),
            posNameAr = posName,
            posPhone = posPhone,
            periodKey = activePeriodKey,
            periodTitleAr = PeriodKeyHelper.titleArFor(activePeriodKey),
            originPeriodKey = if (selectedTemplate == DocumentTemplate.COLLECTION_RECEIPT) recOriginKey else activePeriodKey,
            originPeriodTitleAr = PeriodKeyHelper.titleArFor(recOriginKey),
            paymentMethodAr = "نقدي / محفظة إلكترونية",
            saleModelAr = if (selectedPos?.model == "WHOLESALE") "بيع بالجملة" else "تصريف / جملة",
            items = invoiceLines,
            totalAmountMinor = invoiceLines.sumOf { it.totalMinor },
            collectedAmountMinor = recAmount,
            previousBalanceMinor = if (selectedTemplate == DocumentTemplate.COLLECTION_RECEIPT) currentBal + recAmount else 0L,
            remainingBalanceMinor = currentBal,
            notes = customNotes,
            statementRows = stmtRows,
        )
    }

    Scaffold(
        topBar = {
            ModuleTopBar(
                "الفواتير والسندات والطباعة",
                "3 قوالب × 3 مقاسات (58mm حراري • 80mm حراري • A4)",
                onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Template Picker
            item {
                Text("1) اختر نوع القالب", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DocumentTemplate.entries.forEach { tpl ->
                        val isSel = selectedTemplate == tpl
                        Surface(
                            onClick = { selectedTemplate = tpl },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSel) SpiderLightBlue else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(if (isSel) 1.5.dp else 1.dp, if (isSel) SpiderBlue else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().testTag("tpl_${tpl.name}"),
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    when (tpl) {
                                        DocumentTemplate.SALE_INVOICE -> Icons.Default.Receipt
                                        DocumentTemplate.COLLECTION_RECEIPT -> Icons.Default.Payments
                                        DocumentTemplate.ACCOUNT_STATEMENT -> Icons.Default.Summarize
                                    },
                                    contentDescription = null,
                                    tint = if (isSel) SpiderBlue else SpiderTextSecondary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tpl.labelAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(tpl.descriptionAr, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                RadioButton(selected = isSel, onClick = { selectedTemplate = tpl })
                            }
                        }
                    }
                }
            }

            // 2. Paper Size Picker (58mm, 80mm, A4)
            item {
                Text("2) اختر مقاس الورق", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperSize.entries.forEach { size ->
                        FilterChip(
                            selected = selectedSize == size,
                            onClick = { selectedSize = size },
                            label = { Text(size.labelAr, maxLines = 1) },
                            modifier = Modifier.weight(1f).testTag("size_${size.name}"),
                        )
                    }
                }
                Text(
                    "ملاحظة: المقاس الصغير للطابعات الحرارية القياسية هو 58mm، والكبير 80mm، والرسمي A4.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            // 3. POS & Options
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("3) نقطة البيع والتخصيص", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (posLocations.isNotEmpty()) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                posLocations.forEach { pos ->
                                    FilterChip(
                                        selected = selectedPosId == pos.id,
                                        onClick = { selectedPosId = pos.id },
                                        label = { Text(pos.nameAr) },
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = customPosName,
                                onValueChange = { customPosName = it },
                                label = { Text("اسم نقطة البيع (لمعاينة القالب)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                        if (selectedTemplate == DocumentTemplate.COLLECTION_RECEIPT) {
                            OutlinedTextField(
                                value = selectedOriginPeriod,
                                onValueChange = { selectedOriginPeriod = it },
                                label = { Text("الشهر المخصّص للسداد (yyyy-MM)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                        OutlinedTextField(
                            value = customNotes,
                            onValueChange = { customNotes = it },
                            label = { Text("ملاحظات إضافية على الفاتورة / السند") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                }
            }

            // 4. Print & Share Actions
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { AndroidPrintHelper.printDocument(context, docData, selectedSize, onShowError) },
                        modifier = Modifier.weight(1f).testTag("print_document_button"),
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("طباعة / PDF (${selectedSize.labelAr})")
                    }
                    OutlinedButton(
                        onClick = { AndroidPrintHelper.shareDocumentText(context, docData) },
                        modifier = Modifier.testTag("share_document_button"),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("مشاركة")
                    }
                }
            }

            // 5. Live Paper Preview
            item {
                Text("معاينة فورية لشكل المستند (${selectedSize.labelAr})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val previewWidth = when (selectedSize) {
                        PaperSize.MM_58 -> 215.dp
                        PaperSize.MM_80 -> 285.dp
                        PaperSize.A4 -> 360.dp
                    }
                    InvoicePreviewCard(doc = docData, size = selectedSize, modifier = Modifier.widthIn(max = previewWidth).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun InvoicePreviewCard(
    doc: PrintableDocumentData,
    size: PaperSize,
    modifier: Modifier = Modifier,
) {
    val isPrior = !doc.originPeriodKey.isNullOrBlank() && doc.originPeriodKey != doc.periodKey
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (size.isThermal) 6.dp else 12.dp),
        color = Color.White,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, if (size.isThermal) Color.Black.copy(alpha = 0.25f) else SpiderOutline),
    ) {
        Column(modifier = Modifier.padding(if (size == PaperSize.MM_58) 10.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!size.isThermal) {
                Surface(shape = RoundedCornerShape(8.dp), color = SpiderNavy, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("SPIDER NET | سبايدر نت", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("إدارة مالية ومحاسبية لمزودي الإنترنت", color = SpiderCyanSoft, style = MaterialTheme.typography.labelMedium)
                        }
                        StatusPill(doc.template.labelAr, Color.White, SpiderBlue)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SPIDER NET | سبايدر نت", color = Color.Black, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text("${doc.template.labelAr} (${size.labelAr})", color = Color.DarkGray, style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider(color = Color.Black.copy(alpha = 0.35f))
            }

            Text("رقم: ${doc.documentNumber}  •  التاريخ: ${doc.date}", style = MaterialTheme.typography.labelMedium, color = SpiderTextPrimary)
            Text("نقطة البيع: ${doc.posNameAr}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderTextPrimary)
            Text("الشهر المحاسبي: ${doc.periodTitleAr} (${doc.periodKey})", style = MaterialTheme.typography.labelMedium, color = SpiderBlue)

            if (isPrior) {
                InfoBanner("تخصيص السداد: مديونية سابقة من شهر ${doc.originPeriodTitleAr} (${doc.originPeriodKey})", "WARNING")
            }

            HorizontalDivider()

            when (doc.template) {
                DocumentTemplate.SALE_INVOICE -> {
                    doc.items.forEach { item ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${item.titleAr} × ${item.quantity}", style = MaterialTheme.typography.bodySmall, color = SpiderTextPrimary, modifier = Modifier.weight(1f))
                            Text(MoneyMath.formatNumber(item.totalMinor), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderTextPrimary)
                        }
                    }
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("الإجمالي:", fontWeight = FontWeight.Bold, color = SpiderNavy)
                        Text(MoneyMath.formatMoney(doc.totalAmountMinor), fontWeight = FontWeight.Bold, color = SpiderNavy)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("المتبقي:", style = MaterialTheme.typography.bodySmall, color = SpiderError)
                        Text(MoneyMath.formatMoney(doc.remainingBalanceMinor), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderError)
                    }
                }
                DocumentTemplate.COLLECTION_RECEIPT -> {
                    Surface(shape = RoundedCornerShape(8.dp), color = SpiderLightBlue, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("المبلغ المستلم", style = MaterialTheme.typography.labelMedium, color = SpiderBlue)
                            Text(MoneyMath.formatMoney(doc.collectedAmountMinor), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = SpiderNavy)
                            Text(doc.paymentMethodAr, style = MaterialTheme.typography.labelMedium, color = SpiderTextSecondary)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("الرصيد قبل:", style = MaterialTheme.typography.bodySmall, color = SpiderTextPrimary)
                        Text(MoneyMath.formatMoney(doc.previousBalanceMinor), style = MaterialTheme.typography.bodySmall, color = SpiderTextPrimary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("الرصيد بعد:", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderSuccess)
                        Text(MoneyMath.formatMoney(doc.remainingBalanceMinor), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderSuccess)
                    }
                }
                DocumentTemplate.ACCOUNT_STATEMENT -> {
                    if (doc.statementRows.isEmpty()) {
                        Text("لا توجد حركات مسجلة لهذه النقطة بعد.", style = MaterialTheme.typography.bodySmall, color = SpiderTextSecondary)
                    } else {
                        doc.statementRows.takeLast(6).forEach { r ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${r.date} • ${r.typeAr}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = SpiderTextPrimary)
                                    Text(r.periodBadgeAr, style = MaterialTheme.typography.labelSmall, color = SpiderBlue)
                                }
                                Text(
                                    if (r.debitMinor > 0) "+${MoneyMath.formatNumber(r.debitMinor)}" else "-${MoneyMath.formatNumber(r.creditMinor)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (r.debitMinor > 0) SpiderError else SpiderSuccess,
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("صافي المستحق:", fontWeight = FontWeight.Bold, color = SpiderNavy)
                        Text(MoneyMath.formatMoney(doc.remainingBalanceMinor), fontWeight = FontWeight.Bold, color = SpiderNavy)
                    }
                }
            }
            if (doc.notes.isNotBlank()) {
                Text("ملاحظات: ${doc.notes}", style = MaterialTheme.typography.labelMedium, color = SpiderTextSecondary)
            }
        }
    }
}
