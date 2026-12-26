package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.configureAppCheck
import com.example.ui.SpiderNetViewModel
import com.example.ui.screens.*
import com.example.ui.screens.modules.*
import com.example.ui.theme.SpiderError
import com.example.ui.theme.SpiderNetTheme
import com.example.ui.theme.SpiderSuccess

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent BEFORE Compose UI, ViewModels, or Firebase AI calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            SpiderNetErpApp()
        }
    }
}

private enum class TopTab(val labelAr: String, val icon: ImageVector, val tag: String) {
    DASHBOARD("الرئيسية", Icons.Default.Dashboard, "nav_dashboard"),
    OPERATIONS("العمليات", Icons.Default.GridView, "nav_operations"),
    LEDGER("المحاسبة", Icons.Default.AccountBalance, "nav_ledger"),
    REPORTS("التقارير", Icons.Default.Assessment, "nav_reports"),
    AI("الذكي", Icons.Default.AutoAwesome, "nav_ai"),
}

@Composable
fun SpiderNetErpApp(vm: SpiderNetViewModel = viewModel()) {
    val isDark by vm.isDarkTheme.collectAsStateWithLifecycle()
    val initialized by vm.isInitialized.collectAsStateWithLifecycle()
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val journalEntries by vm.journalEntries.collectAsStateWithLifecycle()
    val partners by vm.partners.collectAsStateWithLifecycle()
    val partnerTxs by vm.partnerTransactions.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()
    val suppliers by vm.suppliers.collectAsStateWithLifecycle()
    val batches by vm.batches.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val posLocations by vm.posLocations.collectAsStateWithLifecycle()
    val posStatements by vm.posStatements.collectAsStateWithLifecycle()
    val payables by vm.payables.collectAsStateWithLifecycle()
    val fixedAssets by vm.fixedAssets.collectAsStateWithLifecycle()
    val rates by vm.exchangeRates.collectAsStateWithLifecycle()
    val reconciliations by vm.reconciliations.collectAsStateWithLifecycle()
    val loans by vm.loans.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val selectedGlAccount by vm.selectedLedgerAccount.collectAsStateWithLifecycle()
    val glRows by vm.generalLedgerRows.collectAsStateWithLifecycle()
    val uiMessage by vm.uiMessage.collectAsStateWithLifecycle()
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    val backups by vm.backups.collectAsStateWithLifecycle()
    val lastBackupSummary by vm.lastBackupSummary.collectAsStateWithLifecycle()
    val selfTestResults by vm.selfTestResults.collectAsStateWithLifecycle()
    val isRunningTests by vm.isRunningTests.collectAsStateWithLifecycle()
    val periodSummaries by vm.periodSummaries.collectAsStateWithLifecycle()
    val debtBuckets by vm.debtBuckets.collectAsStateWithLifecycle()
    val activePeriodKey by vm.activePeriodKey.collectAsStateWithLifecycle()
    val posTransactions by vm.posTransactions.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(TopTab.DASHBOARD) }
    var activeModule by remember { mutableStateOf<String?>(null) }
    var invoiceTargetPosId by remember { mutableStateOf<Long?>(null) }
    var invoiceTargetOriginPeriod by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg.text)
            vm.clearMessage()
        }
    }

    val navigateToRoute: (String) -> Unit = { route ->
        when (route) {
            "ledger" -> {
                activeModule = null
                currentTab = TopTab.LEDGER
            }
            "reports" -> {
                activeModule = null
                currentTab = TopTab.REPORTS
            }
            "ai_assistant" -> {
                activeModule = null
                currentTab = TopTab.AI
            }
            else -> activeModule = route
        }
    }

    BackHandler(enabled = activeModule != null) {
        activeModule = null
    }

    SpiderNetTheme(darkTheme = isDark) {
        if (!initialized) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("جاري تهيئة نظام سبايدر نت المحاسبي...", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            return@SpiderNetTheme
        }

        // Secondary module screens take full focus with BackHandler
        activeModule?.let { module ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (module) {
                    "monthly_periods" -> MonthlyPeriodsScreen(
                        periodSummaries = periodSummaries,
                        debtBuckets = debtBuckets,
                        cashBoxBalanceMinor = snapshot?.accountSummaries
                            ?.firstOrNull { it.account.code == com.example.data.local.AccountCodes.CASH_MAIN }
                            ?.balanceMinor ?: 0L,
                        onCloseMonth = vm::closeCurrentMonth,
                        onCollectForPeriod = vm::posCollectCashForPeriod,
                        onOpenInvoicesForPos = { posId, originPeriod ->
                            invoiceTargetPosId = posId
                            invoiceTargetOriginPeriod = originPeriod
                            activeModule = "invoices"
                        },
                        onBack = { activeModule = null },
                    )
                    "invoices" -> InvoicesCenterScreen(
                        posLocations = posLocations,
                        posTransactions = posTransactions,
                        products = products,
                        activePeriodKey = activePeriodKey,
                        initialPosId = invoiceTargetPosId,
                        initialOriginPeriodKey = invoiceTargetOriginPeriod,
                        onShowError = vm::showError,
                        onBack = {
                            invoiceTargetPosId = null
                            invoiceTargetOriginPeriod = null
                            activeModule = null
                        },
                    )
                    "setup" -> SetupWizardScreen(
                        accounts = accounts,
                        settings = settings,
                        onConfirmOpening = vm::confirmOpeningBalance,
                        onSaveValuationPolicy = vm::saveValuationPolicy,
                        onBack = { activeModule = null },
                    )
                    "cash" -> CashManagementScreen(
                        snapshot = snapshot,
                        reconciliations = reconciliations,
                        onTransfer = vm::recordTransfer,
                        onReconcile = vm::saveReconciliation,
                        onBack = { activeModule = null },
                    )
                    "currencies" -> CurrenciesScreen(
                        rates = rates,
                        onAddRate = vm::addExchangeRate,
                        onBack = { activeModule = null },
                    )
                    "inventory", "suppliers" -> InventoryAndSuppliersScreen(
                        products = products,
                        suppliers = suppliers,
                        batches = batches,
                        movements = movements,
                        onAddProduct = vm::addCardProduct,
                        onAddSupplier = vm::addSupplier,
                        onPurchaseBatch = vm::purchaseBatch,
                        onBack = { activeModule = null },
                    )
                    "sales" -> DirectSalesScreen(
                        batches = batches,
                        products = products,
                        onSell = vm::recordDirectSale,
                        onBack = { activeModule = null },
                    )
                    "pos" -> PosManagementScreen(
                        posLocations = posLocations,
                        statements = posStatements,
                        batches = batches,
                        onAddPos = vm::addPosLocation,
                        onDeliverConsignment = vm::posConsignmentDeliver,
                        onConfirmConsignmentSale = vm::posConfirmConsignmentSale,
                        onReturnConsignment = vm::posReturnConsignment,
                        onWholesaleSale = vm::posWholesaleSale,
                        onCollect = vm::posCollectCash,
                        onBack = { activeModule = null },
                    )
                    "payables" -> PayablesScreen(
                        payables = payables,
                        onAddExpense = vm::recordExpense,
                        onPayLiability = vm::payExistingLiability,
                        onBack = { activeModule = null },
                    )
                    "assets" -> FixedAssetsScreen(
                        assets = fixedAssets,
                        onAddAsset = vm::addFixedAsset,
                        onBack = { activeModule = null },
                    )
                    "partners" -> PartnersAndLoansScreen(
                        partners = partners,
                        partnerTxs = partnerTxs,
                        loans = loans,
                        onConfirmPartnerExpense = vm::confirmPartnerExpense,
                        onReimbursePartner = vm::reimbursePartner,
                        onRecordCapital = vm::recordCapital,
                        onRecordWithdrawal = vm::recordWithdrawal,
                        onRecordLoan = vm::recordLoan,
                        onBack = { activeModule = null },
                    )
                    "academy" -> AccountingAcademyScreen(onBack = { activeModule = null })
                    "settings_backup" -> BackupAndSettingsScreen(
                        settings = settings,
                        backups = backups,
                        lastSummary = lastBackupSummary,
                        isOnline = vm.isOnline(),
                        onCreateBackup = vm::createBackup,
                        onVerifyBackup = vm::verifyBackupFile,
                        onSaveServerUrl = vm::saveServerUrl,
                        onBack = { activeModule = null },
                    )
                    "self_tests" -> SelfTestsScreen(
                        results = selfTestResults,
                        isRunning = isRunningTests,
                        onRunTests = vm::runAccountingSelfTests,
                        onBack = { activeModule = null },
                    )
                    else -> activeModule = null
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp),
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = if (uiMessage?.isError == true) SpiderError else SpiderSuccess,
                    )
                }
            }
            return@SpiderNetTheme
        }

        // Adaptive root shell: NavigationRail on wide screens, NavigationBar on phones
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(snackbarData = data)
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar {
                            TopTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.labelAr) },
                                    label = { Text(tab.labelAr, maxLines = 1) },
                                    modifier = Modifier.testTag(tab.tag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (useRail) {
                        NavigationRail {
                            Spacer(Modifier.height(12.dp))
                            TopTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.labelAr) },
                                    label = { Text(tab.labelAr, maxLines = 1) },
                                    modifier = Modifier.testTag(tab.tag),
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (currentTab) {
                            TopTab.DASHBOARD -> DashboardScreen(
                                snapshot = snapshot,
                                recentEntries = journalEntries,
                                isDarkTheme = isDark,
                                onToggleTheme = vm::toggleDarkTheme,
                                onNavigateModule = navigateToRoute,
                                onOpenAi = { currentTab = TopTab.AI },
                            )
                            TopTab.OPERATIONS -> OperationsHubScreen(
                                onOpenModule = navigateToRoute,
                            )
                            TopTab.LEDGER -> LedgerScreen(
                                snapshot = snapshot,
                                entries = journalEntries,
                                accounts = accounts,
                                selectedGlAccount = selectedGlAccount,
                                glRows = glRows,
                                onSelectGlAccount = vm::selectGeneralLedgerAccount,
                                onReverseEntry = vm::reverseEntry,
                            )
                            TopTab.REPORTS -> ReportsScreen(
                                snapshot = snapshot,
                                auditLogs = auditLogs,
                            )
                            TopTab.AI -> AiAssistantScreen(
                                aiState = aiState,
                                onAsk = vm::askAi,
                                onReset = vm::resetAiState,
                            )
                        }
                    }
                }
            }
        }
    }
}
