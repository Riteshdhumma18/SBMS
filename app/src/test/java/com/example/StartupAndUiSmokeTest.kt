package com.example

import android.content.Context
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiInsightState
import com.example.ai.BusinessAiService
import com.example.core.preferences.AppPreferences
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.UserRole
import com.example.data.repository.DemoDataProvider
import com.example.domain.accounting.DashboardAnalyticsEngine
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.DeterministicBusinessSummary
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.inventory.SmartInventoryEngine
import com.example.ui.auth.AuthScreen
import com.example.ui.navigation.OfflinePreviewShell
import com.example.ui.screens.AccountingScreen
import com.example.ui.screens.AddCustomerNoteDialog
import com.example.ui.screens.AiAnalystScreen
import com.example.ui.screens.BranchesScreen
import com.example.ui.screens.BusinessOnboardingScreen
import com.example.ui.screens.BusinessSettingsScreen
import com.example.ui.screens.CollectCustomerPaymentDialog
import com.example.ui.screens.CustomCategoryDialog
import com.example.ui.screens.CustomerDetailScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EmployeesScreen
import com.example.ui.screens.ExpenseDetailDialog
import com.example.ui.screens.ExpenseEntryDialog
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.InvoiceDetailDialog
import com.example.ui.screens.ModulesCatalogScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.OperationsHubScreen
import com.example.data.model.InvoiceType
import com.example.ui.screens.PartiesScreen
import com.example.ui.screens.PosBillingScreen
import com.example.ui.screens.DocumentScannerScreen
import com.example.ui.screens.PredictiveAnalyticsScreen
import com.example.ui.screens.PurchaseDetailDialog
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.screens.PurchaseEntryScreen
import com.example.ui.screens.PurchasesScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SalesScreen
import com.example.ui.screens.SmartInventoryScreen
import com.example.ui.screens.StockHistoryScreen
import com.example.ui.screens.SupplierDetailScreen
import com.example.ui.theme.VyaparTheme
import com.example.ui.viewmodel.AiAnalystViewModel
import com.example.ui.viewmodel.GstSandboxViewModel
import com.example.ui.viewmodel.WorkspaceDashboardData
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupAndUiSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun ensureFirebase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setProjectId("test-project")
                    .setApplicationId("1:1234567890:android:abcdef")
                    .setApiKey("test-key")
                    .build()
            )
        }
    }

    private fun buildDemoDashboardData(): WorkspaceDashboardData {
        val snapshot = DemoDataProvider.buildDemoSnapshot()
        val biz = DemoDataProvider.demoBusiness
        val summary = FinancialCalculator.computeSummary(
            invoices = snapshot.invoices,
            expenses = snapshot.expenses,
            products = snapshot.products,
            parties = snapshot.parties,
            paymentTransactions = snapshot.paymentTransactions
        )
        val analytics = DashboardAnalyticsEngine.compute(
            invoices = snapshot.invoices,
            expenses = snapshot.expenses,
            products = snapshot.products,
            parties = snapshot.parties,
            filter = DashboardDateFilter.THIS_MONTH
        )
        val smart = SmartInventoryEngine.analyze(
            products = snapshot.products,
            invoices = snapshot.invoices,
            stockMovements = snapshot.stockMovements
        )
        return WorkspaceDashboardData(
            activeBusiness = biz,
            businesses = listOf(biz),
            activeRole = UserRole.OWNER,
            businessSettings = BusinessSettings(
                businessId = biz.id,
                ownerId = biz.ownerId,
                financialYearStartMonth = biz.financialYearStartMonth,
                invoicePrefix = biz.invoicePrefix,
                gstRegistered = biz.gstRegistered,
                compositionScheme = biz.compositionScheme
            ),
            snapshot = snapshot,
            summary = summary,
            analytics = analytics,
            smartInventory = smart,
            dateFilter = DashboardDateFilter.THIS_MONTH,
            isDemoMode = true
        )
    }

    @Test
    fun mainActivity_launchesWithoutCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity)
                assertTrue(!activity.isFinishing)
            }
        }
    }

    @Test
    fun authScreen_composesWithoutCrash() {
        composeRule.setContent {
            VyaparTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun dashboardScreen_composesWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                DashboardScreen(
                    dashboardState = state,
                    onSelectDateFilter = {},
                    onSelectCustomDateRange = { _, _ -> },
                    onCreateBusinessClick = {},
                    onEnableDemoMode = {},
                    onExitDemoMode = {},
                    onTriggerQuickAction = {},
                    onOpenSales = {},
                    onOpenInventory = {},
                    onOpenReports = {},
                    onOpenExpenses = {},
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun salesAndPosScreens_composeWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                SalesScreen(
                    dashboardState = state,
                    initialFilterKey = "ALL",
                    onCreateBillClick = {},
                    onResumeDraftClick = {},
                    onRecordPurchaseClick = {},
                    onOpenGstEngine = {},
                    onRecordPayment = { _, _, _, _ -> },
                    onIssueCreditNoteReturn = { _, _, _, _, _ -> },
                    onCancelInvoice = {},
                    onNotify = { _, _ -> },
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun posBillingScreen_composesWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                PosBillingScreen(
                    dashboardState = state,
                    mutationState = MutationState.Idle,
                    draftInvoiceId = null,
                    onSaveOrFinalize = { _, _, _, _ -> },
                    onCreateCustomer = { _, _ -> },
                    onNotify = { _, _ -> },
                    onOpenInvoiceDetail = {},
                    onExitToSales = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun inventoryAndReportsScreens_composeWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                InventoryScreen(
                    dashboardState = state,
                    initialFilterKey = "ALL",
                    onAddProductClick = {},
                    onEditProduct = {},
                    onAdjustStock = {},
                    onTransferStock = {},
                    onPrintLabel = {},
                    onArchiveOrRestore = { _, _ -> },
                    onDeleteProduct = {},
                    onImportProducts = { _, _ -> },
                    onNotify = { _, _ -> },
                    onOpenSmartInventory = {},
                    onOpenStockHistory = {},
                    onManageBranches = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun smartInventoryAndHistory_composeWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                SmartInventoryScreen(
                    dashboardState = state,
                    initialBucketKey = "LOW_STOCK",
                    onAdjustStock = {},
                    onTransferStock = {},
                    onOpenStockHistory = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun stockHistory_composesWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                StockHistoryScreen(dashboardState = state, onExitDemoMode = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun reportsScreen_composesWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                ReportsScreen(
                    dashboardState = state,
                    onSelectDateFilter = {},
                    onSelectCustomDateRange = { _, _ -> },
                    onOpenSales = {},
                    onOpenExpenses = {},
                    onOpenInventory = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun secondaryScreens_composeWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                MoreHubScreen(
                    dashboardState = state,
                    onOpenExpenses = {},
                    onOpenParties = {},
                    onOpenGstSandbox = {},
                    onOpenAiAnalyst = {},
                    onOpenModulesCatalog = {},
                    onOpenBusinessSettings = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun expensesScreen_composesWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                ExpensesScreen(dashboardState = state, onAddExpenseClick = {}, onExitDemoMode = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun partiesScreen_composesWithDemoData() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                PartiesScreen(dashboardState = state, onAddPartyClick = {}, onExitDemoMode = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun operationsModulesAiSettingsOnboarding_composeWithoutCrash() {
        val state = UiState.Success(buildDemoDashboardData())
        val fakeAi = object : BusinessAiService {
            override fun streamBusinessInsight(
                business: BusinessProfile,
                summary: DeterministicBusinessSummary,
                question: String
            ): Flow<AiInsightState> = flowOf(AiInsightState.Idle)
        }
        val aiVm = AiAnalystViewModel(fakeAi)
        val gstVm = GstSandboxViewModel()
        composeRule.setContent {
            VyaparTheme {
                OperationsHubScreen(sandboxViewModel = gstVm)
                ModulesCatalogScreen(onNavigateToModule = {})
                AiAnalystScreen(dashboardState = state, aiViewModel = aiVm, onCreateBusinessClick = {})
                BusinessSettingsScreen(
                    dashboardState = state,
                    preferences = AppPreferences(demoModeEnabled = true),
                    mutationState = MutationState.Idle,
                    onStartOnboarding = {},
                    onSelectBusiness = {},
                    onUpdateBusiness = { _, _ -> },
                    onUpdateBusinessSettings = { _, _, _ -> },
                    onUpdateUserProfile = { _, _, _, _ -> },
                    onAddOrUpdateMember = { _, _, _, _, _, _, _ -> },
                    onRemoveMember = { _, _, _ -> },
                    onClearMutationState = {},
                    onToggleDemoMode = {},
                    onSelectTheme = {}
                )
                BusinessOnboardingScreen(
                    userProfile = null,
                    mutationState = MutationState.Idle,
                    hasExistingBusinesses = false,
                    onSubmitOnboarding = { _, _ -> },
                    onTryDemoMode = {},
                    onNavigateBack = {},
                    onClearError = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun invoiceDetailDialog_composesWithDemoData() {
        val demo = buildDemoDashboardData()
        val invoice = demo.snapshot.invoices.first()
        val biz = demo.activeBusiness!!
        val party = demo.snapshot.parties.firstOrNull { it.id == invoice.partyId }
        composeRule.setContent {
            VyaparTheme {
                InvoiceDetailDialog(
                    business = biz,
                    invoice = invoice,
                    party = party,
                    payments = demo.snapshot.paymentTransactions,
                    auditLogs = demo.snapshot.invoiceAuditLogs,
                    isDemoMode = true,
                    canEditSales = true,
                    canIssueCreditNoteReturn = true,
                    onDismiss = {},
                    onResumeDraft = {},
                    onRecordPayment = { _, _, _, _ -> },
                    onIssueCreditNoteReturn = { _, _, _, _, _ -> },
                    onCancelInvoice = {},
                    onNotify = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).assertExists()
    }

    @Test
    fun offlinePreviewShell_navigatesToSalesAndPosBilling() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_sales").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sales_create_bill_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pos_search_input").assertExists()
    }

    @Test
    fun purchasesAndSupplierScreens_composeWithDemoData() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        val supplierId = demo.snapshot.parties.first { it.isSupplierAccount }.id
        composeRule.setContent {
            VyaparTheme {
                PurchasesScreen(
                    dashboardState = state,
                    onNewPurchaseBill = {},
                    onNewPurchaseOrder = {},
                    onOpenSuppliers = {},
                    onInspectPurchase = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("purchases_list").performScrollToNode(hasTestTag("purchases_search_input"))
        composeRule.onNodeWithTag("purchases_search_input").assertExists()
        composeRule.onNodeWithTag("purchases_tab_itc_ledger").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
        assertTrue(supplierId.isNotBlank())
    }

    @Test
    fun purchaseEntryAndSupplierDetailAndDialog_composeWithoutCrash() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        val biz = demo.activeBusiness!!
        val supplier = demo.snapshot.parties.first { it.isSupplierAccount }
        val purchaseBill = demo.snapshot.invoices.first { it.parsedType == InvoiceType.PURCHASE_BILL }
        composeRule.setContent {
            VyaparTheme {
                PurchaseEntryScreen(
                    mode = InvoiceType.PURCHASE_BILL.name,
                    convertFromPoId = null,
                    preselectedSupplierId = supplier.id,
                    dashboardState = state,
                    mutationState = MutationState.Idle,
                    onSaveOrFinalize = { _, _, _, _ -> },
                    onQuickAddSupplier = {},
                    onNotify = { _, _ -> },
                    onExitBack = {}
                )
                SupplierDetailScreen(
                    supplierId = supplier.id,
                    dashboardState = state,
                    onEditSupplier = {},
                    onToggleArchive = {},
                    onNewPurchaseBill = {},
                    onNewPurchaseOrder = {},
                    onInspectInvoice = {}
                )
                PurchaseDetailDialog(
                    business = biz,
                    invoice = purchaseBill,
                    payments = demo.snapshot.paymentTransactions,
                    auditLogs = demo.snapshot.invoiceAuditLogs,
                    itcRecords = demo.snapshot.inputTaxRecords,
                    canManagePurchases = true,
                    onDismiss = {},
                    onConvertPoToBill = {},
                    onRecordSupplierPayment = { _, _, _, _, _, _ -> },
                    onIssueDebitNoteReturn = { _, _, _, _, _, _ -> },
                    onCancelPurchase = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).assertExists()
    }

    @Test
    fun offlinePreviewShell_navigatesToPurchasesAndItcLedger() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_purchases").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("purchases_list").performScrollToNode(hasTestTag("purchases_search_input"))
        composeRule.onNodeWithTag("purchases_search_input").assertExists()
        composeRule.onNodeWithTag("purchases_tab_itc_ledger").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun customersCrmAndDialogs_composeWithDemoData() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        val customer = demo.snapshot.parties.first { it.isCustomerAccount }
        val openInvoices = demo.snapshot.invoices.filter { it.partyId == customer.id && it.outstandingPaise > 0L }
        composeRule.setContent {
            VyaparTheme {
                CustomersScreen(
                    dashboardState = state,
                    onAddCustomerClick = {},
                    onCustomerClick = {},
                    onEditCustomerClick = {},
                    onToggleArchiveCustomer = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customers_list").performScrollToNode(hasTestTag("customers_search_input"))
        composeRule.onNodeWithTag("customers_search_input").assertExists()
        composeRule.onNodeWithTag("customers_seg_high_value").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(openInvoices.isNotEmpty())
    }

    @Test
    fun customerDetailAndCrmDialogs_composeWithoutCrash() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        val customer = demo.snapshot.parties.first { it.id == "demo_party1" }
        val openInvoices = demo.snapshot.invoices.filter { it.partyId == customer.id && it.outstandingPaise > 0L }
        composeRule.setContent {
            VyaparTheme {
                CustomerDetailScreen(
                    customerId = customer.id,
                    dashboardState = state,
                    onEditCustomer = {},
                    onAddNote = {},
                    onDeleteNote = {},
                    onCollectPayment = { _, _ -> },
                    onNewBill = {},
                    onToggleArchive = {},
                    onOpenInvoice = {},
                    onExitDemoMode = {}
                )
                AddCustomerNoteDialog(
                    customer = customer,
                    onDismiss = {},
                    onSubmit = {}
                )
                CollectCustomerPaymentDialog(
                    customerName = customer.name,
                    openInvoices = openInvoices,
                    onDismiss = {},
                    onSubmit = { _, _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_detail_list").assertExists()
    }

    @Test
    fun offlinePreviewShell_navigatesToCustomersCrm() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_customers").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customers_list").performScrollToNode(hasTestTag("customers_search_input"))
        composeRule.onNodeWithTag("customers_search_input").assertExists()
    }

    @Test
    fun expenseDialogs_composeWithoutCrash() {
        val demo = buildDemoDashboardData()
        val sampleExpense = demo.snapshot.expenses.first()
        composeRule.setContent {
            VyaparTheme {
                ExpenseEntryDialog(
                    customCategories = demo.snapshot.customExpenseCategories,
                    receiptOcrService = null,
                    onDismiss = {},
                    onSubmit = {}
                )
                CustomCategoryDialog(
                    onDismiss = {},
                    onSubmit = {}
                )
                ExpenseDetailDialog(
                    expense = sampleExpense,
                    canReverse = true,
                    onDismiss = {},
                    onReverse = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(isDialog())[0].assertExists()
    }

    @Test
    fun accountingScreen_switchesAllFourTabs() {
        val state = UiState.Success(buildDemoDashboardData())
        composeRule.setContent {
            VyaparTheme {
                AccountingScreen(
                    dashboardState = state,
                    onPostManualJournal = {},
                    onReverseJournal = { _, _ -> },
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accounting_list").assertExists()
        composeRule.onNodeWithTag("accounting_tab_chart_of_accounts").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accounting_tab_journals").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accounting_tab_general_ledger").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accounting_tab_trial_balance").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onRoot().assertExists()
    }

    @Test
    fun offlinePreviewShell_navigatesToAccounting() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_hub_list").performScrollToNode(hasTestTag("more_accounting"))
        composeRule.onNodeWithTag("more_accounting").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accounting_list").assertExists()
    }

    @Test
    fun reportsScreen_switchesBasisReportsFiltersAndGeneratesPdf() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        composeRule.setContent {
            VyaparTheme {
                ReportsScreen(
                    dashboardState = state,
                    onSelectDateFilter = {},
                    onSelectCustomDateRange = { _, _ -> },
                    onOpenSales = {},
                    onOpenExpenses = {},
                    onOpenInventory = {},
                    onExitDemoMode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reports_list").assertExists()

        // Toggle Cash vs Accrual basis
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("report_basis_cash"))
        composeRule.onNodeWithTag("report_basis_cash").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_basis_accrual").performClick()
        composeRule.waitForIdle()

        // Verify waterfall chart renders
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("chart_pnl_waterfall"))
        composeRule.onNodeWithTag("chart_pnl_waterfall").assertExists()

        // Switch across report strip
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_type_strip"))
        composeRule.onNodeWithTag("reports_type_strip").performScrollToNode(hasTestTag("report_chip_tax_summary"))
        composeRule.onNodeWithTag("report_chip_tax_summary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reports_type_strip").performScrollToNode(hasTestTag("report_chip_cash_flow"))
        composeRule.onNodeWithTag("report_chip_cash_flow").performClick()
        composeRule.waitForIdle()

        // Verify filter bottom sheet opens and applies cleanly
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_open_filters_btn"))
        composeRule.onNodeWithTag("reports_open_filters_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_filters_apply_btn").assertExists().performClick()
        composeRule.waitForIdle()

        // Verify export utility builds valid CSV & PDF/CSV filenames
        val report = com.example.domain.accounting.FinancialReportEngine.generateReport(
            reportType = com.example.domain.accounting.FinancialReportType.PROFIT_AND_LOSS,
            snapshot = demo.snapshot,
            filters = com.example.domain.accounting.ReportFilterState(),
            dateWindow = com.example.domain.accounting.FinancialReportEngine.resolvePresetWindow(
                com.example.domain.accounting.ReportDatePreset.ALL_TIME
            )
        )
        val csv = com.example.core.util.ReportExportUtility.exportCsv(demo.activeBusiness!!, report)
        assertTrue(csv.contains("Profit & Loss Statement"))
        assertTrue(com.example.core.util.ReportExportUtility.suggestedFilename(report, "pdf").endsWith(".pdf"))
        assertTrue(com.example.core.util.ReportExportUtility.suggestedFilename(report, "csv").endsWith(".csv"))
    }

    @Test
    fun predictiveAnalyticsScreen_switchesAllFiveTabsWithPrivacyBanner() {
        val demo = buildDemoDashboardData()
        composeRule.setContent {
            VyaparTheme {
                PredictiveAnalyticsScreen(snapshot = demo.snapshot)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("predictive_list").assertExists()
        composeRule.onNodeWithTag("predictive_privacy_banner").assertExists()

        // Switch across all 5 tabs
        listOf("sales", "inventory", "customers", "expenses", "health").forEach { key ->
            composeRule.onNodeWithTag("predictive_tab_$key").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("predictive_list").assertExists()
        }
        composeRule.onNodeWithTag("predictive_privacy_banner").assertExists()
    }

    @Test
    fun offlinePreviewShell_navigatesToLocalPredictiveAnalytics() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_hub_list").performScrollToNode(hasTestTag("more_predictive_analytics"))
        composeRule.onNodeWithTag("more_predictive_analytics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("predictive_list").assertExists()
        composeRule.onNodeWithTag("predictive_privacy_banner").assertExists()
    }

    @Test
    fun documentScannerScreen_manualReviewRequiresExplicitCheckboxBeforePost() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        composeRule.setContent {
            VyaparTheme {
                DocumentScannerScreen(
                    dashboardState = state,
                    documentService = null
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("doc_safety_banner").assertExists()
        composeRule.onNodeWithTag("doc_type_expense_receipt").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document_scanner_list").performScrollToNode(hasTestTag("doc_manual_review_btn"))
        composeRule.onNodeWithTag("doc_manual_review_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document_scanner_list").performScrollToNode(hasTestTag("doc_review_card"))
        composeRule.onNodeWithTag("doc_review_card").assertExists()
        composeRule.onNodeWithTag("document_scanner_list").performScrollToNode(hasTestTag("doc_confirm_post_btn"))
        composeRule.onNodeWithTag("doc_confirm_post_btn").assertExists()
        composeRule.onNodeWithTag("doc_confirm_post_btn").assertIsNotEnabled()
    }

    @Test
    fun voiceAssistantScreen_blocksTransactionAndAnswersReadOnlyQuery() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        composeRule.setContent {
            VyaparTheme {
                VoiceAssistantScreen(
                    dashboardState = state,
                    aiService = null,
                    onNavigateAction = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_safety_banner").assertExists()
        composeRule.onNodeWithTag("voice_assistant_list").performScrollToNode(hasTestTag("voice_chip_0"))
        composeRule.onNodeWithTag("voice_chip_0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_assistant_list").performScrollToNode(hasTestTag("voice_response_card"))
        composeRule.onNodeWithTag("voice_response_card").assertExists()
        composeRule.onNodeWithTag("voice_text_input").performTextInput("Delete all invoices")
        composeRule.onNodeWithTag("voice_send_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_assistant_list").performScrollToNode(hasText("Blocked", substring = true, ignoreCase = true))
    }

    @Test
    fun offlinePreviewShell_navigatesToDocumentScannerAndVoiceAssistant() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_hub_list").performScrollToNode(hasTestTag("more_document_scanner"))
        composeRule.onNodeWithTag("more_document_scanner").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document_scanner_list").assertExists()

        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_hub_list").performScrollToNode(hasTestTag("more_voice_assistant"))
        composeRule.onNodeWithTag("more_voice_assistant").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_assistant_list").assertExists()
    }

    @Test
    fun employeesScreen_switchesAcrossTeamPermissionsAndActivityTabs() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        composeRule.setContent {
            VyaparTheme {
                EmployeesScreen(
                    dashboardState = state,
                    mutationState = MutationState.Idle
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("employees_list").assertExists()
        composeRule.onNodeWithTag("emp_tab_permissions").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permissions_matrix_list").assertExists()
        composeRule.onNodeWithTag("emp_tab_activity_log").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("employee_activity_list").assertExists()
    }

    @Test
    fun branchesScreen_switchesAcrossBranchesReportsAndTransfersTabs() {
        val demo = buildDemoDashboardData()
        val state = UiState.Success(demo)
        composeRule.setContent {
            VyaparTheme {
                BranchesScreen(
                    dashboardState = state,
                    mutationState = MutationState.Idle
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("branch_consolidated_banner").assertExists()
        composeRule.onNodeWithTag("branches_list").assertExists()
        composeRule.onNodeWithTag("branch_tab_reports").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("branch_reports_list").assertExists()
        composeRule.onNodeWithTag("branch_tab_transfers").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stock_transfers_list").assertExists()
    }

    @Test
    fun offlinePreviewShell_navigatesToEmployeesAndBranches() {
        composeRule.setContent {
            VyaparTheme {
                OfflinePreviewShell(onExitToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_hub_list").performScrollToNode(hasTestTag("more_employees"))
        composeRule.onNodeWithTag("more_employees").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("employees_list").assertExists()

        composeRule.onNodeWithTag("preview_nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_hub_list").performScrollToNode(hasTestTag("more_branches"))
        composeRule.onNodeWithTag("more_branches").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("branches_list").assertExists()
    }
}
