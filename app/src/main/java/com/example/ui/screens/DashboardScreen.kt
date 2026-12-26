package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.EntryStatus
import com.example.data.local.JournalEntryEntity
import com.example.domain.accounting.AccountingDashboardSnapshot
import com.example.domain.accounting.AlertSeverity
import com.example.domain.accounting.MoneyMath
import com.example.ui.components.KpiCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import kotlin.math.abs

@Composable
fun DashboardScreen(
    snapshot: AccountingDashboardSnapshot?,
    recentEntries: List<JournalEntryEntity>,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onNavigateModule: (String) -> Unit,
    onOpenAi: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_dashboard_bg_1798251480964)
    } else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("dashboard_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Hero Identity Banner
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                shape = RoundedCornerShape(22.dp),
                color = SpiderNavy,
                shadowElevation = 4.dp,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = R.drawable.img_dashboard_bg_1798251480964,
                        contentDescription = "خلفية سبايدر نت",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Subtle scrim for crisp Arabic contrast
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        SpiderNavy.copy(alpha = 0.25f),
                                        SpiderNavy.copy(alpha = 0.72f),
                                        SpiderNavy.copy(alpha = 0.92f),
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "SPIDER NET | سبايدر نت",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "النظام الذكي للإدارة المالية والمحاسبية",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SpiderCyanSoft,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("theme_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = "تبديل المظهر",
                                        tint = Color.White,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val balanced = snapshot?.balanceSheet?.isEquationBalanced ?: true
                            StatusPill(
                                text = if (balanced) "المعادلة متوازنة" else "خلل توازن!",
                                color = if (balanced) Color(0xFF4ADE80) else Color(0xFFFF8A80),
                                backgroundColor = Color.White.copy(alpha = 0.14f),
                                icon = if (balanced) Icons.Default.Verified else Icons.Default.Error,
                            )
                            StatusPill(
                                text = "محلي • دون إنترنت",
                                color = SpiderCyan,
                                backgroundColor = Color.White.copy(alpha = 0.12f),
                                icon = Icons.Default.CloudOff,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "تاريخ البدء: 2026-10-11  •  العملة الأساسية: ر.ي (YER)",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        // 2. Quick Actions Strip
        item {
            SectionHeader(title = "الوصول السريع للعمليات", subtitle = "كل عملية تولّد قيداً مزدوجاً متوازناً تلقائياً")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickActionChip("الحسابات الشهرية", Icons.Default.EventRepeat, SpiderBlue) { onNavigateModule("monthly_periods") }
                QuickActionChip("الفواتير والطباعة", Icons.Default.Print, SpiderNavy) { onNavigateModule("invoices") }
                QuickActionChip("إعداد أولي", Icons.Default.AutoFixHigh, SpiderWarning) { onNavigateModule("setup") }
                QuickActionChip("بيع كروت", Icons.Default.PointOfSale, SpiderSuccess) { onNavigateModule("sales") }
                QuickActionChip("نقاط البيع", Icons.Default.Storefront, SpiderBlue) { onNavigateModule("pos") }
                QuickActionChip("المخزون", Icons.Default.Inventory2, SpiderNavy) { onNavigateModule("inventory") }
                QuickActionChip("تحويل مالي", Icons.AutoMirrored.Filled.CompareArrows, Color(0xFF0E7490)) { onNavigateModule("cash") }
                QuickActionChip("سداد التزام", Icons.Default.ReceiptLong, SpiderError) { onNavigateModule("payables") }
                QuickActionChip("الشركاء", Icons.Default.Groups, Color(0xFF6D28D9)) { onNavigateModule("partners") }
                QuickActionChip("المساعد الذكي", Icons.Default.AutoAwesome, SpiderCyan) { onOpenAi() }
            }
        }

        // 3. Core Verified KPI Grid
        item {
            SectionHeader(title = "المؤشرات المالية الفعلية", subtitle = "مشتقة مباشرة من دفتر الأستاذ العام")
            if (snapshot == null) {
                Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            title = "الالتزامات غير المدفوعة",
                            value = MoneyMath.formatMoney(snapshot.knownUnpaidLiabilitiesMinor),
                            subtitle = "إيجار 25,000 + كهرباء 20,000",
                            icon = Icons.Default.ReceiptLong,
                            accentColor = SpiderWarning,
                            accentBg = SpiderWarningBg,
                            badgeText = if (snapshot.knownUnpaidLiabilitiesMinor > 0) "مستحق" else "مسدد",
                            modifier = Modifier.weight(1f).testTag("kpi_unpaid_liabilities"),
                            onClick = { onNavigateModule("payables") },
                        )
                        KpiCard(
                            title = "تسوية ستارلينك المعلقة",
                            value = if (snapshot.starlinkPendingYerMinor > 0) MoneyMath.formatMoney(snapshot.starlinkPendingYerMinor) else "تمت التسوية",
                            subtitle = if (snapshot.starlinkPendingUsdMinor > 0) "${MoneyMath.formatMoney(snapshot.starlinkPendingUsdMinor, "USD")} • غير مؤكد" else "لا توجد تسويات معلقة",
                            icon = Icons.Default.SatelliteAlt,
                            accentColor = SpiderBlue,
                            accentBg = SpiderInfoBg,
                            badgeText = if (snapshot.starlinkPendingYerMinor > 0) "معلق" else "مؤكد",
                            modifier = Modifier.weight(1f).testTag("kpi_starlink"),
                            onClick = { onNavigateModule("partners") },
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            title = "أرصدة افتتاحية غير مؤكدة",
                            value = "${snapshot.unconfirmedAccountsCount} حسابات",
                            subtitle = "لم تُحوّل إلى صفر تلقائياً",
                            icon = Icons.Default.HelpOutline,
                            accentColor = if (snapshot.unconfirmedAccountsCount > 0) SpiderError else SpiderSuccess,
                            accentBg = if (snapshot.unconfirmedAccountsCount > 0) SpiderErrorBg else SpiderSuccessBg,
                            modifier = Modifier.weight(1f).testTag("kpi_unconfirmed"),
                            onClick = { onNavigateModule("setup") },
                        )
                        KpiCard(
                            title = "المخزون والذمم",
                            value = "${snapshot.warehouseCardsQty + snapshot.consignedCardsQty} كرت",
                            subtitle = "مستودع: ${snapshot.warehouseCardsQty} • تصريف: ${snapshot.consignedCardsQty}",
                            icon = Icons.Default.Inventory2,
                            accentColor = SpiderSuccess,
                            accentBg = SpiderSuccessBg,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateModule("inventory") },
                        )
                    }
                }
            }
        }

        // 4. Live Balance Equation Chart
        if (snapshot != null) {
            item {
                AccountingEquationCard(snapshot)
            }
        }

        // 5. Active Alerts
        if (snapshot != null && snapshot.alerts.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "التنبيهات والملاحظات الرقابية (${snapshot.alerts.size})",
                    subtitle = "مراجعة فورية للبيانات المعلقة والفروقات",
                )
            }
            items(snapshot.alerts, key = { it.id }) { alert ->
                val (color, bg, icon) = when (alert.severity) {
                    AlertSeverity.CRITICAL -> Triple(SpiderError, SpiderErrorBg, Icons.Default.Error)
                    AlertSeverity.WARNING -> Triple(SpiderWarning, SpiderWarningBg, Icons.Default.WarningAmber)
                    AlertSeverity.INFO -> Triple(SpiderBlue, SpiderInfoBg, Icons.Default.Info)
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { alert.moduleRoute?.let(onNavigateModule) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, color.copy(alpha = 0.25f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(alert.titleAr, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(alert.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.ChevronLeft, contentDescription = "فتح", tint = color)
                    }
                }
            }
        }

        // 6. Recent Journal Entries Preview
        item {
            SectionHeader(
                title = "أحدث القيود المحاسبية",
                subtitle = "سجل غير قابل للحذف — التصحيح بالقيد العكسي فقط",
                actionLabel = "عرض الكل",
                onAction = { onNavigateModule("ledger") },
            )
        }
        items(recentEntries.take(5), key = { it.id }) { entry ->
            JournalEntryCompactCard(entry = entry, onClick = { onNavigateModule("ledger") })
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun AccountingEquationCard(snapshot: AccountingDashboardSnapshot) {
    val bs = snapshot.balanceSheet
    val inc = snapshot.incomeStatement
    val maxVal = maxOf(
        abs(bs.totalAssetsMinor),
        abs(bs.totalLiabilitiesMinor),
        abs(bs.totalEquityIncludingProfitMinor),
        abs(inc.totalRevenueMinor),
        abs(inc.totalOperatingExpensesMinor),
        100_00L,
    ).toFloat()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("ملخص المركز المالي والأداء", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("الأصول = الالتزامات + حقوق الملكية (شامل صافي الربح)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(
                    text = if (snapshot.trialBalance.isBalanced) "متوازن" else "فرق!",
                    color = if (snapshot.trialBalance.isBalanced) SpiderSuccess else SpiderError,
                    backgroundColor = if (snapshot.trialBalance.isBalanced) SpiderSuccessBg else SpiderErrorBg,
                )
            }

            // Visual horizontal bar chart via Canvas
            val bars = listOf(
                Triple("الإيرادات", inc.totalRevenueMinor, SpiderSuccess),
                Triple("المصروفات", inc.totalOperatingExpensesMinor, SpiderWarning),
                Triple("الالتزامات", bs.totalLiabilitiesMinor, SpiderError),
                Triple("الأصول", bs.totalAssetsMinor, SpiderBlue),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                bars.forEach { (label, minor, color) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(68.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Canvas(modifier = Modifier.weight(1f).height(12.dp)) {
                            drawRoundRect(
                                color = color.copy(alpha = 0.14f),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                size = size,
                            )
                            val fraction = (abs(minor).toFloat() / maxVal).coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                val barW = (size.width * fraction).coerceAtLeast(8.dp.toPx())
                                drawRoundRect(
                                    color = color,
                                    topLeft = Offset(size.width - barW, 0f),
                                    size = Size(barW, size.height),
                                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                )
                            }
                        }
                        Text(
                            MoneyMath.formatNumber(minor),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(74.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Text(
                "صافي الربح المحاسبي الحالي: ${MoneyMath.formatMoney(inc.netProfitMinor)}  •  تحصيل/نقد لا يساوي الربح",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun JournalEntryCompactCard(entry: JournalEntryEntity, onClick: () -> Unit) {
    val (statusLabel, statusColor, statusBg) = when (entry.status) {
        EntryStatus.PENDING_APPROVAL -> Triple("بانتظار الاعتماد", SpiderWarning, SpiderWarningBg)
        EntryStatus.REVERSED -> Triple("معكوس", SpiderError, SpiderErrorBg)
        else -> Triple("مرحّل", SpiderSuccess, SpiderSuccessBg)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SpiderLightBlue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.MenuBook, contentDescription = null, tint = SpiderBlue, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.descriptionAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.entryNumber, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• ${entry.entryDate}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(MoneyMath.formatMoney(entry.yerEquivalentMinor), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                StatusPill(statusLabel, statusColor, statusBg)
            }
        }
    }
}
