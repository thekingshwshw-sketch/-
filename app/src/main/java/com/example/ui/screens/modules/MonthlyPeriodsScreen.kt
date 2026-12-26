package com.example.ui.screens.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountCodes
import com.example.domain.accounting.MoneyMath
import com.example.domain.accounting.PeriodDebtBucket
import com.example.domain.accounting.PeriodFinancialSummary
import com.example.ui.components.AccountPickerChips
import com.example.ui.components.EmptyModuleState
import com.example.ui.components.InfoBanner
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun MonthlyPeriodsScreen(
    periodSummaries: List<PeriodFinancialSummary>,
    debtBuckets: List<PeriodDebtBucket>,
    cashBoxBalanceMinor: Long,
    onCloseMonth: (String, String, String) -> Unit,
    onCollectForPeriod: (Long, String, String, String, String) -> Unit, // posId, amountStr, originPeriodKey, toAccount, notes
    onOpenInvoicesForPos: (Long, String) -> Unit,
    onBack: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCloseDialog by remember { mutableStateOf(false) }
    var collectTarget by remember { mutableStateOf<PeriodDebtBucket?>(null) }

    val activeSummary = remember(periodSummaries) { periodSummaries.firstOrNull { it.period.status == "OPEN" } }
    val priorDebts = remember(debtBuckets) { debtBuckets.filter { it.isPriorMonthDebt && it.remainingDebtMinor > 0 } }

    Scaffold(
        topBar = {
            ModuleTopBar(
                "الحسابات الشهرية والإقفال",
                "فصل كل شهر نظيفاً وتخصيص الديون السابقة لشهرها الأصلي",
                onBack,
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("الأشهر والإقفال") }, modifier = Modifier.testTag("periods_tab_months"))
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("ديون الأشهر السابقة (${priorDebts.size})") }, modifier = Modifier.testTag("periods_tab_debts"))
            }

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (activeSummary != null) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = SpiderNavy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text("الشهر النشط الحالي", style = MaterialTheme.typography.labelMedium, color = SpiderCyanSoft)
                                                Text(activeSummary.period.titleAr, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
                                                Text("بدء: ${activeSummary.period.startDate} • الرمز: ${activeSummary.period.periodKey}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                                            }
                                            StatusPill("مفتوح", Color(0xFF4ADE80), Color.White.copy(alpha = 0.14f), icon = Icons.Default.LockOpen)
                                        }
                                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            MiniMetricDark("إيراد الشهر", MoneyMath.formatMoney(activeSummary.revenueMinor))
                                            MiniMetricDark("تحصيل ديون سابقة", MoneyMath.formatMoney(activeSummary.priorMonthsDebtCollectedThisMonthMinor))
                                        }
                                        Button(
                                            onClick = { showCloseDialog = true },
                                            colors = ButtonDefaults.buttonColors(containerColor = SpiderCyan, contentColor = SpiderNavy),
                                            modifier = Modifier.fillMaxWidth().testTag("close_month_button"),
                                        ) {
                                            Icon(Icons.Default.EventRepeat, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("إقفال ${activeSummary.period.titleAr} وفتح شهر جديد", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            InfoBanner(
                                "عند إقفال الشهر وسحب النقدية وتوزيعها للشركاء، يُفتح الشهر الجديد نظيفاً بمخزونه وديونه الجديدة، بينما تبقى ديون ومخزون الشهر السابق مربوطة بشهرها الأصلي.",
                                "INFO",
                            )
                        }

                        item {
                            Text("سجل جميع الأشهر المحاسبية (${periodSummaries.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        items(periodSummaries, key = { it.period.periodKey }) { sum ->
                            val isOpen = sum.period.status == "OPEN"
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (isOpen) SpiderBlue.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${sum.period.titleAr} (${sum.period.periodKey})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        StatusPill(
                                            if (isOpen) "مفتوح" else "مقفل ومؤرشف",
                                            if (isOpen) SpiderSuccess else SpiderTextSecondary,
                                            if (isOpen) SpiderSuccessBg else SpiderSurfaceAlt,
                                            icon = if (isOpen) Icons.Default.LockOpen else Icons.Default.Lock,
                                        )
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("إيرادات الشهر:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(MoneyMath.formatMoney(sum.revenueMinor), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderSuccess)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("مصروفات + تكلفة مبيعات:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(MoneyMath.formatMoney(sum.operatingExpensesMinor + sum.cogsMinor), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = SpiderWarning)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("صافي ربح الشهر المحاسبي:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(MoneyMath.formatMoney(sum.netProfitMinor), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = SpiderNavy)
                                    }
                                    HorizontalDivider()
                                    Text("مبيعات نقاط البيع لهذا الشهر: ${MoneyMath.formatMoney(sum.monthPosSalesMinor)}", style = MaterialTheme.typography.bodySmall)
                                    Text("المحصّل من نفس الشهر: ${MoneyMath.formatMoney(sum.monthCurrentDebtCollectedMinor)} • المحصّل من أشهر سابقة: ${MoneyMath.formatMoney(sum.priorMonthsDebtCollectedThisMonthMinor)}", style = MaterialTheme.typography.bodySmall, color = SpiderBlue)
                                    Text("الديون المتبقية التابعة لهذا الشهر: ${MoneyMath.formatMoney(sum.remainingDebtsFromThisMonthMinor)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = if (sum.remainingDebtsFromThisMonthMinor > 0) SpiderError else SpiderSuccess)
                                    Text("مخزون دفعات هذا الشهر: مستلم ${sum.monthBatchReceivedQty} | متبقي بالمستودع ${sum.monthBatchRemainingQty} | تصريف ${sum.monthBatchConsignedQty}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (!isOpen && sum.period.cashWithdrawnOnCloseMinor > 0) {
                                        Surface(shape = RoundedCornerShape(10.dp), color = SpiderSuccessBg, modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                "تم سحب وتوزيع ${MoneyMath.formatMoney(sum.period.cashWithdrawnOnCloseMinor)} عند الإقفال (الشريك 1: ${MoneyMath.formatMoney(sum.period.profitDistributedP1Minor)} | الشريك 2: ${MoneyMath.formatMoney(sum.period.profitDistributedP2Minor)})",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = SpiderSuccess,
                                                modifier = Modifier.padding(8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            InfoBanner(
                                "عند تحصيل أي دين من شهر سابق داخل الشهر الجديد، يُسجل التحصيل في الصندوق بتاريخ اليوم لكن يُخصّص لإغلاق دين الشهر الأصلي دون إضافته لأرباح الشهر الجديد.",
                                "INFO",
                            )
                        }
                        if (debtBuckets.isEmpty()) {
                            item {
                                EmptyModuleState(Icons.Default.Payments, "لا توجد ديون مسجلة حسب الشهر", "ستظهر هنا ديون نقاط البيع مفصولة تلقائياً حسب كل شهر أصلي.")
                            }
                        } else {
                            items(debtBuckets, key = { "${it.posId}_${it.originPeriodKey}" }) { b ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (b.isPriorMonthDebt && b.remainingDebtMinor > 0) SpiderWarning else MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(b.posNameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text("تابعة لشهر: ${b.originPeriodTitleAr} (${b.originPeriodKey})", style = MaterialTheme.typography.bodySmall, color = SpiderBlue)
                                            }
                                            StatusPill(
                                                when {
                                                    b.remainingDebtMinor == 0L -> "مسدد"
                                                    b.isPriorMonthDebt -> "دين شهر سابق"
                                                    else -> "شهر حالي"
                                                },
                                                when {
                                                    b.remainingDebtMinor == 0L -> SpiderSuccess
                                                    b.isPriorMonthDebt -> SpiderWarning
                                                    else -> SpiderBlue
                                                },
                                                when {
                                                    b.remainingDebtMinor == 0L -> SpiderSuccessBg
                                                    b.isPriorMonthDebt -> SpiderWarningBg
                                                    else -> SpiderInfoBg
                                                },
                                            )
                                        }
                                        Text("إجمالي المبيعات: ${MoneyMath.formatMoney(b.totalSalesMinor)} • المحصّل: ${MoneyMath.formatMoney(b.totalCollectedMinor)}", style = MaterialTheme.typography.bodySmall)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("المتبقي: ${MoneyMath.formatMoney(b.remainingDebtMinor)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (b.remainingDebtMinor > 0) SpiderError else SpiderSuccess)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedButton(onClick = { onOpenInvoicesForPos(b.posId, b.originPeriodKey) }) {
                                                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("سند/كشف")
                                                }
                                                if (b.remainingDebtMinor > 0) {
                                                    Button(onClick = { collectTarget = b }) {
                                                        Text("تحصيل للشهر")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCloseDialog && activeSummary != null) {
        var withdrawStr by remember {
            mutableStateOf(if (cashBoxBalanceMinor > 0) MoneyMath.formatPlainDecimal(cashBoxBalanceMinor) else "0")
        }
        var fromAcc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        var notes by remember { mutableStateOf("") }
        val enteredMinor = MoneyMath.toMinorUnits(withdrawStr) ?: 0L
        val half1 = enteredMinor / 2L
        val half2 = enteredMinor - half1

        AlertDialog(
            onDismissRequest = { showCloseDialog = false },
            title = { Text("إقفال شهر ${activeSummary.period.titleAr}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("سيتم ترحيل الديون المتبقية والمخزون المتبقي كمرتبط بشهر ${activeSummary.period.titleAr}، وفتح شهر جديد نظيف تلقائياً.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = withdrawStr,
                        onValueChange = { withdrawStr = it },
                        label = { Text("النقدية المسحوبة والموزعة للشركاء (ر.ي)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("close_month_withdraw_input"),
                    )
                    Text("الشريك الأول (50%): ${MoneyMath.formatMoney(half1)} | الشريك الثاني (50%): ${MoneyMath.formatMoney(half2)}", style = MaterialTheme.typography.labelMedium, color = SpiderBlue)
                    AccountPickerChips(
                        listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"),
                        fromAcc,
                    ) { fromAcc = it }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("ملاحظات الجرد والإقفال") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCloseMonth(withdrawStr, fromAcc, notes)
                    showCloseDialog = false
                }, modifier = Modifier.testTag("confirm_close_month_btn")) {
                    Text("إقفال وفتح الشهر الجديد")
                }
            },
            dismissButton = { TextButton(onClick = { showCloseDialog = false }) { Text("إلغاء") } },
        )
    }

    collectTarget?.let { bucket ->
        var amt by remember { mutableStateOf(MoneyMath.formatPlainDecimal(bucket.remainingDebtMinor)) }
        var toAcc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { collectTarget = null },
            title = { Text("تحصيل وتخصيص دين (${bucket.originPeriodTitleAr})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("نقطة البيع: ${bucket.posNameAr}", fontWeight = FontWeight.Bold)
                    Text(
                        if (bucket.isPriorMonthDebt) "هذا المبلغ سيُخصّص لسداد مديونية سابقة من شهر ${bucket.originPeriodTitleAr} ولن يُضاف لإيرادات أو أرباح الشهر الجديد."
                        else "سيُسجل التحصيل لحساب ديون الشهر الحالي.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpiderBlue,
                    )
                    OutlinedTextField(value = amt, onValueChange = { amt = it }, label = { Text("المبلغ المستلم (ر.ي)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), toAcc) { toAcc = it }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("ملاحظات السند") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCollectForPeriod(bucket.posId, amt, bucket.originPeriodKey, toAcc, note)
                    collectTarget = null
                }) { Text("اعتماد التحصيل") }
            },
            dismissButton = { TextButton(onClick = { collectTarget = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun MiniMetricDark(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f))
        Text(value, style = MaterialTheme.typography.titleMedium, color = SpiderCyan, fontWeight = FontWeight.Bold)
    }
}
