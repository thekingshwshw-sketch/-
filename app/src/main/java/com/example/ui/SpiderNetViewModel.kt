package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiMode
import com.example.data.ai.SpiderNetAiAssistant
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupSummary
import com.example.data.local.*
import com.example.domain.accounting.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "SpiderNetVM"

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String, val sources: List<Pair<String, String>>) : AiUiState
    data class Success(val text: String, val sources: List<Pair<String, String>>, val mode: AiMode) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class UiMessage(
    val id: Long = System.currentTimeMillis(),
    val text: String,
    val isError: Boolean = false,
)

class SpiderNetViewModel(application: Application) : AndroidViewModel(application) {

    val db: SpiderNetDatabase = SpiderNetDatabase.getInstance(application)
    val engine: AccountingEngine = AccountingEngine(db)
    val backupManager: BackupManager = BackupManager(application, db)
    private val aiAssistant: SpiderNetAiAssistant = SpiderNetAiAssistant()
    private val selfTestRunner: SelfTestRunner = SelfTestRunner(application)

    // Reactive Database Flows
    val accounts: StateFlow<List<AccountEntity>> = db.accountDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val journalEntries: StateFlow<List<JournalEntryEntity>> = db.journalDao().observeAllEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val partners: StateFlow<List<PartnerEntity>> = db.partnerDao().observePartners()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val partnerTransactions: StateFlow<List<PartnerTransactionEntity>> = db.partnerDao().observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val products: StateFlow<List<CardProductEntity>> = db.inventoryDao().observeProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val suppliers: StateFlow<List<SupplierEntity>> = db.inventoryDao().observeSuppliers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val batches: StateFlow<List<InventoryBatchEntity>> = db.inventoryDao().observeBatches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val movements: StateFlow<List<InventoryMovementEntity>> = db.inventoryDao().observeMovements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val posLocations: StateFlow<List<PosLocationEntity>> = db.posDao().observePosLocations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val posTransactions: StateFlow<List<PosTransactionEntity>> = db.posDao().observePosTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val payables: StateFlow<List<PayableExpenseEntity>> = db.payableDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val fixedAssets: StateFlow<List<FixedAssetEntity>> = db.fixedAssetDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val exchangeRates: StateFlow<List<ExchangeRateEntity>> = db.financeOpsDao().observeRates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reconciliations: StateFlow<List<ReconciliationEntity>> = db.financeOpsDao().observeReconciliations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val loans: StateFlow<List<LoanEntity>> = db.financeOpsDao().observeLoans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val auditLogs: StateFlow<List<AuditLogEntity>> = db.financeOpsDao().observeAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings: StateFlow<List<SystemSettingEntity>> = db.financeOpsDao().observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _snapshot = MutableStateFlow<AccountingDashboardSnapshot?>(null)
    val snapshot: StateFlow<AccountingDashboardSnapshot?> = _snapshot.asStateFlow()

    private val _posStatements = MutableStateFlow<List<PosStatementSummary>>(emptyList())
    val posStatements: StateFlow<List<PosStatementSummary>> = _posStatements.asStateFlow()

    private val _generalLedgerRows = MutableStateFlow<List<GeneralLedgerRow>>(emptyList())
    val generalLedgerRows: StateFlow<List<GeneralLedgerRow>> = _generalLedgerRows.asStateFlow()

    private val _selectedLedgerAccount = MutableStateFlow(AccountCodes.EXPENSE_ACCRUALS)
    val selectedLedgerAccount: StateFlow<String> = _selectedLedgerAccount.asStateFlow()

    private val _uiMessage = MutableStateFlow<UiMessage?>(null)
    val uiMessage: StateFlow<UiMessage?> = _uiMessage.asStateFlow()

    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _aiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiState: StateFlow<AiUiState> = _aiState.asStateFlow()
    private var aiJob: Job? = null

    private val _backups = MutableStateFlow<List<File>>(emptyList())
    val backups: StateFlow<List<File>> = _backups.asStateFlow()

    private val _lastBackupSummary = MutableStateFlow<BackupSummary?>(null)
    val lastBackupSummary: StateFlow<BackupSummary?> = _lastBackupSummary.asStateFlow()

    private val _selfTestResults = MutableStateFlow<List<SelfTestResult>>(emptyList())
    val selfTestResults: StateFlow<List<SelfTestResult>> = _selfTestResults.asStateFlow()

    private val _periodSummaries = MutableStateFlow<List<PeriodFinancialSummary>>(emptyList())
    val periodSummaries: StateFlow<List<PeriodFinancialSummary>> = _periodSummaries.asStateFlow()

    private val _debtBuckets = MutableStateFlow<List<PeriodDebtBucket>>(emptyList())
    val debtBuckets: StateFlow<List<PeriodDebtBucket>> = _debtBuckets.asStateFlow()

    private val _activePeriodKey = MutableStateFlow("2026-10")
    val activePeriodKey: StateFlow<String> = _activePeriodKey.asStateFlow()

    private val _isRunningTests = MutableStateFlow(false)
    val isRunningTests: StateFlow<Boolean> = _isRunningTests.asStateFlow()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                DatabaseSeeder.seedIfEmpty(db, engine)
            }
            refreshComputedState()
            _backups.value = withContext(Dispatchers.IO) { backupManager.listBackups() }
            _isInitialized.value = true
        }
    }

    fun clearMessage() {
        _uiMessage.value = null
    }

    fun toggleDarkTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    fun isOnline(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun refreshComputedState() {
        viewModelScope.launch {
            val (snap, posList, glRows) = withContext(Dispatchers.IO) {
                Triple(
                    engine.computeDashboardSnapshot(),
                    engine.computePosStatements(),
                    engine.getGeneralLedger(_selectedLedgerAccount.value),
                )
            }
            val (pSums, dBuckets, activeKey) = withContext(Dispatchers.IO) {
                Triple(
                    engine.computeAllPeriodSummaries(),
                    engine.computePeriodDebtBuckets(),
                    engine.getActivePeriod().periodKey,
                )
            }
            _snapshot.value = snap
            _posStatements.value = posList
            _generalLedgerRows.value = glRows
            _periodSummaries.value = pSums
            _debtBuckets.value = dBuckets
            _activePeriodKey.value = activeKey
        }
    }

    fun showError(message: String) {
        _uiMessage.value = UiMessage(text = message, isError = true)
    }

    fun selectGeneralLedgerAccount(code: String) {
        _selectedLedgerAccount.value = code
        viewModelScope.launch {
            _generalLedgerRows.value = withContext(Dispatchers.IO) { engine.getGeneralLedger(code) }
        }
    }

    private fun handleResult(result: AccountingResult<*>, successMsg: String, onSuccess: (() -> Unit)? = null) {
        when (result) {
            is AccountingResult.Success -> {
                _uiMessage.value = UiMessage(text = successMsg, isError = false)
                refreshComputedState()
                onSuccess?.invoke()
            }
            is AccountingResult.Failure -> {
                _uiMessage.value = UiMessage(text = result.reasonAr, isError = true)
            }
        }
    }

    // -------------------------------------------------------------------------
    // BUSINESS ACTIONS
    // -------------------------------------------------------------------------

    fun confirmOpeningBalance(accountCode: String, amountStr: String, notes: String) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (minor == null) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ صحيح غير سالب.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.confirmOpeningBalance(accountCode, minor, notes = notes)
            }
            handleResult(res, "تم تأكيد الرصيد الافتتاحي وترحيل القيد بنجاح.")
        }
    }

    fun saveValuationPolicy(policy: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_VALUATION_POLICY, policy))
                db.financeOpsDao().insertAuditLog(
                    AuditLogEntity(
                        action = "POLICY_CHANGE",
                        module = "SETTINGS",
                        summaryAr = "تحديث سياسة تقييم المخزون إلى: $policy",
                    )
                )
            }
            _uiMessage.value = UiMessage(text = "تم حفظ سياسة تقييم المخزون بنجاح.")
            refreshComputedState()
        }
    }

    fun saveServerUrl(url: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_SERVER_URL, url.trim()))
            }
            _uiMessage.value = UiMessage(
                text = if (url.isBlank()) "تم تفعيل الوضع المحلي الكامل (دون خادم)." else "تم حفظ رابط الخادم الاختياري بنجاح."
            )
        }
    }

    fun addExchangeRate(fromCurrency: String, rateStr: String, source: String) {
        val parsed = try {
            MoneyMath.parseRate(rateStr)
        } catch (_: Exception) {
            null
        }
        if (parsed == null) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال سعر صرف موجب صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.financeOpsDao().insertRate(
                    ExchangeRateEntity(
                        fromCurrency = fromCurrency,
                        toCurrency = "YER",
                        rateStr = parsed.toPlainString(),
                        rateDate = AccountingEngine.todayIso(),
                        source = source.ifBlank { "إدخال يدوي" },
                    )
                )
            }
            _uiMessage.value = UiMessage(text = "تم إضافة سعر صرف جديد (القيود التاريخية لن تتغير).")
        }
    }

    fun addCardProduct(nameAr: String, denominationStr: String, salePriceStr: String, dataQuota: String, validity: String) {
        val denom = MoneyMath.toMinorUnits(denominationStr)
        if (nameAr.isBlank() || denom == null || denom <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال اسم الفئة وقيمتها الاسمية الصحيحة.", isError = true)
            return
        }
        val salePrice = if (salePriceStr.isBlank()) null else MoneyMath.toMinorUnits(salePriceStr)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.inventoryDao().insertProduct(
                    CardProductEntity(
                        nameAr = nameAr.trim(),
                        denominationMinor = denom,
                        defaultSalePriceMinor = salePrice,
                        dataQuota = dataQuota.trim(),
                        validity = validity.trim(),
                    )
                )
            }
            _uiMessage.value = UiMessage(text = "تمت إضافة فئة الكرت بنجاح.")
        }
    }

    fun addSupplier(nameAr: String, phone: String, notes: String) {
        if (nameAr.isBlank()) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال اسم المورد.", isError = true)
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.inventoryDao().insertSupplier(SupplierEntity(nameAr = nameAr.trim(), phone = phone.trim(), notes = notes.trim()))
            }
            _uiMessage.value = UiMessage(text = "تمت إضافة المورد بنجاح.")
        }
    }

    fun purchaseBatch(
        productId: Long,
        batchCode: String,
        qtyStr: String,
        totalCostStr: String,
        costConfirmed: Boolean,
        paymentAccountCode: String?,
        supplierId: Long?,
        notes: String,
    ) {
        val qty = qtyStr.trim().toIntOrNull()
        if (batchCode.isBlank() || qty == null || qty <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال رقم الدفعة وكمية صحيحة أكبر من صفر.", isError = true)
            return
        }
        val costMinor = if (costConfirmed) {
            val c = MoneyMath.toMinorUnits(totalCostStr)
            if (c == null || c <= 0) {
                _uiMessage.value = UiMessage(text = "يرجى إدخال تكلفة شراء مؤكدة أو إلغاء خيار تأكيد التكلفة.", isError = true)
                return
            }
            c
        } else null

        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordInventoryPurchase(
                    productId = productId,
                    batchCode = batchCode.trim(),
                    quantity = qty,
                    totalCostMinor = costMinor,
                    paymentAccountCode = paymentAccountCode,
                    supplierId = supplierId,
                    notes = notes.trim(),
                )
            }
            handleResult(
                res,
                if (costConfirmed) "تم شراء الدفعة وترحيل القيد المحاسبي بنجاح."
                else "تم استلام الدفعة بوسم (تكلفة غير مؤكدة) دون ترحيل تكلفة وهمية.",
            )
        }
    }

    fun recordDirectSale(batchId: Long, qtyStr: String, totalSaleStr: String, collectionAccountCode: String, notes: String) {
        val qty = qtyStr.trim().toIntOrNull()
        val saleMinor = MoneyMath.toMinorUnits(totalSaleStr)
        if (qty == null || qty <= 0 || saleMinor == null || saleMinor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال كمية ومبلغ بيع صحيحين.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordDirectSale(batchId, qty, saleMinor, collectionAccountCode, notes = notes.trim())
            }
            handleResult(res, "تم تسجيل البيع المباشر وترحيل القيد المتوازن بنجاح.")
        }
    }

    fun addPosLocation(nameAr: String, ownerName: String, phone: String, model: String, notes: String) {
        if (nameAr.isBlank()) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال اسم نقطة البيع.", isError = true)
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.posDao().insertPos(
                    PosLocationEntity(nameAr = nameAr.trim(), ownerName = ownerName.trim(), phone = phone.trim(), model = model, notes = notes.trim())
                )
            }
            _uiMessage.value = UiMessage(text = "تمت إضافة نقطة البيع بنجاح.")
            refreshComputedState()
        }
    }

    fun posWholesaleSale(posId: Long, batchId: Long, qtyStr: String, amountStr: String, notes: String) {
        val qty = qtyStr.trim().toIntOrNull()
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (qty == null || qty <= 0 || minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال كمية ومبلغ بيع جملة صحيحين.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordWholesaleSale(posId, batchId, qty, minor, notes = notes.trim())
            }
            handleResult(res, "تم تسجيل بيع الجملة وإثبات الذمة المدينة بنجاح.")
        }
    }

    fun posConsignmentDeliver(posId: Long, batchId: Long, qtyStr: String, notes: String) {
        val qty = qtyStr.trim().toIntOrNull()
        if (qty == null || qty <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال كمية تسليم صحيحة.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordConsignmentDelivery(posId, batchId, qty, notes = notes.trim())
            }
            handleResult(res, "تم تسليم الكروت بالتصريف (دون إثبات إيراد حتى تأكيد البيع).")
        }
    }

    fun posConfirmConsignmentSale(posId: Long, batchId: Long, qtyStr: String, amountStr: String, notes: String) {
        val qty = qtyStr.trim().toIntOrNull()
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (qty == null || qty <= 0 || minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال كمية مباعة ومبلغ صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.confirmConsignmentSale(posId, batchId, qty, minor, notes = notes.trim())
            }
            handleResult(res, "تم تأكيد بيع التصريف وإثبات الإيراد والذمة بنجاح.")
        }
    }

    fun posReturnConsignment(posId: Long, batchId: Long, qtyStr: String, notes: String) {
        val qty = qtyStr.trim().toIntOrNull()
        if (qty == null || qty <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال كمية المرتجع.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordConsignmentReturn(posId, batchId, qty, notes = notes.trim())
            }
            handleResult(res, "تم إرجاع الكروت للمستودع بنجاح (بدون إيراد).")
        }
    }

    fun posCollectCash(posId: Long, amountStr: String, toAccountCode: String, notes: String) {
        posCollectCashForPeriod(posId, amountStr, null, toAccountCode, notes)
    }

    fun posCollectCashForPeriod(
        posId: Long,
        amountStr: String,
        originPeriodKey: String?,
        toAccountCode: String,
        notes: String,
    ) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ تحصيل صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordPosCollection(
                    posId = posId,
                    amountMinor = minor,
                    toAccountCode = toAccountCode,
                    notes = notes.trim(),
                    originPeriodKey = originPeriodKey,
                )
            }
            handleResult(res, "تم التحصيل وتخصيصه للشهر المحاسبي المحدد (دون تكرار الإيراد).")
        }
    }

    fun closeCurrentMonth(withdrawCashStr: String, fromAccountCode: String, notes: String) {
        val minor = if (withdrawCashStr.isBlank()) 0L else MoneyMath.toMinorUnits(withdrawCashStr)
        if (minor == null || minor < 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ توزيع صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.closeMonthAndOpenNext(minor, fromAccountCode, notes.trim())
            }
            when (res) {
                is AccountingResult.Success -> {
                    _uiMessage.value = UiMessage(
                        text = "تم إقفال الشهر وفتح شهر جديد نظيف: ${PeriodKeyHelper.titleArFor(res.data)}",
                        isError = false,
                    )
                    refreshComputedState()
                }
                is AccountingResult.Failure -> {
                    _uiMessage.value = UiMessage(text = res.reasonAr, isError = true)
                }
            }
        }
    }

    fun recordTransfer(fromCode: String, toCode: String, amountStr: String, notes: String) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ تحويل صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordInternalTransfer(fromCode, toCode, minor, notes = notes.trim())
            }
            handleResult(res, "تم التحويل الداخلي بنجاح دون التأثير على الأرباح أو المصروفات.")
        }
    }

    fun recordExpense(
        vendorName: String,
        expenseAccountCode: String,
        descriptionAr: String,
        currency: String,
        amountStr: String,
        exchangeRateStr: String,
        accountingPeriod: String,
        evidenceNote: String,
    ) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (descriptionAr.isBlank() || minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال وصف المصروف ومبلغ صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordAccruedExpense(
                    vendorName = vendorName.ifBlank { "مورد غير محدد" },
                    expenseAccountCode = expenseAccountCode,
                    descriptionAr = descriptionAr.trim(),
                    currency = currency,
                    originalAmountMinor = minor,
                    exchangeRateStr = exchangeRateStr.ifBlank { "1" },
                    accountingPeriod = accountingPeriod.ifBlank { null },
                    evidenceNote = evidenceNote.trim(),
                )
            }
            handleResult(res, "تم إثبات المصروف المستحق والالتزام بنجاح.")
        }
    }

    fun payExistingLiability(payableId: Long, amountStr: String, fromAccountCode: String, evidenceNote: String) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ سداد صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.payLiability(payableId, minor, fromAccountCode, evidenceNote = evidenceNote.trim())
            }
            handleResult(res, "تم سداد الالتزام وتخفيض الرصيد المستحق (دون تكرار المصروف).")
        }
    }

    fun addFixedAsset(
        assetCode: String,
        nameAr: String,
        category: String,
        costStr: String,
        costConfirmed: Boolean,
        paymentAccountCode: String?,
        location: String,
        usefulLifeMonthsStr: String,
        notes: String,
    ) {
        if (assetCode.isBlank() || nameAr.isBlank()) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال رمز الأصل واسمه.", isError = true)
            return
        }
        val costMinor = if (costConfirmed) MoneyMath.toMinorUnits(costStr) else null
        val life = usefulLifeMonthsStr.trim().toIntOrNull()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordFixedAsset(
                    assetCode = assetCode.trim(),
                    nameAr = nameAr.trim(),
                    category = category,
                    purchaseCostMinor = costMinor,
                    paymentAccountCode = if (costConfirmed) paymentAccountCode else null,
                    location = location.trim(),
                    usefulLifeMonths = life,
                    notes = notes.trim(),
                )
            }
            handleResult(res, "تم تسجيل الأصل الثابت بنجاح (دون اعتباره مصروفاً تشغيلياً).")
        }
    }

    fun confirmPartnerExpense(partnerTxId: Long, actualDebitStr: String, feesStr: String, approve: Boolean, note: String) {
        val debitMinor = MoneyMath.toMinorUnits(actualDebitStr)
        val feesMinor = if (feesStr.isBlank()) 0L else MoneyMath.toMinorUnits(feesStr)
        if (debitMinor == null || debitMinor <= 0 || feesMinor == null) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال قيمة الخصم الفعلي والرسوم بشكل صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.confirmPartnerExpenseDetails(partnerTxId, debitMinor, feesMinor, approve, note.trim())
            }
            handleResult(
                res,
                if (approve) "تم تأكيد الخصم الفعلي واعتماد تسوية الشريك بنجاح."
                else "تم تحديث الخصم الفعلي والرسوم بنجاح.",
            )
        }
    }

    fun reimbursePartner(partnerTxId: Long, fromAccountCode: String, note: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.reimbursePartnerExpense(partnerTxId, fromAccountCode, evidenceNote = note.trim())
            }
            handleResult(res, "تم تعويض الشريك وإغلاق الالتزام (دون تسجيل المصروف مرتين).")
        }
    }

    fun recordCapital(partnerId: Long, amountStr: String, toAccountCode: String, notes: String) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ رأس مال صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordPartnerCapital(partnerId, minor, toAccountCode, notes = notes.trim())
            }
            handleResult(res, "تم تسجيل المساهمة الرأسمالية كحقوق ملكية (ليس إيراداً).")
        }
    }

    fun recordWithdrawal(partnerId: Long, amountStr: String, fromAccountCode: String, notes: String) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال مبلغ مسحوبات صحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordPartnerWithdrawal(partnerId, minor, fromAccountCode, notes = notes.trim())
            }
            handleResult(res, "تم تسجيل المسحوبات الشخصية (لا تؤثر على المصروفات التشغيلية).")
        }
    }

    fun recordLoan(lenderName: String, isPartnerLoan: Boolean, partnerId: Long?, currency: String, amountStr: String, rateStr: String, toAccountCode: String, notes: String) {
        val minor = MoneyMath.toMinorUnits(amountStr)
        if (lenderName.isBlank() || minor == null || minor <= 0) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال اسم المقرِض والمبلغ الصحيح.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordLoanReceipt(lenderName.trim(), isPartnerLoan, partnerId, currency, minor, rateStr.ifBlank { "1" }, toAccountCode, notes = notes.trim())
            }
            handleResult(res, "تم إثبات القرض كالتزام (ليس إيراداً).")
        }
    }

    fun reverseEntry(entryId: Long, reason: String) {
        if (reason.isBlank()) {
            _uiMessage.value = UiMessage(text = "يجب توثيق سبب العكس المحاسبي.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { engine.reverseJournalEntry(entryId, reason.trim()) }
            handleResult(res, "تم إنشاء قيد عكسي موثق بنجاح مع الحفاظ على السجل التاريخي.")
        }
    }

    fun saveReconciliation(kind: String, targetId: String, targetName: String, expectedMinor: Long, actualStr: String, notes: String) {
        val actual = if (kind == "INVENTORY") {
            actualStr.trim().toLongOrNull()
        } else {
            MoneyMath.toMinorUnits(actualStr)
        }
        if (actual == null) {
            _uiMessage.value = UiMessage(text = "يرجى إدخال قيمة الجرد الفعلي الصحيحة.", isError = true)
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.recordReconciliation(kind, targetId, targetName, expectedMinor, actual, notes.trim())
            }
            handleResult(res, "تم حفظ سجل المطابقة في سجل التدقيق.")
        }
    }

    // -------------------------------------------------------------------------
    // BACKUP & SELF-TEST
    // -------------------------------------------------------------------------

    fun createBackup() {
        viewModelScope.launch {
            try {
                val summary = withContext(Dispatchers.IO) { backupManager.createLocalBackupFile() }
                _lastBackupSummary.value = summary
                _backups.value = withContext(Dispatchers.IO) { backupManager.listBackups() }
                _uiMessage.value = UiMessage(text = "تم إنشاء النسخة الاحتياطية بنجاح (${summary.entriesCount} قيد).")
            } catch (e: Exception) {
                _uiMessage.value = UiMessage(text = "فشل إنشاء النسخة الاحتياطية: ${e.message}", isError = true)
            }
        }
    }

    fun verifyBackupFile(file: File) {
        viewModelScope.launch {
            val (ok, msg) = withContext(Dispatchers.IO) {
                backupManager.validateBackupJson(file.readText(Charsets.UTF_8))
            }
            _uiMessage.value = UiMessage(text = msg, isError = !ok)
        }
    }

    fun runAccountingSelfTests() {
        viewModelScope.launch {
            _isRunningTests.value = true
            try {
                val results = withContext(Dispatchers.IO) { selfTestRunner.runAllChecks() }
                _selfTestResults.value = results
                val passedCount = results.count { it.passed }
                _uiMessage.value = UiMessage(
                    text = "اكتملت الاختبارات المحاسبية: نجح $passedCount من ${results.size}.",
                    isError = passedCount != results.size,
                )
            } catch (e: Exception) {
                _uiMessage.value = UiMessage(text = "خطأ أثناء تنفيذ الاختبارات: ${e.message}", isError = true)
            } finally {
                _isRunningTests.value = false
            }
        }
    }

    // -------------------------------------------------------------------------
    // FIREBASE AI LOGIC ASSISTANT (Strictly Advisory)
    // -------------------------------------------------------------------------

    fun askAi(mode: AiMode, question: String) {
        if (question.isBlank()) {
            _uiMessage.value = UiMessage(text = "يرجى كتابة سؤالك المحاسبي أولاً.", isError = true)
            return
        }
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiState.value = AiUiState.Loading
            try {
                val contextStr = withContext(Dispatchers.IO) { engine.buildGroundedAiContext() }
                var latestText = ""
                var latestSources = emptyList<Pair<String, String>>()
                aiAssistant.askAssistant(mode, question.trim(), contextStr).collect { update ->
                    latestText = update.text
                    latestSources = update.sources
                    if (update.isComplete) {
                        _aiState.value = AiUiState.Success(latestText, latestSources, mode)
                    } else {
                        _aiState.value = AiUiState.Streaming(latestText, latestSources)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out", e)
                _aiState.value = AiUiState.Error("انتهت مهلة الاتصال بالمساعد الذكي. يرجى المحاولة مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI request failed", e)
                _aiState.value = AiUiState.Error(
                    e.localizedMessage ?: "تعذّر الاتصال بالمساعد الذكي. تأكد من الاتصال بالإنترنت."
                )
            }
        }
    }

    fun resetAiState() {
        aiJob?.cancel()
        _aiState.value = AiUiState.Idle
    }
}
