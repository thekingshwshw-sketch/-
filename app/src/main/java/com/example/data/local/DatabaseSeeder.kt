package com.example.data.local

import androidx.room.withTransaction
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.JournalLineDraft
import com.example.domain.accounting.MoneyMath

/**
 * Initializes ONLY verified business data from the SPIDER NET specification.
 * Never invents cash, wallet, bank, inventory, POS, supplier, equipment, or capital balances!
 */
object DatabaseSeeder {

    suspend fun seedIfEmpty(db: SpiderNetDatabase, engine: AccountingEngine) {
        if (db.periodDao().count() == 0) {
            db.periodDao().insert(
                AccountingPeriodEntity(
                    periodKey = "2026-10",
                    titleAr = "أكتوبر 2026",
                    startDate = AccountingEngine.ACCOUNTING_START_DATE,
                    status = "OPEN",
                    notes = "الشهر المحاسبي التأسيسي لشبكة سبايدر نت.",
                )
            )
        }
        if (db.accountDao().count() > 0) return

        db.withTransaction {
            val accounts = buildStandardChartOfAccounts()
            db.accountDao().insertAll(accounts)

            db.partnerDao().insertPartners(
                listOf(
                    PartnerEntity(
                        id = 1L,
                        nameAr = "الشريك الأول",
                        ownershipPercent = 50,
                        capitalAccountCode = AccountCodes.PARTNER_1_CAPITAL,
                        currentAccountCode = AccountCodes.PARTNER_1_CURRENT,
                        drawingsAccountCode = AccountCodes.PARTNER_1_DRAWINGS,
                        capitalConfirmed = false,
                        capitalNote = "نسبة الملكية 50% — مبلغ رأس المال الفعلي غير مؤكد ولم يتم اختراعه.",
                    ),
                    PartnerEntity(
                        id = 2L,
                        nameAr = "الشريك الثاني",
                        ownershipPercent = 50,
                        capitalAccountCode = AccountCodes.PARTNER_2_CAPITAL,
                        currentAccountCode = AccountCodes.PARTNER_2_CURRENT,
                        drawingsAccountCode = AccountCodes.PARTNER_2_DRAWINGS,
                        capitalConfirmed = false,
                        capitalNote = "نسبة الملكية 50% — مبلغ رأس المال الفعلي غير مؤكد ولم يتم اختراعه.",
                    ),
                )
            )

            // Reference exchange rate: 1 USD = 1,562 YER
            db.financeOpsDao().insertRate(
                ExchangeRateEntity(
                    fromCurrency = "USD",
                    toCurrency = "YER",
                    rateStr = "1562",
                    rateDate = AccountingEngine.ACCOUNTING_START_DATE,
                    source = "سعر مرجعي لاشتراك ستارلينك",
                    isReference = true,
                )
            )

            // System settings
            db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_START_DATE, AccountingEngine.ACCOUNTING_START_DATE))
            db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_BASE_CURRENCY, "YER"))
            db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_VALUATION_POLICY, ValuationPolicy.NONE))
            db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_SETUP_DONE, "false"))
            db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_RESERVE_PERCENT, "10"))
            db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_SERVER_URL, ""))

            // Known unpaid liability 1: Rent 25,000 YER (unpaid, payment date & period unknown)
            val rentMinor = MoneyMath.majorToMinor(25_000L)
            val rentEntryId = insertSeedJournalEntry(
                db = db,
                entryNumber = "JV-20261011-0001",
                documentRef = "INIT-RENT-01",
                idempotencyKey = "seed-rent-25000",
                entryDate = AccountingEngine.ACCOUNTING_START_DATE,
                descriptionAr = "إثبات التزام إيجار مستحق غير مدفوع (فترة وتاريخ السداد غير معروفين)",
                sourceModule = "INITIAL_LIABILITY",
                currency = "YER",
                originalAmountMinor = rentMinor,
                exchangeRateStr = "1",
                status = EntryStatus.POSTED,
                approvalState = ApprovalState.APPROVED,
                notes = "بيانات أولية موثقة — غير مدفوع.",
                lines = listOf(
                    JournalLineDraft(AccountCodes.EXP_RENT, debitYerMinor = rentMinor, memoAr = "مصروف إيجار مستحق"),
                    JournalLineDraft(AccountCodes.EXPENSE_ACCRUALS, creditYerMinor = rentMinor, memoAr = "إيجار مستحق غير مدفوع"),
                ),
            )
            db.payableDao().insert(
                PayableExpenseEntity(
                    vendorName = "مؤجر المقر (غير محدد)",
                    expenseAccountCode = AccountCodes.EXP_RENT,
                    liabilityAccountCode = AccountCodes.EXPENSE_ACCRUALS,
                    descriptionAr = "إيجار مستحق غير مدفوع",
                    originalCurrency = "YER",
                    originalAmountMinor = rentMinor,
                    exchangeRateStr = "1",
                    yerAmountMinor = rentMinor,
                    paidYerMinor = 0,
                    dueDate = null,
                    transactionDate = AccountingEngine.ACCOUNTING_START_DATE,
                    accountingPeriod = null,
                    status = "UNPAID",
                    evidenceNote = "الحالة: غير مدفوع | تاريخ السداد: غير معروف | الفترة المحاسبية: غير معروفة",
                    journalEntryId = rentEntryId,
                )
            )

            // Known unpaid liability 2: Electricity 20,000 YER (Total known rent + electricity = 45,000 YER)
            val elecMinor = MoneyMath.majorToMinor(20_000L)
            val elecEntryId = insertSeedJournalEntry(
                db = db,
                entryNumber = "JV-20261011-0002",
                documentRef = "INIT-ELEC-01",
                idempotencyKey = "seed-electricity-20000",
                entryDate = AccountingEngine.ACCOUNTING_START_DATE,
                descriptionAr = "إثبات التزام كهرباء مستحق غير مدفوع (فترة وتاريخ السداد غير معروفين)",
                sourceModule = "INITIAL_LIABILITY",
                currency = "YER",
                originalAmountMinor = elecMinor,
                exchangeRateStr = "1",
                status = EntryStatus.POSTED,
                approvalState = ApprovalState.APPROVED,
                notes = "بيانات أولية موثقة — إجمالي الإيجار والكهرباء = 45,000 ر.ي.",
                lines = listOf(
                    JournalLineDraft(AccountCodes.EXP_ELECTRICITY, debitYerMinor = elecMinor, memoAr = "مصروف كهرباء مستحق"),
                    JournalLineDraft(AccountCodes.EXPENSE_ACCRUALS, creditYerMinor = elecMinor, memoAr = "كهرباء مستحقة غير مدفوعة"),
                ),
            )
            db.payableDao().insert(
                PayableExpenseEntity(
                    vendorName = "مؤسسة الكهرباء / المولد (غير محدد)",
                    expenseAccountCode = AccountCodes.EXP_ELECTRICITY,
                    liabilityAccountCode = AccountCodes.EXPENSE_ACCRUALS,
                    descriptionAr = "كهرباء مستحقة غير مدفوعة",
                    originalCurrency = "YER",
                    originalAmountMinor = elecMinor,
                    exchangeRateStr = "1",
                    yerAmountMinor = elecMinor,
                    paidYerMinor = 0,
                    dueDate = null,
                    transactionDate = AccountingEngine.ACCOUNTING_START_DATE,
                    accountingPeriod = null,
                    status = "UNPAID",
                    evidenceNote = "الحالة: غير مدفوع | تاريخ السداد: غير معروف | الفترة المحاسبية: غير معروفة",
                    journalEntryId = elecEntryId,
                )
            )

            // Starlink subscription paid by Partner 1 (52 USD @ 1,562 = 81,224 YER)
            // Recorded in "Partner-Paid Business Expenses — Pending Settlement Approval" (2130)
            // Actual card debit & fees are UNCONFIRMED — never classified automatically as capital/loan/personal!
            val starlinkUsdMinor = MoneyMath.majorToMinor(52L)
            val starlinkYerMinor = MoneyMath.convertToYerMinor(starlinkUsdMinor, "1562") // 8,122,400 minor = 81,224 YER
            val starlinkEntryId = insertSeedJournalEntry(
                db = db,
                entryNumber = "JV-20261011-0003",
                documentRef = "INIT-STARLINK-52USD",
                idempotencyKey = "seed-starlink-partner1-52usd",
                entryDate = AccountingEngine.ACCOUNTING_START_DATE,
                descriptionAr = "اشتراك ستارلينك (52 دولار × 1,562 = 81,224 ر.ي مرجعي) — مدفوع من الشريك الأول بانتظار اعتماد التسوية",
                sourceModule = "PARTNER_EXPENSE_PENDING",
                currency = "USD",
                originalAmountMinor = starlinkUsdMinor,
                exchangeRateStr = "1562",
                status = EntryStatus.PENDING_APPROVAL,
                approvalState = ApprovalState.PENDING,
                notes = "بطاقة فيزا الكريمي — الخصم الفعلي والرسوم الإضافية غير مؤكدين. لا يُصنف كرأس مال أو قرض تلقائياً.",
                lines = listOf(
                    JournalLineDraft(
                        accountCode = AccountCodes.EXP_INTERNET_SUBS,
                        debitYerMinor = starlinkYerMinor,
                        currency = "USD",
                        originalDebitMinor = starlinkUsdMinor,
                        partnerId = 1L,
                        memoAr = "اشتراك إنترنت ستارلينك (مرجعي)",
                    ),
                    JournalLineDraft(
                        accountCode = AccountCodes.PARTNER_PENDING_SETTLEMENT,
                        creditYerMinor = starlinkYerMinor,
                        currency = "USD",
                        originalCreditMinor = starlinkUsdMinor,
                        partnerId = 1L,
                        memoAr = "مصاريف عمل مدفوعة من الشريك الأول — بانتظار اعتماد التسوية",
                    ),
                ),
            )
            db.partnerDao().insertTransaction(
                PartnerTransactionEntity(
                    partnerId = 1L,
                    type = "EXPENSE_ON_BEHALF",
                    descriptionAr = "اشتراك ستارلينك الشهري (Starlink)",
                    currency = "USD",
                    originalAmountMinor = starlinkUsdMinor,
                    exchangeRateStr = "1562",
                    exchangeRateDate = AccountingEngine.ACCOUNTING_START_DATE,
                    exchangeRateSource = "سعر مرجعي أولي",
                    yerEquivalentMinor = starlinkYerMinor,
                    actualCardDebitMinor = null, // Unconfirmed!
                    feesMinor = null, // Unconfirmed!
                    paymentMethod = "بطاقة فيزا الكريمي",
                    evidenceNote = "بانتظار إرفاق إشعار الخصم الفعلي ورسوم البطاقة",
                    settlementStatus = "PENDING_APPROVAL",
                    isAmountConfirmed = false,
                    date = AccountingEngine.ACCOUNTING_START_DATE,
                    journalEntryId = starlinkEntryId,
                )
            )

            db.financeOpsDao().insertAuditLog(
                AuditLogEntity(
                    action = "SYSTEM_INIT",
                    module = "CORE",
                    entityId = "SPIDER-NET",
                    summaryAr = "تهيئة نظام سبايدر نت المحاسبي بالبيانات المؤكدة فقط",
                    details = "تاريخ البدء: 2026-10-11 | الإيجار والكهرباء: 45,000 ر.ي غير مدفوع | ستارلينك: 52 دولار (81,224 ر.ي مرجعي) بانتظار الاعتماد | بقية الأرصدة معلّمة كغير مؤكدة.",
                )
            )
        }
        // Keep compiler happy if engine reference is used for future checks
        check(engine != null)
    }

    private suspend fun insertSeedJournalEntry(
        db: SpiderNetDatabase,
        entryNumber: String,
        documentRef: String,
        idempotencyKey: String,
        entryDate: String,
        descriptionAr: String,
        sourceModule: String,
        currency: String,
        originalAmountMinor: Long,
        exchangeRateStr: String,
        status: String,
        approvalState: String,
        notes: String,
        lines: List<JournalLineDraft>,
    ): Long {
        val totalYer = lines.sumOf { it.debitYerMinor }
        require(totalYer == lines.sumOf { it.creditYerMinor }) { "Seed journal entry must be balanced!" }
        val entryId = db.journalDao().insertEntry(
            JournalEntryEntity(
                entryNumber = entryNumber,
                documentRef = documentRef,
                idempotencyKey = idempotencyKey,
                entryDate = entryDate,
                descriptionAr = descriptionAr,
                sourceModule = sourceModule,
                currency = currency,
                originalAmountMinor = originalAmountMinor,
                exchangeRateStr = exchangeRateStr,
                exchangeRateDate = entryDate,
                yerEquivalentMinor = totalYer,
                status = status,
                approvalState = approvalState,
                notes = notes,
            )
        )
        db.journalDao().insertLines(
            lines.map { line ->
                JournalLineEntity(
                    entryId = entryId,
                    accountCode = line.accountCode,
                    debitYerMinor = line.debitYerMinor,
                    creditYerMinor = line.creditYerMinor,
                    currency = line.currency,
                    originalDebitMinor = line.originalDebitMinor,
                    originalCreditMinor = line.originalCreditMinor,
                    memoAr = line.memoAr,
                    partnerId = line.partnerId,
                    posId = line.posId,
                    supplierId = line.supplierId,
                )
            }
        )
        return entryId
    }

    fun buildStandardChartOfAccounts(): List<AccountEntity> = listOf(
        // ASSETS (1xxx)
        AccountEntity(AccountCodes.CASH_MAIN, "الصندوق النقدي الرئيسي", "Main Cash Box", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = true, openingBalanceConfirmed = false, isCashAccount = true, accountKind = AccountKind.CASH, descriptionAr = "الرصيد الافتتاحي غير مؤكد — يجب تأكيده عبر الجرد."),
        AccountEntity(AccountCodes.WALLET_MAIN, "المحافظ الإلكترونية", "Digital Wallets", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = true, openingBalanceConfirmed = false, isCashAccount = true, accountKind = AccountKind.WALLET, descriptionAr = "الرصيد الافتتاحي غير مؤكد."),
        AccountEntity(AccountCodes.BANK_MAIN, "الحسابات البنكية", "Bank Accounts", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = true, openingBalanceConfirmed = false, isCashAccount = true, accountKind = AccountKind.BANK, descriptionAr = "الرصيد الافتتاحي غير مؤكد."),
        AccountEntity(AccountCodes.POS_RECEIVABLES, "ذمم نقاط البيع", "POS Receivables", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = true, openingBalanceConfirmed = false, descriptionAr = "المبالغ المستحقة على نقاط البيع من مبيعات الجملة أو التصريف المؤكدة."),
        AccountEntity(AccountCodes.INVENTORY_CARDS, "مخزون كروت الإنترنت — المستودع", "Card Inventory — Warehouse", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = true, openingBalanceConfirmed = false, descriptionAr = "الكروت المملوكة للشركة داخل المستودع الرئيسي."),
        AccountEntity(AccountCodes.INVENTORY_CONSIGNMENT, "مخزون كروت بالتصريف لدى نقاط البيع", "Consignment Inventory", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = false, openingBalanceConfirmed = true, descriptionAr = "تبقى مملوكة للشركة حتى يتحقق البيع الفعلي وفق الاتفاق."),
        AccountEntity(AccountCodes.FIXED_ASSETS, "الأصول الثابتة ومعدات الشبكة", "Fixed Assets & Network Equipment", AccountType.ASSET, NormalBalance.DEBIT, isUnknownOpening = true, openingBalanceConfirmed = false, descriptionAr = "راوترات، ميكروتيك، سويتشات، مودمات، كابلات، سيرفرات."),
        AccountEntity(AccountCodes.ACCUM_DEPRECIATION, "مجمع إهلاك الأصول الثابتة", "Accumulated Depreciation", AccountType.ASSET, NormalBalance.CREDIT, descriptionAr = "حساب مقابل للأصل — لا يُفعل الإهلاك إلا بعد اعتماد السياسة."),

        // LIABILITIES (2xxx)
        AccountEntity(AccountCodes.SUPPLIER_PAYABLES, "ذمم الموردين", "Supplier Payables", AccountType.LIABILITY, NormalBalance.CREDIT, isUnknownOpening = true, openingBalanceConfirmed = false, descriptionAr = "فواتير الموردين المستحقة غير المدفوعة."),
        AccountEntity(AccountCodes.EXPENSE_ACCRUALS, "مصروفات تشغيلية مستحقة", "Operating Expense Accruals", AccountType.LIABILITY, NormalBalance.CREDIT, descriptionAr = "الإيجار والكهرباء وأي مصروفات أُثبتت قبل سدادها."),
        AccountEntity(AccountCodes.PARTNER_PENDING_SETTLEMENT, "مصاريف عمل مدفوعة من شريك — بانتظار اعتماد التسوية", "Partner-Paid Business Expenses — Pending Settlement Approval", AccountType.LIABILITY, NormalBalance.CREDIT, descriptionAr = "حساب مؤقت للمصروفات المدفوعة من شريك مثل اشتراك ستارلينك حتى تأكيد الخصم الفعلي واعتماد التسوية."),
        AccountEntity(AccountCodes.PARTNER_SETTLEMENT_LIABILITY, "التزامات تسوية الشركاء المعتمدة", "Approved Partner Settlement Liabilities", AccountType.LIABILITY, NormalBalance.CREDIT, descriptionAr = "مستحقات معتمدة للشركاء بانتظار التعويض النقدي."),
        AccountEntity(AccountCodes.LOANS_PAYABLE, "القروض والتمويل", "Loans Payable", AccountType.LIABILITY, NormalBalance.CREDIT, descriptionAr = "القروض التزامات وليست إيرادات."),
        AccountEntity(AccountCodes.OTHER_OBLIGATIONS, "التزامات أخرى", "Other Obligations", AccountType.LIABILITY, NormalBalance.CREDIT),
        AccountEntity(AccountCodes.PROFIT_DIST_PAYABLE, "توزيعات أرباح معتمدة مستحقة", "Approved Distributions Payable", AccountType.LIABILITY, NormalBalance.CREDIT),

        // EQUITY (3xxx)
        AccountEntity(AccountCodes.PARTNER_1_CAPITAL, "رأس مال الشريك الأول", "Partner 1 Capital", AccountType.EQUITY, NormalBalance.CREDIT, isUnknownOpening = true, openingBalanceConfirmed = false, descriptionAr = "نسبة الملكية 50% — مبلغ رأس المال غير مؤكد."),
        AccountEntity(AccountCodes.PARTNER_2_CAPITAL, "رأس مال الشريك الثاني", "Partner 2 Capital", AccountType.EQUITY, NormalBalance.CREDIT, isUnknownOpening = true, openingBalanceConfirmed = false, descriptionAr = "نسبة الملكية 50% — مبلغ رأس المال غير مؤكد."),
        AccountEntity(AccountCodes.PARTNER_1_CURRENT, "جاري الشريك الأول", "Partner 1 Current Account", AccountType.EQUITY, NormalBalance.CREDIT),
        AccountEntity(AccountCodes.PARTNER_2_CURRENT, "جاري الشريك الثاني", "Partner 2 Current Account", AccountType.EQUITY, NormalBalance.CREDIT),
        AccountEntity(AccountCodes.RETAINED_EARNINGS, "الأرباح المحتجزة", "Retained Earnings", AccountType.EQUITY, NormalBalance.CREDIT),
        AccountEntity(AccountCodes.PARTNER_1_DRAWINGS, "مسحوبات الشريك الأول", "Partner 1 Withdrawals", AccountType.EQUITY, NormalBalance.DEBIT, descriptionAr = "المسحوبات الشخصية تخفض حقوق الملكية وليست مصروفاً تشغيلياً."),
        AccountEntity(AccountCodes.PARTNER_2_DRAWINGS, "مسحوبات الشريك الثاني", "Partner 2 Withdrawals", AccountType.EQUITY, NormalBalance.DEBIT, descriptionAr = "المسحوبات الشخصية تخفض حقوق الملكية وليست مصروفاً تشغيلياً."),
        AccountEntity(AccountCodes.APPROVED_DISTRIBUTIONS, "توزيعات أرباح معتمدة", "Approved Profit Distributions", AccountType.EQUITY, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.OPENING_BALANCE_EQUITY, "حساب تسوية الأرصدة الافتتاحية", "Opening Balance Clearing", AccountType.EQUITY, NormalBalance.CREDIT, descriptionAr = "حساب وسيط مؤقت عند تأكيد الأرصدة الافتتاحية الحقيقية."),

        // REVENUE (4xxx)
        AccountEntity(AccountCodes.REV_DIRECT_SALES, "إيرادات مبيعات الكروت المباشرة", "Direct Card Sales Revenue", AccountType.REVENUE, NormalBalance.CREDIT),
        AccountEntity(AccountCodes.REV_WHOLESALE_SALES, "إيرادات مبيعات الجملة والتصريف المؤكد", "Wholesale & Confirmed Consignment Revenue", AccountType.REVENUE, NormalBalance.CREDIT),
        AccountEntity(AccountCodes.REV_OTHER, "إيرادات تشغيلية أخرى معتمدة", "Other Approved Revenue", AccountType.REVENUE, NormalBalance.CREDIT),

        // EXPENSES (5xxx)
        AccountEntity(AccountCodes.EXP_COGS_CARDS, "تكلفة الكروت المباعة", "Card Cost of Goods Sold", AccountType.EXPENSE, NormalBalance.DEBIT, descriptionAr = "تُسجل فقط عند توفر تكلفة شراء مؤكدة — لا تُستنتج من سعر البيع."),
        AccountEntity(AccountCodes.EXP_INTERNET_SUBS, "اشتراكات الإنترنت والمزودين (ستارلينك وغيرها)", "Internet Subscriptions", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_RENT, "مصروف الإيجار", "Rent Expense", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_ELECTRICITY, "مصروف الكهرباء والطاقة", "Electricity Expense", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_MAINTENANCE, "الصيانة والدعم الفني", "Maintenance Expense", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_SALARIES, "الرواتب والأجور", "Salaries Expense", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_TRANSPORT, "المواصلات والنقل", "Transportation Expense", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_DEPRECIATION, "مصروف الإهلاك", "Depreciation Expense", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_FX_FEES, "فروق العملة ورسوم البطاقات", "FX Differences & Card Fees", AccountType.EXPENSE, NormalBalance.DEBIT),
        AccountEntity(AccountCodes.EXP_OTHER, "مصروفات تشغيلية أخرى", "Other Operating Expenses", AccountType.EXPENSE, NormalBalance.DEBIT),
    )
}
