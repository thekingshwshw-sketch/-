package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.AiMode
import com.example.data.backup.BackupSummary
import com.example.data.education.AccountingAcademyData
import com.example.data.education.AccountingLesson
import com.example.data.local.SystemSettingEntity
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.SelfTestResult
import com.example.ui.AiUiState
import com.example.ui.components.InfoBanner
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import java.io.File

@Composable
fun AiAssistantScreen(
    aiState: AiUiState,
    onAsk: (AiMode, String) -> Unit,
    onReset: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var selectedMode by remember { mutableStateOf(AiMode.STANDARD) }
    var prompt by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current

    val suggestions = remember {
        listOf(
            "لخّص الوضع المالي الحالي وما هي الالتزامات المستحقة؟",
            "اشرح كيفية معالجة اشتراك ستارلينك (52 دولار) دون تكرار المصروف",
            "هل يجوز توزيع الأرباح الآن؟ وما الشروط الناقصة؟",
            "ابحث عن آخر أسعار باقات Starlink Residential/Roam بالدولار",
        )
    }

    Scaffold(
        topBar = if (onBack != null) {
            { ModuleTopBar("المساعد المحاسبي الذكي", "استشاري فقط — لا يعدّل الأرصدة تلقائياً", onBack) }
        } else {
            {}
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack == null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("المساعد المحاسبي الذكي", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("مدعوم ببيانات الدفتر الفعلية • استشاري ولا يرحّل قيوداً تلقائياً", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                InfoBanner("المحرك المحاسبي حتمي ومبني على قواعد محاسبية صارمة. الذكاء الاصطناعي يشرح ويحلل ويقترح فقط.", "INFO")
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("وضع التحليل:", style = MaterialTheme.typography.labelLarge)
                    AiMode.entries.forEach { mode ->
                        val isSel = selectedMode == mode
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { selectedMode = mode }.testTag("ai_mode_${mode.name}"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) SpiderLightBlue else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(if (isSel) 1.5.dp else 1.dp, if (isSel) SpiderBlue else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    when (mode) {
                                        AiMode.STANDARD -> Icons.Default.AutoAwesome
                                        AiMode.DEEP_THINKING -> Icons.Default.Psychology
                                        AiMode.WEB_SEARCH -> Icons.Default.TravelExplore
                                    },
                                    contentDescription = null,
                                    tint = if (isSel) SpiderBlue else SpiderTextSecondary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.labelAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = SpiderNavy)
                                    Text(mode.subtitleAr, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                RadioButton(selected = isSel, onClick = { selectedMode = mode })
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("اكتب سؤالك المحاسبي أو المالي...") },
                    modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input"),
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onAsk(selectedMode, prompt) },
                        enabled = aiState !is AiUiState.Loading,
                        modifier = Modifier.weight(1f).testTag("ai_send_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تحليل وإجابة")
                    }
                    if (aiState !is AiUiState.Idle) {
                        OutlinedButton(onClick = onReset) { Text("مسح") }
                    }
                }
            }

            item {
                Text("أسئلة مقترحة سريعة:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.forEach { q ->
                        AssistChip(
                            onClick = {
                                prompt = q
                                if (q.contains("ابحث")) selectedMode = AiMode.WEB_SEARCH
                                onAsk(if (q.contains("ابحث")) AiMode.WEB_SEARCH else selectedMode, q)
                            },
                            label = { Text(q, style = MaterialTheme.typography.bodySmall) },
                            leadingIcon = { Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                when (aiState) {
                    is AiUiState.Idle -> Unit
                    is AiUiState.Loading -> {
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, SpiderBlue.copy(alpha = 0.25f)), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Text(
                                    if (selectedMode == AiMode.DEEP_THINKING) "جاري التفكير والتدقيق المحاسبي العميق..."
                                    else "جاري تحليل بيانات الدفتر وصياغة الإجابة...",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                    is AiUiState.Streaming -> {
                        AiResponseCard(aiState.text, aiState.sources, streaming = true, onOpenUrl = { uriHandler.openUri(it) })
                    }
                    is AiUiState.Success -> {
                        AiResponseCard(aiState.text, aiState.sources, streaming = false, onOpenUrl = { uriHandler.openUri(it) })
                    }
                    is AiUiState.Error -> {
                        InfoBanner("خطأ في المساعد الذكي: ${aiState.message}", "ERROR")
                    }
                }
            }
        }
    }
}

@Composable
private fun AiResponseCard(
    text: String,
    sources: List<Pair<String, String>>,
    streaming: Boolean,
    onOpenUrl: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, SpiderCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = SpiderBlue, modifier = Modifier.size(18.dp))
                    Text("التحليل المحاسبي", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                if (streaming) StatusPill("يكتب الآن...", SpiderBlue, SpiderInfoBg)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (sources.isNotEmpty()) {
                HorizontalDivider()
                Text("مصادر البحث الحي (Google Search):", style = MaterialTheme.typography.labelLarge, color = SpiderBlue)
                sources.forEach { (title, uri) ->
                    TextButton(onClick = { onOpenUrl(uri) }, contentPadding = PaddingValues(0.dp)) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(title, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun AccountingAcademyScreen(onBack: () -> Unit) {
    var selectedLesson by remember { mutableStateOf<AccountingLesson?>(null) }
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_academy_banner_1798251468638) else null

    Scaffold(topBar = { ModuleTopBar("أكاديمية المحاسبة للمبتدئين", "أمثلة تعليمية منفصلة كلياً عن بياناتك الفعلية", onBack) }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Surface(shape = RoundedCornerShape(18.dp), color = SpiderNavy, modifier = Modifier.fillMaxWidth().height(150.dp)) {
                    Box {
                        AsyncImage(
                            model = R.drawable.img_academy_banner_1798251468638,
                            contentDescription = "أكاديمية سبايدر نت المحاسبية",
                            placeholder = previewPainter,
                            error = previewPainter,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(Color.Transparent, SpiderNavy.copy(alpha = 0.88f)))
                            )
                        )
                        Column(modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                            Text("تعلّم المحاسبة العملية لمزودي الإنترنت", style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                            Text("19 درساً مبسطاً بأمثلة معزولة عن الدفتر الفعلي", style = MaterialTheme.typography.bodySmall, color = SpiderCyanSoft)
                        }
                    }
                }
            }
            items(AccountingAcademyData.lessons, key = { it.id }) { lesson ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { selectedLesson = lesson },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(SpiderLightBlue), contentAlignment = Alignment.Center) {
                            Text("${lesson.number}", fontWeight = FontWeight.Bold, color = SpiderBlue)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lesson.titleAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(lesson.summaryAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(lesson.categoryAr, SpiderBlue, SpiderInfoBg)
                    }
                }
            }
        }
    }

    selectedLesson?.let { l ->
        AlertDialog(
            onDismissRequest = { selectedLesson = null },
            title = { Text("${l.number}. ${l.titleAr}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(l.explanationAr, style = MaterialTheme.typography.bodyMedium)
                    Surface(shape = RoundedCornerShape(10.dp), color = SpiderInfoBg, modifier = Modifier.fillMaxWidth()) {
                        Text(l.ispExampleAr, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp), color = SpiderNavy)
                    }
                    Surface(shape = RoundedCornerShape(10.dp), color = SpiderSuccessBg, modifier = Modifier.fillMaxWidth()) {
                        Text("القاعدة الذهبية: ${l.keyRuleAr}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(10.dp), color = SpiderSuccess)
                    }
                }
            },
            confirmButton = { Button(onClick = { selectedLesson = null }) { Text("فهمت") } },
        )
    }
}

@Composable
fun BackupAndSettingsScreen(
    settings: List<SystemSettingEntity>,
    backups: List<File>,
    lastSummary: BackupSummary?,
    isOnline: Boolean,
    onCreateBackup: () -> Unit,
    onVerifyBackup: (File) -> Unit,
    onSaveServerUrl: (String) -> Unit,
    onBack: () -> Unit,
) {
    val savedUrl = remember(settings) { settings.firstOrNull { it.key == AccountingEngine.SETTING_SERVER_URL }?.value.orEmpty() }
    var serverUrl by remember(savedUrl) { mutableStateOf(savedUrl) }

    Scaffold(topBar = { ModuleTopBar("النسخ الاحتياطي والمزامنة والإعدادات", "العمل الكامل دون إنترنت (Offline-First)", onBack) }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                InfoBanner(
                    "حالة الاتصال الحالية: ${if (isOnline) "متصل بالإنترنت (جاهز للمساعد الذكي)" else "دون إنترنت — النظام المحاسبي يعمل بالكامل محلياً"}.",
                    if (isOnline) "SUCCESS" else "INFO",
                )
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("النسخ الاحتياطي المحلي (JSON)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("يتم تضمين كافة الحسابات والقيود والأرصدة وفحص توازن المدين والدائن.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = onCreateBackup, modifier = Modifier.fillMaxWidth().testTag("create_backup_button")) {
                            Icon(Icons.Default.Backup, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("إنشاء نسخة احتياطية الآن")
                        }
                        if (lastSummary != null) {
                            Text("آخر نسخة: ${lastSummary.fileName} (${lastSummary.entriesCount} قيد، ${lastSummary.sizeBytes} بايت)", style = MaterialTheme.typography.labelMedium, color = SpiderSuccess)
                        }
                    }
                }
            }
            if (backups.isNotEmpty()) {
                item { Text("النسخ المحفوظة (${backups.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(backups, key = { it.name }) { file ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("${file.length()} بايت", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { onVerifyBackup(file) }) { Text("فحص التوازن") }
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("المزامنة السحابية الاختيارية (Self-Hosted VPS)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("الخادم السحابي اختياري بالكامل ولا يُلزم باشتراكات مدفوعة. (ملاحظة: استضافة VPS والدومين وشهادة SSL ليست مجانية وتُدار بشكل مستقل).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = { Text("رابط API (HTTPS) اختياري") },
                            placeholder = { Text("https://erp.example.com/api/v1") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Button(onClick = { onSaveServerUrl(serverUrl) }, modifier = Modifier.fillMaxWidth()) { Text("حفظ إعدادات المزامنة") }
                    }
                }
            }
        }
    }
}

@Composable
fun SelfTestsScreen(
    results: List<SelfTestResult>,
    isRunning: Boolean,
    onRunTests: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(topBar = { ModuleTopBar("الاختبارات المحاسبية الذاتية", "تعمل على قاعدة بيانات معزولة دون المساس بسجلاتك", onBack) }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Button(
                    onClick = onRunTests,
                    enabled = !isRunning,
                    modifier = Modifier.fillMaxWidth().testTag("run_self_tests_button"),
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                    } else {
                        Icon(Icons.Default.FactCheck, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (isRunning) "جاري تنفيذ الاختبارات..." else "تشغيل حزمة الاختبارات (10 اختبارات)")
                }
            }
            if (results.isNotEmpty()) {
                val passCount = results.count { it.passed }
                item {
                    InfoBanner(
                        "النتيجة الفعلية: نجح $passCount من ${results.size} اختبار محاسبي.",
                        if (passCount == results.size) "SUCCESS" else "ERROR",
                    )
                }
                items(results, key = { it.testId }) { r ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, (if (r.passed) SpiderSuccess else SpiderError).copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${r.testId}: ${r.titleAr}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(
                                    if (r.passed) "ناجح" else "فشل",
                                    if (r.passed) SpiderSuccess else SpiderError,
                                    if (r.passed) SpiderSuccessBg else SpiderErrorBg,
                                )
                            }
                            Text("المتوقع: ${r.expectedAr}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("الفعلي: ${r.actualAr}", style = MaterialTheme.typography.labelMedium, color = if (r.passed) SpiderSuccess else SpiderError)
                        }
                    }
                }
            }
        }
    }
}
