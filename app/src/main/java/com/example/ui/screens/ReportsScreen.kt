package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AuditLogEntity
import com.example.domain.accounting.AccountingDashboardSnapshot
import com.example.domain.accounting.MoneyMath
import com.example.ui.components.InfoBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportsScreen(
    snapshot: AccountingDashboardSnapshot?,
    auditLogs: List<AuditLogEntity>,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("قائمة الدخل", "الميزانية", "التدفق النقدي", "توزيع الأرباح", "التدقيق والتشخيص")

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp, start = 16.dp, end = 16.dp)) {
                Text("التقارير والقوائم المالية", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("تُولد آلياً وحصراً من قيود الأستاذ العام المعتمدة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(title, maxLines = 1) },
                            modifier = Modifier.testTag("reports_tab_$idx"),
                        )
                    }
                }
            }
        }

        if (snapshot == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }

        when (selectedTab) {
            0 -> { // Income Statement
                val inc = snapshot.incomeStatement
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (inc.hasUnconfirmedInventoryCosts) {
                        item { InfoBanner("تنبيه: توجد دفعات مخزون بتكلفة شراء غير مؤكدة — لم تُستنتج التكلفة من سعر البيع.", "WARNING") }
                    }
                    item {
                        StatementCard("الإيرادات المعترف بها") {
                            StatementRow("مبيعات الكروت المباشرة", MoneyMath.formatMoney(inc.directSalesMinor))
                            StatementRow("مبيعات الجملة والتصريف المؤكد", MoneyMath.formatMoney(inc.wholesaleSalesMinor))
                            StatementRow("إيرادات تشغيلية أخرى", MoneyMath.formatMoney(inc.otherRevenueMinor))
                            HorizontalDivider()
                            StatementRow("إجمالي الإيرادات", MoneyMath.formatMoney(inc.totalRevenueMinor), bold = true, valueColor = SpiderSuccess)
                        }
                    }
                    item {
                        StatementCard("تكلفة المبيعات ومجمل الربح") {
                            StatementRow("تكلفة الكروت المباعة (COGS)", MoneyMath.formatMoney(inc.cogsMinor))
                            HorizontalDivider()
                            StatementRow("مجمل الربح", MoneyMath.formatMoney(inc.grossProfitMinor), bold = true)
                        }
                    }
                    item {
                        StatementCard("المصروفات التشغيلية") {
                            if (inc.expenseItems.isEmpty()) {
                                Text("لا توجد مصروفات تشغيلية مسجلة.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                inc.expenseItems.forEach { s ->
                                    StatementRow(s.account.nameAr, MoneyMath.formatMoney(s.balanceMinor))
                                }
                            }
                            HorizontalDivider()
                            StatementRow("إجمالي المصروفات التشغيلية", MoneyMath.formatMoney(inc.totalOperatingExpensesMinor), bold = true, valueColor = SpiderWarning)
                        }
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (inc.netProfitMinor >= 0) SpiderNavy else SpiderErrorBg,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "صافي الربح / (الخسارة) المحاسبية",
                                    color = if (inc.netProfitMinor >= 0) Color.White else SpiderError,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    MoneyMath.formatMoney(inc.netProfitMinor),
                                    color = if (inc.netProfitMinor >= 0) SpiderCyan else SpiderError,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            1 -> { // Balance Sheet
                val bs = snapshot.balanceSheet
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        InfoBanner(
                            text = if (bs.isEquationBalanced) "المعادلة المحاسبية متحققة: الأصول = الالتزامات + حقوق الملكية."
                            else "فرق في المعادلة: ${MoneyMath.formatMoney(bs.equationDifferenceMinor)}",
                            tone = if (bs.isEquationBalanced) "SUCCESS" else "ERROR",
                        )
                    }
                    if (bs.hasUnknownOpeningBalances) {
                        item { InfoBanner("بعض الأرصدة الافتتاحية غير مؤكدة بعد (مميزة في دليل الحسابات).", "WARNING") }
                    }
                    item {
                        StatementCard("الأصول (Assets)") {
                            bs.assets.forEach { StatementRow(it.account.nameAr + if (it.account.isUnknownOpening) " *" else "", MoneyMath.formatMoney(it.balanceMinor)) }
                            HorizontalDivider()
                            StatementRow("إجمالي الأصول", MoneyMath.formatMoney(bs.totalAssetsMinor), bold = true, valueColor = SpiderBlue)
                        }
                    }
                    item {
                        StatementCard("الالتزامات (Liabilities)") {
                            bs.liabilities.forEach { StatementRow(it.account.nameAr, MoneyMath.formatMoney(it.balanceMinor)) }
                            HorizontalDivider()
                            StatementRow("إجمالي الالتزامات", MoneyMath.formatMoney(bs.totalLiabilitiesMinor), bold = true, valueColor = SpiderError)
                        }
                    }
                    item {
                        StatementCard("حقوق الملكية (Equity)") {
                            bs.equity.forEach { StatementRow(it.account.nameAr, MoneyMath.formatMoney(it.balanceMinor)) }
                            StatementRow("صافي ربح / (خسارة) الفترة", MoneyMath.formatMoney(bs.currentPeriodNetProfitMinor))
                            HorizontalDivider()
                            StatementRow("إجمالي حقوق الملكية", MoneyMath.formatMoney(bs.totalEquityIncludingProfitMinor), bold = true, valueColor = SpiderNavy)
                        }
                    }
                }
            }

            2 -> { // Cash Flow
                val cf = snapshot.cashFlow
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (cf.hasUnconfirmedCashOpening) {
                        item { InfoBanner("الأرصدة الافتتاحية للصندوق والمحافظ والبنك غير مؤكدة — الحركات أدناه تعكس المسجل فعلياً فقط.", "WARNING") }
                    }
                    item {
                        StatementCard("ملخص التدفقات النقدية المسجلة") {
                            StatementRow("إجمالي التدفقات الداخلة (تحصيل/تمويل)", MoneyMath.formatMoney(cf.cashInflowsMinor), valueColor = SpiderSuccess)
                            StatementRow("إجمالي التدفقات الخارجة (مدفوعات/سحب)", MoneyMath.formatMoney(cf.cashOutflowsMinor), valueColor = SpiderError)
                            HorizontalDivider()
                            StatementRow("صافي الحركة النقدية", MoneyMath.formatMoney(cf.netCashMovementMinor), bold = true)
                        }
                    }
                    item {
                        InfoBanner("تنبيه محاسبي: الرصيد النقدي ≠ صافي الربح المحاسبي. قد توجد أرباح غير محصلة أو قروض نقدية لا تعد أرباحاً.", "INFO")
                    }
                }
            }

            3 -> { // Profit & Distribution Engine
                val d = snapshot.distribution
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        InfoBanner(
                            text = if (d.isDistributionAllowed) "البيانات مكتملة ومطابقة — يمكن اقتراح التوزيع (يتطلب اعتماداً يدوياً)."
                            else "التوزيع محظور حالياً لحماية الشركاء حتى استكمال المتطلبات التالية.",
                            tone = if (d.isDistributionAllowed) "SUCCESS" else "WARNING",
                        )
                    }
                    if (d.blockingReasonsAr.isNotEmpty()) {
                        item {
                            StatementCard("أسباب إيقاف التوزيع التلقائي") {
                                d.blockingReasonsAr.forEach { reason ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                        Icon(Icons.Default.Block, contentDescription = null, tint = SpiderError, modifier = Modifier.size(16.dp))
                                        Text(reason, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        StatementCard("مسار احتساب الأرباح والتوزيع (50% / 50%)") {
                            StatementRow("المبيعات المعترف بها", MoneyMath.formatMoney(d.recognizedRevenueMinor))
                            StatementRow("(-) تكلفة المبيعات", MoneyMath.formatMoney(d.cogsMinor))
                            StatementRow("مجمل الربح", MoneyMath.formatMoney(d.grossProfitMinor), bold = true)
                            StatementRow("(-) المصروفات التشغيلية", MoneyMath.formatMoney(d.operatingExpensesMinor))
                            StatementRow("صافي الربح المحاسبي", MoneyMath.formatMoney(d.netAccountingProfitMinor), bold = true)
                            StatementRow("(-) الاحتياطي الإلزامي (10%)", MoneyMath.formatMoney(d.requiredReservesMinor))
                            HorizontalDivider()
                            StatementRow("القابل للتوزيع المقترح", MoneyMath.formatMoney(d.proposedDistributableMinor), bold = true, valueColor = SpiderSuccess)
                            StatementRow("حصة الشريك الأول (50%)", MoneyMath.formatMoney(d.partner1ShareMinor))
                            StatementRow("حصة الشريك الثاني (50%)", MoneyMath.formatMoney(d.partner2ShareMinor))
                        }
                    }
                }
            }

            4 -> { // Diagnostics & Audit Trail
                val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text("فحوصات سلامة النظام", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    items(snapshot.diagnostics, key = { it.id }) { check ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, (if (check.passed) SpiderSuccess else SpiderWarning).copy(alpha = 0.3f)),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    if (check.passed) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = if (check.passed) SpiderSuccess else SpiderWarning,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(check.titleAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(check.detailAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(
                                    if (check.passed) "سليم" else "انتباه",
                                    if (check.passed) SpiderSuccess else SpiderWarning,
                                    if (check.passed) SpiderSuccessBg else SpiderWarningBg,
                                )
                            }
                        }
                    }
                    item { Text("سجل التدقيق التاريخي (${auditLogs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
                    items(auditLogs.take(40), key = { it.id }) { log ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(log.action, style = MaterialTheme.typography.labelSmall, color = SpiderBlue)
                                    Text(fmt.format(Date(log.timestamp)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(log.summaryAr, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                if (log.details.isNotBlank()) {
                                    Text(log.details, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatementCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = SpiderNavy, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun StatementRow(label: String, value: String, bold: Boolean = false, valueColor: Color? = null) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (bold) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}
