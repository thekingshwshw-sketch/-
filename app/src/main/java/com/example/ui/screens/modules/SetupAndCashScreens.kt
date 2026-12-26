package com.example.ui.screens.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.domain.accounting.AccountingDashboardSnapshot
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.MoneyMath
import com.example.ui.components.AccountPickerChips
import com.example.ui.components.InfoBanner
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun SetupWizardScreen(
    accounts: List<AccountEntity>,
    settings: List<SystemSettingEntity>,
    onConfirmOpening: (String, String, String) -> Unit,
    onSaveValuationPolicy: (String) -> Unit,
    onBack: () -> Unit,
) {
    val unconfirmed = remember(accounts) { accounts.filter { it.isUnknownOpening } }
    val currentPolicy = remember(settings) {
        settings.firstOrNull { it.key == AccountingEngine.SETTING_VALUATION_POLICY }?.value ?: ValuationPolicy.NONE
    }
    var selectedAccount by remember { mutableStateOf<AccountEntity?>(null) }

    Scaffold(
        topBar = { ModuleTopBar("معالج الإعداد الأولي", "تأكيد الأرصدة المجهولة دون افتراض الصفر", onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                InfoBanner(
                    "النظام يرفض تحويل الأرصدة المجهولة (النقد، المحافظ، البنك، المخزون، رأس المال) إلى صفر بصمت. قم بتأكيد كل رصيد بعد الجرد الفعلي.",
                    "WARNING",
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("سياسة تقييم المخزون المعتمدة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("لا تُفعّل طريقة التقييم قبل توفر بيانات تكلفة حقيقية واعتمادها.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ValuationPolicy.NONE to "غير مفعّلة",
                                ValuationPolicy.FIFO to "FIFO",
                                ValuationPolicy.SPECIFIC_BATCH to "دفعة محددة",
                            ).forEach { (code, label) ->
                                FilterChip(
                                    selected = currentPolicy == code,
                                    onClick = { onSaveValuationPolicy(code) },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "الحسابات التي تنتظر تأكيد الرصيد الافتتاحي (${unconfirmed.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (unconfirmed.isEmpty()) {
                item { InfoBanner("رائع! تم تأكيد جميع الأرصدة الافتتاحية المبدئية.", "SUCCESS") }
            } else {
                items(unconfirmed, key = { it.code }) { acc ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, SpiderWarning.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${acc.code} — ${acc.nameAr}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(acc.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(onClick = { selectedAccount = acc }, modifier = Modifier.testTag("confirm_opening_${acc.code}")) {
                                Text("تأكيد")
                            }
                        }
                    }
                }
            }
        }
    }

    selectedAccount?.let { acc ->
        var amount by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { selectedAccount = null },
            title = { Text("تأكيد الرصيد الافتتاحي") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(acc.nameAr, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("المبلغ الفعلي المؤكد (ر.ي)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("مصدر التحقق / ملاحظات الجرد") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onConfirmOpening(acc.code, amount, notes)
                    selectedAccount = null
                }) { Text("اعتماد وترحيل") }
            },
            dismissButton = { TextButton(onClick = { selectedAccount = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun CashManagementScreen(
    snapshot: AccountingDashboardSnapshot?,
    reconciliations: List<ReconciliationEntity>,
    onTransfer: (String, String, String, String) -> Unit,
    onReconcile: (String, String, String, Long, String, String) -> Unit,
    onBack: () -> Unit,
) {
    val cashAccounts = remember(snapshot) { snapshot?.accountSummaries?.filter { it.account.isCashAccount }.orEmpty() }
    var fromCode by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
    var toCode by remember { mutableStateOf(AccountCodes.WALLET_MAIN) }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var recTarget by remember { mutableStateOf<Pair<AccountEntity, Long>?>(null) }

    val pickerList = remember {
        listOf(
            AccountCodes.CASH_MAIN to "الصندوق",
            AccountCodes.WALLET_MAIN to "المحافظ",
            AccountCodes.BANK_MAIN to "البنك",
        )
    }

    Scaffold(
        topBar = { ModuleTopBar("الخزينة والمحافظ والتحويلات", "التحويل الداخلي لا يولّد إيراداً أو مصروفاً", onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("الحسابات المالية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(cashAccounts, key = { it.account.code }) { summary ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (summary.balanceMinor < 0) SpiderError else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(summary.account.nameAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (summary.account.isUnknownOpening) {
                                StatusPill("رصيد افتتاحي غير مؤكد", SpiderWarning, SpiderWarningBg)
                            }
                            Text(
                                MoneyMath.formatMoney(summary.balanceMinor),
                                style = MaterialTheme.typography.titleLarge,
                                color = if (summary.balanceMinor < 0) SpiderError else SpiderNavy,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedButton(onClick = { recTarget = summary.account to summary.balanceMinor }) {
                            Text("مطابقة وجرد")
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, tint = SpiderBlue)
                            Text("تحويل مالي داخلي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text("من حساب:", style = MaterialTheme.typography.labelLarge)
                        AccountPickerChips(pickerList, fromCode) { fromCode = it }
                        Text("إلى حساب:", style = MaterialTheme.typography.labelLarge)
                        AccountPickerChips(pickerList, toCode) { toCode = it }
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it },
                            label = { Text("مبلغ التحويل (ر.ي)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("transfer_amount_input"),
                        )
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("ملاحظات / مرجع السند") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onTransfer(fromCode, toCode, amount, notes)
                                amount = ""
                                notes = ""
                            },
                            modifier = Modifier.fillMaxWidth().testTag("transfer_submit_button"),
                        ) {
                            Text("تنفيذ التحويل الداخلي المتوازن")
                        }
                    }
                }
            }

            if (reconciliations.isNotEmpty()) {
                item { Text("سجل المطابقات النقدية والمخزنية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(reconciliations, key = { it.id }) { rec ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rec.targetName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text("الدفتري: ${MoneyMath.formatNumber(rec.expectedMinorOrQty)} | الفعلي: ${MoneyMath.formatNumber(rec.actualMinorOrQty)}", style = MaterialTheme.typography.bodySmall)
                            }
                            StatusPill(
                                if (rec.status == "MATCHED") "مطابق" else "فرق ${rec.differenceMinorOrQty}",
                                if (rec.status == "MATCHED") SpiderSuccess else SpiderError,
                                if (rec.status == "MATCHED") SpiderSuccessBg else SpiderErrorBg,
                            )
                        }
                    }
                }
            }
        }
    }

    recTarget?.let { (acc, expected) ->
        var actual by remember { mutableStateOf("") }
        var rNotes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { recTarget = null },
            title = { Text("جرد ومطابقة ${acc.nameAr}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الرصيد الدفتري المسجل: ${MoneyMath.formatMoney(expected)}")
                    OutlinedTextField(
                        value = actual,
                        onValueChange = { actual = it },
                        label = { Text("الرصيد الفعلي بالجرد (ر.ي)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = rNotes,
                        onValueChange = { rNotes = it },
                        label = { Text("ملاحظات / سبب الفرق إن وجد") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReconcile(acc.accountKind, acc.code, acc.nameAr, expected, actual, rNotes)
                    recTarget = null
                }) { Text("حفظ المطابقة") }
            },
            dismissButton = { TextButton(onClick = { recTarget = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun CurrenciesScreen(
    rates: List<ExchangeRateEntity>,
    onAddRate: (String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    var currency by remember { mutableStateOf("USD") }
    var rateStr by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }

    Scaffold(topBar = { ModuleTopBar("العملات وأسعار الصرف", "الأسعار التاريخية للمعاملات السابقة لا تتغير أبداً", onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                InfoBanner("تحديث سعر صرف الدولار اليوم لا يعدّل أبداً القيمة التاريخية المسجلة لاشتراك ستارلينك (52$ × 1,562 = 81,224 ر.ي).", "INFO")
            }
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("إضافة سعر صرف جديد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("USD", "SAR").forEach { c ->
                                FilterChip(selected = currency == c, onClick = { currency = c }, label = { Text(c) })
                            }
                        }
                        OutlinedTextField(
                            value = rateStr,
                            onValueChange = { rateStr = it },
                            label = { Text("السعر مقابل الريال اليمني (مثال: 1562)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = source,
                            onValueChange = { source = it },
                            label = { Text("مصدر السعر") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onAddRate(currency, rateStr, source)
                                rateStr = ""
                                source = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("حفظ السعر الجديد") }
                    }
                }
            }
            items(rates, key = { it.id }) { rate ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("1 ${rate.fromCurrency} = ${rate.rateStr} ر.ي", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${rate.source} • ${rate.rateDate}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (rate.isReference) StatusPill("مرجعي", SpiderBlue, SpiderInfoBg)
                    }
                }
            }
        }
    }
}
