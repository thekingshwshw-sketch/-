package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

data class ModuleTileItem(
    val route: String,
    val titleAr: String,
    val subtitleAr: String,
    val categoryAr: String,
    val icon: ImageVector,
    val accent: Color,
    val bg: Color,
)

@Composable
fun OperationsHubScreen(
    onOpenModule: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }

    val allModules = remember {
        listOf(
            ModuleTileItem("monthly_periods", "الحسابات الشهرية والإقفال", "إقفال الشهر، توزيع النقدية، وتخصيص ديون الأشهر السابقة", "التأسيس", Icons.Default.EventRepeat, SpiderBlue, SpiderInfoBg),
            ModuleTileItem("invoices", "الفواتير والسندات والطباعة", "3 قوالب (بيع/تحصيل/كشف) × 3 مقاسات (58mm/80mm/A4)", "المبيعات والمخزون", Icons.Default.Print, SpiderNavy, SpiderSurfaceAlt),
            ModuleTileItem("setup", "معالج الإعداد الأولي", "تأكيد الأرصدة الافتتاحية المجهولة وسياسة التقييم", "التأسيس", Icons.Default.AutoFixHigh, SpiderWarning, SpiderWarningBg),
            ModuleTileItem("sales", "المبيعات المباشرة", "بيع كروت التجزئة وفصل الإيراد عن التكلفة", "المبيعات والمخزون", Icons.Default.PointOfSale, SpiderSuccess, SpiderSuccessBg),
            ModuleTileItem("pos", "نقاط البيع والتصريف والجملة", "إدارة المحلات، تسليم التصريف، تأكيد البيع والتحصيل", "المبيعات والمخزون", Icons.Default.Storefront, SpiderBlue, SpiderInfoBg),
            ModuleTileItem("inventory", "إدارة المخزون وكتالوج الكروت", "دفعات الكروت، المخزون المستودعي، والمطابقة", "المبيعات والمخزون", Icons.Default.Inventory2, SpiderNavy, SpiderSurfaceAlt),
            ModuleTileItem("suppliers", "المشتريات والموردون", "دليل الموردين وتسجيل فواتير شراء الدفعات", "المبيعات والمخزون", Icons.Default.LocalShipping, Color(0xFF0E7490), Color(0xFFE0F2FE)),
            ModuleTileItem("cash", "الخزينة والمحافظ والتحويلات", "الصندوق، المحافظ، البنك، التحويل الداخلي، والجرد", "المالية والنقد", Icons.AutoMirrored.Filled.CompareArrows, Color(0xFF0284C7), SpiderInfoBg),
            ModuleTileItem("payables", "المصروفات والالتزامات والذمم", "الإيجار (25,000)، الكهرباء (20,000)، وسداد الفواتير", "المالية والنقد", Icons.Default.ReceiptLong, SpiderError, SpiderErrorBg),
            ModuleTileItem("currencies", "العملات وأسعار الصرف", "الريال اليمني والدولار وحفظ الأسعار التاريخية", "المالية والنقد", Icons.Default.CurrencyExchange, Color(0xFF7C3AED), Color(0xFFF3E8FF)),
            ModuleTileItem("assets", "الأصول الثابتة ومعدات الشبكة", "راوترات، ميكروتيك، سويتشات، كابلات، سيرفرات", "الأصول والشركاء", Icons.Default.Router, SpiderBlue, SpiderLightBlue),
            ModuleTileItem("partners", "الشركاء والتسويات والقروض", "الشريك 1 و2، تسوية ستارلينك ($52)، رأس المال والمسحوبات", "الأصول والشركاء", Icons.Default.Groups, Color(0xFF6D28D9), Color(0xFFEDE9FE)),
            ModuleTileItem("ai_assistant", "المساعد المحاسبي الذكي (AI)", "تحليل القيود، التفكير العميق، والبحث الحي عبر الويب", "الذكاء والتعليم", Icons.Default.AutoAwesome, SpiderCyan, Color(0xFFE0F7FF)),
            ModuleTileItem("academy", "أكاديمية المحاسبة للمبتدئين", "19 درساً مبسطاً منفصلاً عن بيانات الشبكة الفعلية", "الذكاء والتعليم", Icons.Default.School, SpiderSuccess, SpiderSuccessBg),
            ModuleTileItem("self_tests", "الاختبارات المحاسبية الذاتية", "تشغيل 10 اختبارات فعلية على قاعدة بيانات معزولة", "النظام", Icons.Default.FactCheck, SpiderNavy, SpiderSurfaceAlt),
            ModuleTileItem("settings_backup", "النسخ الاحتياطي والمزامنة والإعدادات", "نسخ JSON، فحص التوازن، خادم ذاتي اختياري", "النظام", Icons.Default.Backup, SpiderTextSecondary, SpiderSurfaceAlt),
        )
    }

    val filtered = remember(search) {
        if (search.isBlank()) allModules
        else allModules.filter {
            it.titleAr.contains(search, ignoreCase = true) ||
                it.subtitleAr.contains(search, ignoreCase = true) ||
                it.categoryAr.contains(search, ignoreCase = true)
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.categoryAr } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("operations_hub_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("مركز العمليات اليومية", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("جميع الوحدات متصلة بمحرك القيد المزدوج وقاعدة بيانات SQLite واحدة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().testTag("operations_search_input"),
                placeholder = { Text("ابحث عن وحدة أو عملية (مثل: ستارلينك، تصريف، إيجار)...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "بحث") },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "مسح")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
        }
        grouped.forEach { (category, itemsList) ->
            item(key = "cat_$category") {
                Text(
                    category,
                    style = MaterialTheme.typography.titleSmall,
                    color = SpiderBlue,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(itemsList, key = { it.route }) { item ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenModule(item.route) }
                        .testTag("module_tile_${item.route}"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(item.bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(item.icon, contentDescription = item.titleAr, tint = item.accent, modifier = Modifier.size(24.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.titleAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(item.subtitleAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.ChevronLeft, contentDescription = "فتح", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
