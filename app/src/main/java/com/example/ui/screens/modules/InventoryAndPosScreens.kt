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
import com.example.domain.accounting.PosStatementSummary
import com.example.ui.components.AccountPickerChips
import com.example.ui.components.EmptyModuleState
import com.example.ui.components.InfoBanner
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun InventoryAndSuppliersScreen(
    products: List<CardProductEntity>,
    suppliers: List<SupplierEntity>,
    batches: List<InventoryBatchEntity>,
    movements: List<InventoryMovementEntity>,
    onAddProduct: (String, String, String, String, String) -> Unit,
    onAddSupplier: (String, String, String) -> Unit,
    onPurchaseBatch: (Long, String, String, String, Boolean, String?, Long?, String) -> Unit,
    onBack: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("الدفعات والمخزون", "كتالوج الكروت", "الموردون", "سجل الحركة")

    Scaffold(
        topBar = { ModuleTopBar("المخزون والمشتريات والموردون", "فصل المستودع عن التصريف — منع المخزون السالب", onBack) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)) {
            PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabs.forEachIndexed { idx, label ->
                    Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label) })
                }
            }

            when (selectedTab) {
                0 -> {
                    var selectedProductId by remember(products) { mutableStateOf(products.firstOrNull()?.id ?: 0L) }
                    var batchCode by remember { mutableStateOf("") }
                    var qty by remember { mutableStateOf("") }
                    var cost by remember { mutableStateOf("") }
                    var costConfirmed by remember { mutableStateOf(true) }
                    var payMode by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
                    var notes by remember { mutableStateOf("") }

                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            if (products.isEmpty()) {
                                InfoBanner("أضف فئة كرت أولاً من تبويب (كتالوج الكروت) لتتمكن من تسجيل دفعات الشراء.", "WARNING")
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("استلام / شراء دفعة كروت جديدة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            products.forEach { p ->
                                                FilterChip(
                                                    selected = selectedProductId == p.id,
                                                    onClick = { selectedProductId = p.id },
                                                    label = { Text(p.nameAr) },
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = batchCode, onValueChange = { batchCode = it }, label = { Text("رمز الدفعة") }, modifier = Modifier.weight(1f), singleLine = true)
                                            OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("الكمية") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), singleLine = true)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Checkbox(checked = costConfirmed, onCheckedChange = { costConfirmed = it })
                                            Text("تكلفة الشراء الفعلية مؤكدة وموثقة", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (costConfirmed) {
                                            OutlinedTextField(
                                                value = cost,
                                                onValueChange = { cost = it },
                                                label = { Text("إجمالي تكلفة الدفعة (ر.ي)") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true,
                                            )
                                            AccountPickerChips(
                                                listOf(AccountCodes.CASH_MAIN to "نقدي", AccountCodes.WALLET_MAIN to "محفظة", AccountCodes.SUPPLIER_PAYABLES to "آجل مورد"),
                                                payMode,
                                            ) { payMode = it }
                                        } else {
                                            InfoBanner("لن تُحتسب تكلفة مبيعات أو قيمة مخزون وهمية حتى تأكيد التكلفة الحقيقية.", "INFO")
                                        }
                                        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات / مرجع") }, modifier = Modifier.fillMaxWidth())
                                        Button(
                                            onClick = {
                                                onPurchaseBatch(
                                                    selectedProductId,
                                                    batchCode,
                                                    qty,
                                                    cost,
                                                    costConfirmed,
                                                    if (payMode == AccountCodes.SUPPLIER_PAYABLES) null else payMode,
                                                    suppliers.firstOrNull()?.id,
                                                    notes,
                                                )
                                                batchCode = ""; qty = ""; cost = ""; notes = ""
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("حفظ الدفعة") }
                                    }
                                }
                            }
                        }
                        if (batches.isEmpty()) {
                            item { EmptyModuleState(Icons.Default.Inventory2, "لا توجد دفعات مخزون مؤكدة", "الكميات الافتتاحية غير مؤكدة حتى يتم إدخالها.") }
                        } else {
                            items(batches, key = { it.id }) { b ->
                                val prodName = products.firstOrNull { it.id == b.productId }?.nameAr ?: "فئة #${b.productId}"
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("${b.batchCode} — $prodName", fontWeight = FontWeight.Bold)
                                            StatusPill(
                                                if (b.costConfirmed) "تكلفة مؤكدة" else "تكلفة غير مؤكدة",
                                                if (b.costConfirmed) SpiderSuccess else SpiderWarning,
                                                if (b.costConfirmed) SpiderSuccessBg else SpiderWarningBg,
                                            )
                                        }
                                        Text(
                                            "مستودع: ${b.remainingQty} | تصريف: ${b.consignedQty} | مباع تجزئة: ${b.soldRetailQty} | جملة: ${b.soldWholesaleQty}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            if (b.costConfirmed && b.unitCostMinor != null) "تكلفة الوحدة: ${MoneyMath.formatMoney(b.unitCostMinor)}" else "تكلفة الوحدة: غير مؤكدة",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = SpiderBlue,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    var name by remember { mutableStateOf("") }
                    var denom by remember { mutableStateOf("") }
                    var salePrice by remember { mutableStateOf("") }
                    var quota by remember { mutableStateOf("") }
                    var validity by remember { mutableStateOf("") }

                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("إضافة فئة كرت جديدة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الفئة (مثال: باقة 500 ريال)") }, modifier = Modifier.fillMaxWidth())
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(value = denom, onValueChange = { denom = it }, label = { Text("القيمة الاسمية") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                        OutlinedTextField(value = salePrice, onValueChange = { salePrice = it }, label = { Text("سعر البيع الافتراضي") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(value = quota, onValueChange = { quota = it }, label = { Text("الحجم (مثال: 5GB)") }, modifier = Modifier.weight(1f))
                                        OutlinedTextField(value = validity, onValueChange = { validity = it }, label = { Text("الصلاحية (مثال: 7 أيام)") }, modifier = Modifier.weight(1f))
                                    }
                                    Button(onClick = { onAddProduct(name, denom, salePrice, quota, validity); name = ""; denom = ""; salePrice = ""; quota = ""; validity = "" }, modifier = Modifier.fillMaxWidth()) {
                                        Text("إضافة للكتالوج")
                                    }
                                }
                            }
                        }
                        items(products, key = { it.id }) { p ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text(p.nameAr, fontWeight = FontWeight.Bold)
                                        Text("${p.dataQuota} • ${p.validity}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(MoneyMath.formatMoney(p.denominationMinor), color = SpiderBlue, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    var sName by remember { mutableStateOf("") }
                    var sPhone by remember { mutableStateOf("") }
                    var sNotes by remember { mutableStateOf("") }
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("إضافة مورد جديد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(value = sName, onValueChange = { sName = it }, label = { Text("اسم المورد") }, modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(value = sPhone, onValueChange = { sPhone = it }, label = { Text("رقم الهاتف") }, modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(value = sNotes, onValueChange = { sNotes = it }, label = { Text("ملاحظات") }, modifier = Modifier.fillMaxWidth())
                                    Button(onClick = { onAddSupplier(sName, sPhone, sNotes); sName = ""; sPhone = ""; sNotes = "" }, modifier = Modifier.fillMaxWidth()) { Text("حفظ المورد") }
                                }
                            }
                        }
                        if (suppliers.isEmpty()) {
                            item { EmptyModuleState(Icons.Default.LocalShipping, "لا يوجد موردون مسجلون بعد", "أضف الموردين الفعليين عند التحقق من هوياتهم.") }
                        } else {
                            items(suppliers, key = { it.id }) { s ->
                                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(s.nameAr, fontWeight = FontWeight.Bold)
                                        Text(s.phone.ifBlank { "بدون هاتف" }, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (movements.isEmpty()) {
                            item { EmptyModuleState(Icons.Default.History, "لا توجد حركات مخزنية", "ستظهر هنا كافة حركات الشراء والبيع والتصريف والمرتجعات.") }
                        } else {
                            items(movements, key = { it.id }) { m ->
                                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            Text(m.movementType, style = MaterialTheme.typography.labelSmall, color = SpiderBlue)
                                            Text("دفعة #${m.batchId} • ${m.date}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text("${m.quantity} كرت", fontWeight = FontWeight.Bold)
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

@Composable
fun DirectSalesScreen(
    batches: List<InventoryBatchEntity>,
    products: List<CardProductEntity>,
    onSell: (Long, String, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    val availableBatches = remember(batches) { batches.filter { it.remainingQty > 0 } }
    var selectedBatchId by remember(availableBatches) { mutableStateOf(availableBatches.firstOrNull()?.id ?: 0L) }
    var qty by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var accountCode by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
    var notes by remember { mutableStateOf("") }

    Scaffold(topBar = { ModuleTopBar("المبيعات المباشرة (تجزئة)", "يمنع البيع الزائد عن رصيد الدفعة", onBack) }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                if (availableBatches.isEmpty()) {
                    InfoBanner("لا توجد دفعات متوفرة بالمستودع حالياً. أضف دفعة شراء من شاشة المخزون أولاً.", "WARNING")
                } else {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("تسجيل بيع مباشر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                availableBatches.forEach { b ->
                                    val pName = products.firstOrNull { it.id == b.productId }?.nameAr ?: b.batchCode
                                    FilterChip(selected = selectedBatchId == b.id, onClick = { selectedBatchId = b.id }, label = { Text("$pName (${b.remainingQty})") })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("الكمية") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("إجمالي البيع (ر.ي)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            }
                            Text("حساب التحصيل:", style = MaterialTheme.typography.labelLarge)
                            AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), accountCode) { accountCode = it }
                            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") }, modifier = Modifier.fillMaxWidth())
                            Button(onClick = { onSell(selectedBatchId, qty, amount, accountCode, notes); qty = ""; amount = ""; notes = "" }, modifier = Modifier.fillMaxWidth().testTag("direct_sale_submit")) {
                                Text("تسجيل البيع وترحيل القيد")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PosManagementScreen(
    posLocations: List<PosLocationEntity>,
    statements: List<PosStatementSummary>,
    batches: List<InventoryBatchEntity>,
    onAddPos: (String, String, String, String, String) -> Unit,
    onDeliverConsignment: (Long, Long, String, String) -> Unit,
    onConfirmConsignmentSale: (Long, Long, String, String, String) -> Unit,
    onReturnConsignment: (Long, Long, String, String) -> Unit,
    onWholesaleSale: (Long, Long, String, String, String) -> Unit,
    onCollect: (Long, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<Pair<PosLocationEntity, String>?>(null) }

    Scaffold(
        topBar = { ModuleTopBar("نقاط البيع والتصريف والجملة", "تسليم التصريف لا يولّد إيراداً حتى تأكيد البيع", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Default.AddBusiness, contentDescription = null) },
                text = { Text("نقطة بيع") },
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                InfoBanner("التحصيل من نقطة البيع يخفض الذمم المدينة ولا ينشئ إيراداً جديداً. التصريف يبقى مملوكاً للشركة حتى تأكيد البيع.", "INFO")
            }
            if (posLocations.isEmpty()) {
                item {
                    EmptyModuleState(Icons.Default.Storefront, "لا توجد نقاط بيع مسجلة", "أضف نقاط البيع الفعلية (بالجملة أو بالتصريف) لمتابعة كشف الحساب والتسويات.", "إضافة نقطة بيع") { showAddDialog = true }
                }
            } else {
                items(posLocations, key = { it.id }) { pos ->
                    val st = statements.firstOrNull { it.posId == pos.id }
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(pos.nameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${pos.ownerName} • ${pos.phone}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(
                                    if (pos.model == PosModel.CONSIGNMENT) "تصريف" else "جملة",
                                    SpiderBlue,
                                    SpiderInfoBg,
                                )
                            }
                            if (st != null) {
                                Text("طرفه بالتصريف: ${st.remainingConsignedQty} | مباع مؤكد: ${st.totalConfirmedSoldQty} | مرتجع: ${st.totalReturnedQty}", style = MaterialTheme.typography.bodySmall)
                                Text("الرصيد المستحق للشبكة: ${MoneyMath.formatMoney(st.outstandingBalanceMinor)} (المحصّل: ${MoneyMath.formatMoney(st.totalCollectedMinor)})", style = MaterialTheme.typography.titleSmall, color = if (st.outstandingBalanceMinor > 0) SpiderWarning else SpiderSuccess, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (pos.model == PosModel.CONSIGNMENT) {
                                    OutlinedButton(onClick = { actionTarget = pos to "DELIVER" }) { Text("تسليم تصريف") }
                                    Button(onClick = { actionTarget = pos to "CONFIRM_SALE" }) { Text("تأكيد بيع") }
                                    OutlinedButton(onClick = { actionTarget = pos to "RETURN" }) { Text("مرتجع") }
                                } else {
                                    Button(onClick = { actionTarget = pos to "WHOLESALE" }) { Text("بيع جملة") }
                                }
                                FilledTonalButton(onClick = { actionTarget = pos to "COLLECT" }) { Text("تحصيل نقدي") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var owner by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var model by remember { mutableStateOf(PosModel.CONSIGNMENT) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("إضافة نقطة بيع") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم المحل / النقطة") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = owner, onValueChange = { owner = it }, label = { Text("اسم المسؤول") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("رقم الهاتف") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = model == PosModel.CONSIGNMENT, onClick = { model = PosModel.CONSIGNMENT }, label = { Text("تصريف") })
                        FilterChip(selected = model == PosModel.WHOLESALE, onClick = { model = PosModel.WHOLESALE }, label = { Text("جملة") })
                    }
                }
            },
            confirmButton = { Button(onClick = { onAddPos(name, owner, phone, model, ""); showAddDialog = false }) { Text("حفظ") } },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("إلغاء") } },
        )
    }

    actionTarget?.let { (pos, action) ->
        var batchId by remember(batches) { mutableStateOf(batches.firstOrNull()?.id ?: 0L) }
        var qty by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var acc by remember { mutableStateOf(AccountCodes.CASH_MAIN) }
        var notes by remember { mutableStateOf("") }
        val title = when (action) {
            "DELIVER" -> "تسليم تصريف — ${pos.nameAr}"
            "CONFIRM_SALE" -> "تأكيد بيع تصريف — ${pos.nameAr}"
            "RETURN" -> "مرتجع تصريف — ${pos.nameAr}"
            "WHOLESALE" -> "بيع جملة — ${pos.nameAr}"
            else -> "تحصيل من ${pos.nameAr}"
        }
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (action != "COLLECT") {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.forEach { b ->
                                FilterChip(selected = batchId == b.id, onClick = { batchId = b.id }, label = { Text("${b.batchCode} (${b.remainingQty}/${b.consignedQty})") })
                            }
                        }
                        OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("الكمية") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    }
                    if (action == "CONFIRM_SALE" || action == "WHOLESALE" || action == "COLLECT") {
                        OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("المبلغ (ر.ي)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    }
                    if (action == "COLLECT") {
                        AccountPickerChips(listOf(AccountCodes.CASH_MAIN to "الصندوق", AccountCodes.WALLET_MAIN to "المحفظة", AccountCodes.BANK_MAIN to "البنك"), acc) { acc = it }
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    when (action) {
                        "DELIVER" -> onDeliverConsignment(pos.id, batchId, qty, notes)
                        "CONFIRM_SALE" -> onConfirmConsignmentSale(pos.id, batchId, qty, amount, notes)
                        "RETURN" -> onReturnConsignment(pos.id, batchId, qty, notes)
                        "WHOLESALE" -> onWholesaleSale(pos.id, batchId, qty, amount, notes)
                        "COLLECT" -> onCollect(pos.id, amount, acc, notes)
                    }
                    actionTarget = null
                }) { Text("تنفيذ") }
            },
            dismissButton = { TextButton(onClick = { actionTarget = null }) { Text("إلغاء") } },
        )
    }
}
