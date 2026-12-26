package com.example.ui.screens.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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
import com.example.domain.accounting.MoneyMath
import com.example.ui.components.AccountPickerChips
import com.example.ui.components.EmptyModuleState
import com.example.ui.components.InfoBanner
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun PayablesScreen(
    payables: List<PayableExpenseEntity>,
    onAddExpense: (String, String, String, String, String, String, String, String) -> Unit,
    onPayLiability: (Long, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var payTarget by remember { mutableStateOf<PayableExpenseEntity?>(null) }

    val totalUnpaid = remember(payables) { payables.filter { it.status != "PAID" }.sumOf { it.yerAmountMinor - it.paidYerMinor } }

    Scaffold(
        topBar = { ModuleTopBar("المصروفات والالتزامات والذمم", "سداد الالتزام لا ينشئ مصروفاً مكرراً", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("مصروف مستحق") },
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                InfoBanner(
                    "إجمالي الالتزامات المستحقة غير المدفوعة حالياً: ${MoneyMath.formatMoney(totalUnpaid)}. (يشمل الإيجار 25,000 ر.ي والكهرباء 20,000 ر.ي المسجلين مسبقاً).",
                    if (totalUnpaid > 0) "WARNING" else "SUCCESS",
                )
            }
            items(payables, key = { it.id }) { item ->
                val remaining = item.yerAmountMinor - item.paidYerMinor
                val (statusLbl, statusCol, statusBg) = when (item.status) {
                    "PAID" -> Triple("مدفوع بالكامل", SpiderSuccess, SpiderSuccessBg)
                    "PARTIAL" -> Triple("مدفوع جزئياً", SpiderBlue, SpiderInfoBg)
                    else -> Triple("غير مدفوع", SpiderError, SpiderErrorBg)
                }
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(item.descriptionAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusPill(statusLbl, statusCol, statusBg)
                        }
                        Text("المورد/الجهة: ${item.vendorName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("الفترة المحاسبية: ${item.accountingPeriod ?: "غير معروفة"} • تاريخ التسجيل: ${item.transactionDate}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("الأصلي: ${MoneyMath.formatMoney(item.yerAmountMinor)}", style = MaterialTheme.typography.bodySmall)
                                Text("المتبقي: ${MoneyMath.formatMoney(remaining)}", style = MaterialTheme.typography.titleSmall, color = if (remaining > 0) SpiderError else SpiderSuccess, fontWeight = FontWeight.Bold)
                            }
                            if (remaining > 0) {
                                Button(onClick = { payTarget = item }, modifier = Modifier.testTag("pay_liability_${item.id}")) { Text("سداد") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var vendor by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var currency by remember { mutableStateOf("YER") }
        var rate by remember { mutableStateOf("1562") }
        var period by remember { mutableStateOf("") }
        var expCode by remember { mutableStateOf(AccountCodes.EXP_OTHER) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("تسجيل مصروف / فاتورة مستحقة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("الوصف (مثال: صيانة راوتر)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = vendor, onValueChange = { vendor = it }, label = { Text("المورد / الجهة") }, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            AccountCodes.EXP_RENT to "إيجار",
                            AccountCodes.EXP_ELECTRICITY to "كهرباء",
                            AccountCodes.EXP_MAINTENANCE to "صيانة",
                            AccountCodes.EXP_SALARIES to "رواتب",
                            AccountCodes.EXP_TRANSPORT to "نقل",
                            AccountCodes.EXP_OTHER to "أخرى",
                        ).forEach { (c, lbl) ->
                            FilterChip(selected = expCode == c, onClick = { expCode = c }, label = { Text(lbl) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = currency == "YER", onClick = { currency = "YER" }, label = { Text("YER") })
                        FilterChip(selected = currency == "USD", onClick = { currency = "USD" }, label = { Text("USD") })
                    }
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("المبلغ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    if (currency != "YER") {
                        OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("سعر الصرف") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(value = period, onValueChange = { period = it }, label = { Text("الفترة المحاسبية (اختياري)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddExpense(vendor, expCode, desc, currency, amount, rate, period, "")
                    showAdd = false
                }) { Text("تسجيل") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("إلغاء") } },
        )
    }

    payTarget?.let { item ->
        val remaining = item.yerAmountMinor - item.paidYerMinor
        var amount by remember { mutableStateOf(MoneyMath.formatPlainDecimal(remaining)) }
        var fromAcc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { payTarget = null },
            title = { Text("سداد التزام سابق") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.descriptionAr, fontWeight = FontWeight.Bold)
                    Text("المتبقي: ${MoneyMath.formatMoney(remaining)} (يدعم السداد الجزئي أو الكلي بدون تكرار المصروف).", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("مبلغ السداد (ر.ي)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), fromAcc) { fromAcc = it }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("مرجع الإيصال") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onPayLiability(item.id, amount, fromAcc, note); payTarget = null }) { Text("تأكيد السداد") } },
            dismissButton = { TextButton(onClick = { payTarget = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun FixedAssetsScreen(
    assets: List<FixedAssetEntity>,
    onAddAsset: (String, String, String, String, Boolean, String?, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { ModuleTopBar("الأصول الثابتة ومعدات الشبكة", "لا تُعامل المشتريات الرأسمالية كمصروف تشغيلي", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Router, contentDescription = null) },
                text = { Text("إضافة جهاز") },
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { InfoBanner("تقييمات الأجهزة الحالية غير مؤكدة حتى تسجيلها رسمياً. الإهلاك يتطلب اعتماد السياسة والعمر الإنتاجي أولاً.", "INFO") }
            if (assets.isEmpty()) {
                item { EmptyModuleState(Icons.Default.Router, "لا توجد أصول مسجلة بعد", "سجّل أجهزة الميكروتيك والراوترات والسويتشات والكابلات والسيرفرات هنا.", "إضافة أصل") { showAdd = true } }
            } else {
                items(assets, key = { it.id }) { a ->
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${a.assetCode} — ${a.nameAr}", fontWeight = FontWeight.Bold)
                                StatusPill(a.category, SpiderBlue, SpiderInfoBg)
                            }
                            Text("الموقع: ${a.location.ifBlank { "غير محدد" }} • الحالة: ${a.condition}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (a.costConfirmed && a.purchaseCostMinor != null) "التكلفة: ${MoneyMath.formatMoney(a.purchaseCostMinor)}" else "التقييم المالي: غير مؤكد",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (a.costConfirmed) SpiderSuccess else SpiderWarning,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var code by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf("MIKROTIK") }
        var costConfirmed by remember { mutableStateOf(false) }
        var cost by remember { mutableStateOf("") }
        var location by remember { mutableStateOf("") }
        var life by remember { mutableStateOf("") }
        var payAcc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("تسجيل أصل ثابت / معدات") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("الرمز") }, modifier = Modifier.weight(0.9f))
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الجهاز") }, modifier = Modifier.weight(1.4f))
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("MIKROTIK", "ROUTER", "SWITCH", "MODEM", "CABLE", "SERVER").forEach { c ->
                            FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = costConfirmed, onCheckedChange = { costConfirmed = it })
                        Text("التكلفة مؤكدة وممولة الآن", style = MaterialTheme.typography.bodySmall)
                    }
                    if (costConfirmed) {
                        OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("التكلفة (ر.ي)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                        AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), payAcc) { payAcc = it }
                    }
                    OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("الموقع") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = life, onValueChange = { life = it }, label = { Text("العمر الإنتاجي بالأشهر (اختياري)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onAddAsset(code, name, cat, cost, costConfirmed, payAcc, location, life, ""); showAdd = false }) { Text("حفظ الأصل") } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun PartnersAndLoansScreen(
    partners: List<PartnerEntity>,
    partnerTxs: List<PartnerTransactionEntity>,
    loans: List<LoanEntity>,
    onConfirmPartnerExpense: (Long, String, String, Boolean, String) -> Unit,
    onReimbursePartner: (Long, String, String) -> Unit,
    onRecordCapital: (Long, String, String, String) -> Unit,
    onRecordWithdrawal: (Long, String, String, String) -> Unit,
    onRecordLoan: (String, Boolean, Long?, String, String, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    var confirmTx by remember { mutableStateOf<PartnerTransactionEntity?>(null) }
    var reimburseTx by remember { mutableStateOf<PartnerTransactionEntity?>(null) }
    var quickAction by remember { mutableStateOf<Pair<String, Long>?>(null) } // CAPITAL, WITHDRAWAL, LOAN

    Scaffold(topBar = { ModuleTopBar("الشركاء والتسويات والقروض", "الملكية 50/50 ≠ تساوي مساهمات رأس المال", onBack) }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                InfoBanner(
                    "ملاحظة أمنية: في الوضع المحلي دون خادم، لا يمكن فرض موافقة ثنائية آمنة من جهازين مختلفين. يُنصح بتفعيل المزامنة السحابية الذاتية للصلاحيات المتعددة.",
                    "INFO",
                )
            }
            item { Text("ملف الشركاء", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(partners, key = { it.id }) { p ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(p.nameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            StatusPill("ملكية ${p.ownershipPercent}%", SpiderBlue, SpiderInfoBg)
                        }
                        Text(p.capitalNote, style = MaterialTheme.typography.bodySmall, color = if (p.capitalConfirmed) SpiderSuccess else SpiderWarning)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { quickAction = "CAPITAL" to p.id }, modifier = Modifier.weight(1f)) { Text("رأس مال") }
                            OutlinedButton(onClick = { quickAction = "WITHDRAWAL" to p.id }, modifier = Modifier.weight(1f)) { Text("مسحوبات") }
                            OutlinedButton(onClick = { quickAction = "LOAN" to p.id }, modifier = Modifier.weight(1f)) { Text("قرض") }
                        }
                    }
                }
            }

            item { Text("تسويات ومعاملات الشركاء (${partnerTxs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(partnerTxs, key = { it.id }) { tx ->
                val (lbl, col, bg) = when (tx.settlementStatus) {
                    "SETTLED" -> Triple("مسوّاة بالكامل", SpiderSuccess, SpiderSuccessBg)
                    "APPROVED" -> Triple("معتمدة للتعويض", SpiderBlue, SpiderInfoBg)
                    else -> Triple("بانتظار اعتماد التسوية", SpiderWarning, SpiderWarningBg)
                }
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, col.copy(alpha = 0.3f)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(tx.descriptionAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusPill(lbl, col, bg)
                        }
                        Text("الأصل: ${MoneyMath.formatMoney(tx.originalAmountMinor, tx.currency)} × سعر ${tx.exchangeRateStr} = ${MoneyMath.formatMoney(tx.yerEquivalentMinor)}", style = MaterialTheme.typography.bodySmall)
                        if (tx.paymentMethod.isNotBlank()) {
                            Text("وسيلة الدفع: ${tx.paymentMethod} • تأكيد الخصم والرسوم: ${if (tx.isAmountConfirmed) "مؤكد" else "غير مؤكد"}", style = MaterialTheme.typography.bodySmall, color = if (tx.isAmountConfirmed) SpiderSuccess else SpiderWarning)
                        }
                        if (tx.settlementStatus == "PENDING_APPROVAL") {
                            Button(onClick = { confirmTx = tx }, modifier = Modifier.fillMaxWidth().testTag("confirm_starlink_btn")) {
                                Text("تأكيد الخصم الفعلي والرسوم واعتماد التسوية")
                            }
                        } else if (tx.settlementStatus == "APPROVED") {
                            Button(onClick = { reimburseTx = tx }, modifier = Modifier.fillMaxWidth()) {
                                Text("تعويض الشريك الآن (بدون تكرار المصروف)")
                            }
                        }
                    }
                }
            }

            if (loans.isNotEmpty()) {
                item { Text("القروض والتمويل (${loans.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(loans, key = { it.id }) { l ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(l.lenderName, fontWeight = FontWeight.Bold)
                                Text("تاريخ البدء: ${l.startDate}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(MoneyMath.formatMoney(l.yerEquivalentMinor - l.repaidYerMinor), color = SpiderError, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    confirmTx?.let { tx ->
        var actualDebit by remember { mutableStateOf(MoneyMath.formatPlainDecimal(tx.yerEquivalentMinor)) }
        var fees by remember { mutableStateOf("0") }
        var approve by remember { mutableStateOf(true) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { confirmTx = null },
            title = { Text("تأكيد خصم البطاقة والرسوم") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tx.descriptionAr, fontWeight = FontWeight.Bold)
                    Text("المبلغ المرجعي: ${MoneyMath.formatMoney(tx.yerEquivalentMinor)} — أي فرق عن الخصم الفعلي سيُسجل تلقائياً في حساب فروق العملة والرسوم.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = actualDebit, onValueChange = { actualDebit = it }, label = { Text("الخصم الفعلي بالريال") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = fees, onValueChange = { fees = it }, label = { Text("الرسوم الإضافية بالريال") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = approve, onCheckedChange = { approve = it })
                        Text("اعتماد المبلغ للتسوية والتعويض")
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("إثبات الدفع / رقم العملية") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onConfirmPartnerExpense(tx.id, actualDebit, fees, approve, note); confirmTx = null }) { Text("تأكيد واعتماد") } },
            dismissButton = { TextButton(onClick = { confirmTx = null }) { Text("إلغاء") } },
        )
    }

    reimburseTx?.let { tx ->
        var fromAcc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reimburseTx = null },
            title = { Text("تعويض الشريك") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("سيُدفع ${MoneyMath.formatMoney(tx.yerEquivalentMinor)} من الحساب المختار ويُغلق الالتزام دون تسجيل المصروف مرة ثانية.", style = MaterialTheme.typography.bodySmall)
                    AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), fromAcc) { fromAcc = it }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("مرجع التحويل / السند") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onReimbursePartner(tx.id, fromAcc, note); reimburseTx = null }) { Text("تأكيد التعويض") } },
            dismissButton = { TextButton(onClick = { reimburseTx = null }) { Text("إلغاء") } },
        )
    }

    quickAction?.let { (type, partnerId) ->
        var amount by remember { mutableStateOf("") }
        var acc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        var note by remember { mutableStateOf("") }
        val title = when (type) {
            "CAPITAL" -> "تسجيل رأس مال معتمد (حقوق ملكية)"
            "WITHDRAWAL" -> "تسجيل مسحوبات شخصية (ليست مصروفاً)"
            else -> "تسجيل قرض من الشريك (التزام — ليس إيراداً)"
        }
        AlertDialog(
            onDismissRequest = { quickAction = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("المبلغ (ر.ي)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), acc) { acc = it }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("ملاحظات / مرجع") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    when (type) {
                        "CAPITAL" -> onRecordCapital(partnerId, amount, acc, note)
                        "WITHDRAWAL" -> onRecordWithdrawal(partnerId, amount, acc, note)
                        else -> onRecordLoan("الشريك #$partnerId", true, partnerId, "YER", amount, "1", acc, note)
                    }
                    quickAction = null
                }) { Text("ترحيل القيد") }
            },
            dismissButton = { TextButton(onClick = { quickAction = null }) { Text("إلغاء") } },
        )
    }
}
