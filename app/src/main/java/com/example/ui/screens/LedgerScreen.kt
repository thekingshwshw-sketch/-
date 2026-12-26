package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.EntryStatus
import com.example.data.local.JournalEntryEntity
import com.example.domain.accounting.AccountingDashboardSnapshot
import com.example.domain.accounting.GeneralLedgerRow
import com.example.domain.accounting.MoneyMath
import com.example.ui.components.EmptyModuleState
import com.example.ui.components.InfoBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun LedgerScreen(
    snapshot: AccountingDashboardSnapshot?,
    entries: List<JournalEntryEntity>,
    accounts: List<AccountEntity>,
    selectedGlAccount: String,
    glRows: List<GeneralLedgerRow>,
    onSelectGlAccount: (String) -> Unit,
    onReverseEntry: (Long, String) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var reversingEntry by remember { mutableStateOf<JournalEntryEntity?>(null) }

    val tabs = listOf("قيود اليومية", "دليل الحسابات", "ميزان المراجعة", "الأستاذ العام")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp, start = 16.dp, end = 16.dp)) {
                Text("الدفتر المحاسبي المزدوج", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("لا يُحذف أي قيد مرحّل — التصحيح عبر قيد عكسي موثق فقط", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("ledger_tab_$idx"),
                        )
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                val filtered = remember(entries, search) {
                    if (search.isBlank()) entries
                    else entries.filter {
                        it.descriptionAr.contains(search, true) ||
                            it.entryNumber.contains(search, true) ||
                            it.sourceModule.contains(search, true)
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            placeholder = { Text("ابحث برقم القيد أو الوصف...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "بحث") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                    if (filtered.isEmpty()) {
                        item { EmptyModuleState(Icons.Default.MenuBook, "لا توجد قيود مطابقة", "جرّب البحث بعبارة أخرى.") }
                    } else {
                        items(filtered, key = { it.id }) { entry ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(entry.entryNumber, style = MaterialTheme.typography.labelSmall, color = SpiderBlue)
                                        val (lbl, col, bg) = when (entry.status) {
                                            EntryStatus.PENDING_APPROVAL -> Triple("بانتظار الاعتماد", SpiderWarning, SpiderWarningBg)
                                            EntryStatus.REVERSED -> Triple("معكوس", SpiderError, SpiderErrorBg)
                                            else -> Triple("مرحّل ومتوازن", SpiderSuccess, SpiderSuccessBg)
                                        }
                                        StatusPill(lbl, col, bg)
                                    }
                                    Text(entry.descriptionAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column {
                                            Text("المعادل بالريال: ${MoneyMath.formatMoney(entry.yerEquivalentMinor)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            if (entry.currency != "YER") {
                                                Text(
                                                    "الأصل: ${MoneyMath.formatMoney(entry.originalAmountMinor, entry.currency)} • سعر تاريخي: ${entry.exchangeRateStr}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = SpiderBlue,
                                                )
                                            }
                                        }
                                        Text(entry.entryDate, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (entry.notes.isNotBlank()) {
                                        Text(entry.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (entry.status == EntryStatus.POSTED && entry.reversalOfEntryId == null) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            TextButton(onClick = { reversingEntry = entry }) {
                                                Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("إنشاء قيد عكسي")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                val grouped = remember(snapshot?.accountSummaries ?: accounts) {
                    snapshot?.accountSummaries?.groupBy { it.account.type }.orEmpty()
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        InfoBanner("الأرصدة الافتتاحية المجهولة مميّزة بوسم (غير مؤكد) ولا تُفترض صفراً حتى التحقق الفعلي.", "INFO")
                    }
                    grouped.forEach { (type, list) ->
                        val typeAr = when (type) {
                            "ASSET" -> "الأصول (1xxx)"
                            "LIABILITY" -> "الالتزامات (2xxx)"
                            "EQUITY" -> "حقوق الملكية (3xxx)"
                            "REVENUE" -> "الإيرادات (4xxx)"
                            else -> "المصروفات (5xxx)"
                        }
                        item(key = "acc_hdr_$type") {
                            Text(typeAr, style = MaterialTheme.typography.titleMedium, color = SpiderBlue, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                        }
                        items(list, key = { it.account.code }) { summary ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectGlAccount(summary.account.code)
                                        selectedTab = 3
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(summary.account.code, style = MaterialTheme.typography.labelSmall, color = SpiderBlue, modifier = Modifier.width(42.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(summary.account.nameAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        if (summary.account.isUnknownOpening) {
                                            Text("الرصيد الافتتاحي غير مؤكد", style = MaterialTheme.typography.labelMedium, color = SpiderWarning)
                                        }
                                    }
                                    Text(
                                        MoneyMath.formatMoney(summary.balanceMinor),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (summary.balanceMinor < 0) SpiderError else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                val tb = snapshot?.trialBalance
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (tb != null) {
                        item {
                            InfoBanner(
                                text = if (tb.isBalanced) "ميزان المراجعة متوازن بالكامل: إجمالي المدين (${MoneyMath.formatMoney(tb.totalDebitsMinor)}) = إجمالي الدائن (${MoneyMath.formatMoney(tb.totalCreditsMinor)})."
                                else "تحذير: فرق في ميزان المراجعة بقيمة ${MoneyMath.formatMoney(tb.differenceMinor)}.",
                                tone = if (tb.isBalanced) "SUCCESS" else "ERROR",
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SpiderNavy, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text("الحساب", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1.4f))
                                Text("مدين", color = SpiderCyanSoft, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.8f))
                                Text("دائن", color = SpiderCyanSoft, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.8f))
                            }
                        }
                        items(tb.rows, key = { it.accountCode }) { row ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1.4f)) {
                                        Text("${row.accountCode} - ${row.accountNameAr}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        if (row.isUnknownOpening) {
                                            Text("افتتاحي غير مؤكد", style = MaterialTheme.typography.labelMedium, color = SpiderWarning)
                                        }
                                    }
                                    Text(MoneyMath.formatNumber(row.debitBalanceMinor), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.8f))
                                    Text(MoneyMath.formatNumber(row.creditBalanceMinor), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.8f))
                                }
                            }
                        }
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SpiderLightBlue,
                                border = BorderStroke(1.dp, SpiderBlue.copy(alpha = 0.3f)),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text("الإجمالي", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f))
                                    Text(MoneyMath.formatNumber(tb.totalDebitsMinor), fontWeight = FontWeight.Bold, color = SpiderBlue, modifier = Modifier.weight(0.8f))
                                    Text(MoneyMath.formatNumber(tb.totalCreditsMinor), fontWeight = FontWeight.Bold, color = SpiderBlue, modifier = Modifier.weight(0.8f))
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text("اختر الحساب لعرض حركاته ورصيده التراكمي:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            accounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedGlAccount == acc.code,
                                    onClick = { onSelectGlAccount(acc.code) },
                                    label = { Text("${acc.code} ${acc.nameAr}", maxLines = 1) },
                                )
                            }
                        }
                    }
                    if (glRows.isEmpty()) {
                        item { EmptyModuleState(Icons.Default.AccountBalance, "لا توجد حركات بعد", "هذا الحساب لا يحتوي على قيود مرحلة حتى الآن.") }
                    } else {
                        items(glRows, key = { "${it.entryId}_${it.debitMinor}_${it.creditMinor}" }) { row ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(row.entryNumber, style = MaterialTheme.typography.labelSmall, color = SpiderBlue)
                                        Text(row.entryDate, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(row.descriptionAr, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("مدين: ${MoneyMath.formatNumber(row.debitMinor)}", style = MaterialTheme.typography.labelMedium, color = SpiderSuccess)
                                        Text("دائن: ${MoneyMath.formatNumber(row.creditMinor)}", style = MaterialTheme.typography.labelMedium, color = SpiderWarning)
                                        Text("الرصيد: ${MoneyMath.formatMoney(row.runningBalanceMinor)}", style = MaterialTheme.typography.labelLarge, color = SpiderNavy)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reversingEntry?.let { entry ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reversingEntry = null },
            title = { Text("إنشاء قيد عكسي") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("سيُنشئ النظام قيداً معاكساً متوازناً للقيد ${entry.entryNumber} دون حذف السجل الأصلي.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("سبب العكس (إلزامي)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReverseEntry(entry.id, reason)
                    reversingEntry = null
                }) { Text("تنفيذ العكس") }
            },
            dismissButton = {
                TextButton(onClick = { reversingEntry = null }) { Text("إلغاء") }
            },
        )
    }
}
