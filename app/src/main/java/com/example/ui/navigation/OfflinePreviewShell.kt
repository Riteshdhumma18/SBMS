package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.BusinessSettings
import com.example.data.model.ErpModuleId
import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.UserRole
import com.example.data.repository.DemoDataProvider
import com.example.domain.accounting.DashboardAnalyticsEngine
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.inventory.SmartInventoryEngine
import com.example.ui.components.VyaparTopBar
import com.example.ui.screens.AccountingScreen
import com.example.ui.screens.BranchesScreen
import com.example.ui.screens.CustomerDetailScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EmployeesScreen
import com.example.ui.screens.ExpenseDetailDialog
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.InvoiceDetailDialog
import com.example.ui.screens.ModulesCatalogScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.OperationsHubScreen
import com.example.ui.screens.PartiesScreen
import com.example.ui.screens.PosBillingScreen
import com.example.domain.voice.VoiceQuickActionTarget
import com.example.ui.screens.DocumentScannerScreen
import com.example.ui.screens.PredictiveAnalyticsScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.screens.PrintableBarcodeLabelDialog
import com.example.ui.screens.PurchaseDetailDialog
import com.example.ui.screens.PurchaseEntryScreen
import com.example.ui.screens.PurchasesScreen
import com.example.ui.screens.QuickActionType
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SalesScreen
import com.example.ui.screens.SmartInventoryScreen
import com.example.ui.screens.StockHistoryScreen
import com.example.ui.screens.SupplierDetailScreen
import com.example.ui.viewmodel.GstSandboxViewModel
import com.example.ui.viewmodel.WorkspaceDashboardData
import com.example.data.model.Product
import kotlinx.coroutines.launch
import kotlin.reflect.KClass

private data class PreviewNavItem(
    val route: VyaparRoute,
    val routeClass: KClass<out VyaparRoute>,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val PREVIEW_NAV_ITEMS = listOf(
    PreviewNavItem(VyaparRoute.Dashboard, VyaparRoute.Dashboard::class, "Home", Icons.Filled.Home, Icons.Outlined.Home, "preview_nav_home"),
    PreviewNavItem(VyaparRoute.Sales(), VyaparRoute.Sales::class, "Sales", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong, "preview_nav_sales"),
    PreviewNavItem(VyaparRoute.Inventory(), VyaparRoute.Inventory::class, "Inventory", Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "preview_nav_inventory"),
    PreviewNavItem(VyaparRoute.Reports, VyaparRoute.Reports::class, "Reports", Icons.Filled.Assessment, Icons.Outlined.Assessment, "preview_nav_reports"),
    PreviewNavItem(VyaparRoute.More, VyaparRoute.More::class, "More", Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz, "preview_nav_more")
)

/**
 * Strictly isolated offline preview shell backed purely by [DemoDataProvider].
 * Performs zero Firebase Auth or Cloud Firestore reads/writes.
 */
@Composable
fun OfflinePreviewShell(
    onExitToSignIn: () -> Unit
) {
    val gstSandboxViewModel: GstSandboxViewModel = viewModel(
        key = "preview_gst",
        factory = viewModelFactory { initializer { GstSandboxViewModel() } }
    )
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var dateFilter by remember { mutableStateOf(DashboardDateFilter.THIS_MONTH) }
    var customDateRange by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var productToPrintLabel by remember { mutableStateOf<Product?>(null) }
    var inspectedInvoice by remember { mutableStateOf<Invoice?>(null) }
    var inspectedPurchase by remember { mutableStateOf<Invoice?>(null) }
    var inspectedExpense by remember { mutableStateOf<Expense?>(null) }

    val snapshot = remember { DemoDataProvider.buildDemoSnapshot() }
    val demoBusiness = remember { DemoDataProvider.demoBusiness }
    val dashboardState = remember(dateFilter, customDateRange, snapshot) {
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
            filter = dateFilter,
            customStartMillis = customDateRange?.first,
            customEndMillis = customDateRange?.second
        )
        val smartInventory = SmartInventoryEngine.analyze(
            products = snapshot.products,
            invoices = snapshot.invoices,
            stockMovements = snapshot.stockMovements
        )
        UiState.Success(
            WorkspaceDashboardData(
                activeBusiness = demoBusiness,
                businesses = listOf(demoBusiness),
                activeRole = UserRole.OWNER,
                businessSettings = BusinessSettings(
                    businessId = demoBusiness.id,
                    ownerId = demoBusiness.ownerId,
                    financialYearStartMonth = demoBusiness.financialYearStartMonth,
                    invoicePrefix = demoBusiness.invoicePrefix,
                    gstRegistered = demoBusiness.gstRegistered,
                    compositionScheme = demoBusiness.compositionScheme
                ),
                snapshot = snapshot,
                summary = summary,
                analytics = analytics,
                smartInventory = smartInventory,
                dateFilter = dateFilter,
                customDateRange = customDateRange,
                isDemoMode = true
            )
        )
    }

    val notify: (String, Boolean) -> Unit = { msg, _ ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val notifySignInRequired: () -> Unit = {
        notify("Preview is read-only. Sign in with Google to save cloud records.", false)
    }

    val navigateSingleTop: (VyaparRoute) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateFilteredTab: (VyaparRoute) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = false }
            launchSingleTop = true
        }
    }

    val currentTitle = when {
        currentDestination?.hasRoute(VyaparRoute.PosBilling::class) == true -> "POS & GST Billing"
        currentDestination?.hasRoute(VyaparRoute.Purchases::class) == true -> "Purchases & ITC"
        currentDestination?.hasRoute(VyaparRoute.PurchaseEntry::class) == true -> "Purchase Entry"
        currentDestination?.hasRoute(VyaparRoute.SupplierDetail::class) == true -> "Supplier Ledger"
        currentDestination?.hasRoute(VyaparRoute.Customers::class) == true -> "Customers & CRM"
        currentDestination?.hasRoute(VyaparRoute.CustomerDetail::class) == true -> "Customer Profile"
        currentDestination?.hasRoute(VyaparRoute.SmartInventory::class) == true -> "Smart Inventory"
        currentDestination?.hasRoute(VyaparRoute.StockHistory::class) == true -> "Stock Audit Log"
        currentDestination?.hasRoute(VyaparRoute.Expenses::class) == true -> "Expenses"
        currentDestination?.hasRoute(VyaparRoute.Accounting::class) == true -> "Accounting & Ledger"
        currentDestination?.hasRoute(VyaparRoute.Parties::class) == true -> "Customers & Suppliers"
        currentDestination?.hasRoute(VyaparRoute.Operations::class) == true -> "GST & POS Engine"
        currentDestination?.hasRoute(VyaparRoute.Modules::class) == true -> "All 16 Modules"
        currentDestination?.hasRoute(VyaparRoute.DocumentScanner::class) == true -> "Document Scanner"
        currentDestination?.hasRoute(VyaparRoute.VoiceAssistant::class) == true -> "Voice Assistant"
        currentDestination?.hasRoute(VyaparRoute.PredictiveAnalytics::class) == true -> "Predictive Analytics"
        currentDestination?.hasRoute(VyaparRoute.Employees::class) == true -> "Employees & Access"
        currentDestination?.hasRoute(VyaparRoute.Branches::class) == true -> "Branches & Transfers"
        else -> PREVIEW_NAV_ITEMS.firstOrNull { currentDestination?.hasRoute(it.routeClass) == true }?.label ?: "VyaparOS"
    }

    val isSalesChild = currentDestination?.hasRoute(VyaparRoute.PosBilling::class) == true
    val isInventoryChild = currentDestination?.hasRoute(VyaparRoute.SmartInventory::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.StockHistory::class) == true
    val isMoreChild = currentDestination?.hasRoute(VyaparRoute.Expenses::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Accounting::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Purchases::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.PurchaseEntry::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.SupplierDetail::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Customers::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.CustomerDetail::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Parties::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Operations::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Modules::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.DocumentScanner::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.VoiceAssistant::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.PredictiveAnalytics::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Employees::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Branches::class) == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                VyaparTopBar(
                    title = currentTitle,
                    activeBusinessName = demoBusiness.name,
                    isDemoMode = true,
                    onSwitchBusinessClick = onExitToSignIn,
                    onSettingsClick = onExitToSignIn
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        PREVIEW_NAV_ITEMS.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.routeClass) == true ||
                                (dest.routeClass == VyaparRoute.Sales::class && isSalesChild) ||
                                (dest.routeClass == VyaparRoute.Inventory::class && isInventoryChild) ||
                                (dest.routeClass == VyaparRoute.More::class && isMoreChild)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateSingleTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail {
                        Spacer(modifier = Modifier.height(8.dp))
                        PREVIEW_NAV_ITEMS.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.routeClass) == true ||
                                (dest.routeClass == VyaparRoute.Sales::class && isSalesChild) ||
                                (dest.routeClass == VyaparRoute.Inventory::class && isInventoryChild) ||
                                (dest.routeClass == VyaparRoute.More::class && isMoreChild)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateSingleTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = VyaparRoute.Dashboard,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<VyaparRoute.Dashboard> {
                        DashboardScreen(
                            dashboardState = dashboardState,
                            onSelectDateFilter = { dateFilter = it },
                            onSelectCustomDateRange = { start, end ->
                                customDateRange = start to end
                                dateFilter = DashboardDateFilter.CUSTOM
                            },
                            onCreateBusinessClick = onExitToSignIn,
                            onEnableDemoMode = {},
                            onExitDemoMode = onExitToSignIn,
                            onTriggerQuickAction = { action ->
                                when (action) {
                                    QuickActionType.CREATE_BILL -> {
                                        navController.navigate(VyaparRoute.PosBilling()) { launchSingleTop = true }
                                    }
                                    QuickActionType.RECORD_PURCHASE -> {
                                        navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL")) { launchSingleTop = true }
                                    }
                                    else -> notifySignInRequired()
                                }
                            },
                            onOpenSales = { navigateFilteredTab(VyaparRoute.Sales(initialFilter = it)) },
                            onOpenInventory = { navigateFilteredTab(VyaparRoute.Inventory(initialFilter = it)) },
                            onOpenReports = { navigateSingleTop(VyaparRoute.Reports) },
                            onOpenExpenses = { navigateSingleTop(VyaparRoute.Expenses) },
                            onOpenSettings = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Sales> { entry ->
                        val args = entry.toRoute<VyaparRoute.Sales>()
                        SalesScreen(
                            dashboardState = dashboardState,
                            initialFilterKey = args.initialFilter,
                            onCreateBillClick = {
                                navController.navigate(VyaparRoute.PosBilling()) { launchSingleTop = true }
                            },
                            onResumeDraftClick = { draft ->
                                navController.navigate(VyaparRoute.PosBilling(draftInvoiceId = draft.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onRecordPurchaseClick = { navigateSingleTop(VyaparRoute.Purchases()) },
                            onOpenGstEngine = { navigateSingleTop(VyaparRoute.Operations) },
                            onRecordPayment = { _, _, _, _ -> notifySignInRequired() },
                            onIssueCreditNoteReturn = { _, _, _, _, _ -> notifySignInRequired() },
                            onCancelInvoice = { notifySignInRequired() },
                            onNotify = notify,
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.PosBilling> { entry ->
                        val args = entry.toRoute<VyaparRoute.PosBilling>()
                        PosBillingScreen(
                            dashboardState = dashboardState,
                            mutationState = MutationState.Idle,
                            draftInvoiceId = args.draftInvoiceId,
                            onSaveOrFinalize = { _, _, _, _ -> notifySignInRequired() },
                            onCreateCustomer = { _, _ -> notifySignInRequired() },
                            onNotify = notify,
                            onOpenInvoiceDetail = { inspectedInvoice = it },
                            onExitToSales = { navController.popBackStack() },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Inventory> { entry ->
                        val args = entry.toRoute<VyaparRoute.Inventory>()
                        InventoryScreen(
                            dashboardState = dashboardState,
                            initialFilterKey = args.initialFilter,
                            onAddProductClick = notifySignInRequired,
                            onEditProduct = { notifySignInRequired() },
                            onAdjustStock = { notifySignInRequired() },
                            onTransferStock = { notifySignInRequired() },
                            onPrintLabel = { productToPrintLabel = it },
                            onArchiveOrRestore = { _, _ -> notifySignInRequired() },
                            onDeleteProduct = { notifySignInRequired() },
                            onImportProducts = { _, _ -> notifySignInRequired() },
                            onNotify = notify,
                            onOpenSmartInventory = { bucket ->
                                navController.navigate(VyaparRoute.SmartInventory(bucket.name)) { launchSingleTop = true }
                            },
                            onOpenStockHistory = {
                                navController.navigate(VyaparRoute.StockHistory) { launchSingleTop = true }
                            },
                            onManageBranches = notifySignInRequired,
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.SmartInventory> { entry ->
                        val args = entry.toRoute<VyaparRoute.SmartInventory>()
                        SmartInventoryScreen(
                            dashboardState = dashboardState,
                            initialBucketKey = args.initialBucket,
                            onAdjustStock = { notifySignInRequired() },
                            onTransferStock = { notifySignInRequired() },
                            onOpenStockHistory = {
                                navController.navigate(VyaparRoute.StockHistory) { launchSingleTop = true }
                            },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.StockHistory> {
                        StockHistoryScreen(dashboardState = dashboardState, onExitDemoMode = onExitToSignIn)
                    }

                    composable<VyaparRoute.Reports> {
                        ReportsScreen(
                            dashboardState = dashboardState,
                            onSelectDateFilter = { dateFilter = it },
                            onSelectCustomDateRange = { start, end ->
                                customDateRange = start to end
                                dateFilter = DashboardDateFilter.CUSTOM
                            },
                            onOpenSales = { navigateFilteredTab(VyaparRoute.Sales(initialFilter = it)) },
                            onOpenExpenses = { navigateSingleTop(VyaparRoute.Expenses) },
                            onOpenInventory = { navigateFilteredTab(VyaparRoute.Inventory(initialFilter = it)) },
                            onOpenAccounting = { navigateSingleTop(VyaparRoute.Accounting()) },
                            onOpenPredictiveAnalytics = { navigateSingleTop(VyaparRoute.PredictiveAnalytics) },
                            onNotify = notify,
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.More> {
                        MoreHubScreen(
                            dashboardState = dashboardState,
                            onOpenPurchases = { navigateSingleTop(VyaparRoute.Purchases()) },
                            onOpenCustomers = { navigateSingleTop(VyaparRoute.Customers()) },
                            onOpenExpenses = { navigateSingleTop(VyaparRoute.Expenses) },
                            onOpenAccounting = { navigateSingleTop(VyaparRoute.Accounting()) },
                            onOpenParties = { navigateSingleTop(VyaparRoute.Parties) },
                            onOpenGstSandbox = { navigateSingleTop(VyaparRoute.Operations) },
                            onOpenAiAnalyst = {
                                notify("Sign in with Google to use AI Business Analyst.", false)
                            },
                            onOpenPredictiveAnalytics = { navigateSingleTop(VyaparRoute.PredictiveAnalytics) },
                            onOpenDocumentScanner = { navigateSingleTop(VyaparRoute.DocumentScanner) },
                            onOpenVoiceAssistant = { navigateSingleTop(VyaparRoute.VoiceAssistant) },
                            onOpenModulesCatalog = { navigateSingleTop(VyaparRoute.Modules) },
                            onOpenEmployees = { navigateSingleTop(VyaparRoute.Employees) },
                            onOpenBranches = { navigateSingleTop(VyaparRoute.Branches) },
                            onOpenBusinessSettings = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Purchases> { entry ->
                        val args = entry.toRoute<VyaparRoute.Purchases>()
                        PurchasesScreen(
                            dashboardState = dashboardState,
                            initialTabKey = args.initialTab,
                            onNewPurchaseBill = {
                                navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL")) { launchSingleTop = true }
                            },
                            onNewPurchaseOrder = {
                                navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_ORDER")) { launchSingleTop = true }
                            },
                            onOpenSuppliers = { navigateSingleTop(VyaparRoute.Parties) },
                            onInspectPurchase = { inspectedPurchase = it },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.PurchaseEntry> { entry ->
                        val args = entry.toRoute<VyaparRoute.PurchaseEntry>()
                        PurchaseEntryScreen(
                            mode = args.mode,
                            convertFromPoId = args.convertFromPoId,
                            preselectedSupplierId = args.preselectedSupplierId,
                            dashboardState = dashboardState,
                            mutationState = MutationState.Idle,
                            onSaveOrFinalize = { _, _, _, _ -> notifySignInRequired() },
                            onQuickAddSupplier = notifySignInRequired,
                            onNotify = notify,
                            onExitBack = { navController.popBackStack() }
                        )
                    }

                    composable<VyaparRoute.SupplierDetail> { entry ->
                        val args = entry.toRoute<VyaparRoute.SupplierDetail>()
                        SupplierDetailScreen(
                            supplierId = args.supplierId,
                            dashboardState = dashboardState,
                            onEditSupplier = { notifySignInRequired() },
                            onToggleArchive = { notifySignInRequired() },
                            onNewPurchaseBill = { notifySignInRequired() },
                            onNewPurchaseOrder = { notifySignInRequired() },
                            onInspectInvoice = { inspectedPurchase = it }
                        )
                    }

                    composable<VyaparRoute.Expenses> {
                        ExpensesScreen(
                            dashboardState = dashboardState,
                            onAddExpenseClick = notifySignInRequired,
                            onAddCategoryClick = notifySignInRequired,
                            onOpenAccounting = { navigateSingleTop(VyaparRoute.Accounting()) },
                            onExpenseClick = { inspectedExpense = it },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Accounting> { entry ->
                        val args = entry.toRoute<VyaparRoute.Accounting>()
                        AccountingScreen(
                            dashboardState = dashboardState,
                            initialTab = args.initialTab,
                            onPostManualJournal = { notifySignInRequired() },
                            onReverseJournal = { _, _ -> notifySignInRequired() },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Customers> { entry ->
                        val args = entry.toRoute<VyaparRoute.Customers>()
                        CustomersScreen(
                            dashboardState = dashboardState,
                            initialSegment = args.initialSegment,
                            onAddCustomerClick = notifySignInRequired,
                            onCustomerClick = { customerId ->
                                if (customerId.isNotBlank()) {
                                    navController.navigate(VyaparRoute.CustomerDetail(customerId)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onEditCustomerClick = { notifySignInRequired() },
                            onToggleArchiveCustomer = { notifySignInRequired() },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.CustomerDetail> { entry ->
                        val args = entry.toRoute<VyaparRoute.CustomerDetail>()
                        CustomerDetailScreen(
                            customerId = args.customerId,
                            dashboardState = dashboardState,
                            onEditCustomer = { notifySignInRequired() },
                            onAddNote = { notifySignInRequired() },
                            onDeleteNote = { notifySignInRequired() },
                            onCollectPayment = { _, _ -> notifySignInRequired() },
                            onNewBill = notifySignInRequired,
                            onToggleArchive = { notifySignInRequired() },
                            onOpenInvoice = { inspectedInvoice = it },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Parties> {
                        PartiesScreen(
                            dashboardState = dashboardState,
                            onAddPartyClick = { notifySignInRequired() },
                            onExitDemoMode = onExitToSignIn,
                            onPartyClick = { party ->
                                if (party.id.isNotBlank()) {
                                    val dest = if (party.isCustomerAccount) {
                                        VyaparRoute.CustomerDetail(party.id)
                                    } else {
                                        VyaparRoute.SupplierDetail(party.id)
                                    }
                                    navController.navigate(dest) { launchSingleTop = true }
                                }
                            },
                            onEditPartyClick = { notifySignInRequired() },
                            onToggleArchiveParty = { notifySignInRequired() }
                        )
                    }

                    composable<VyaparRoute.Operations> {
                        OperationsHubScreen(sandboxViewModel = gstSandboxViewModel)
                    }

                    composable<VyaparRoute.Modules> {
                        ModulesCatalogScreen(
                            onNavigateToModule = { moduleId ->
                                when (moduleId) {
                                    ErpModuleId.DASHBOARD -> navigateSingleTop(VyaparRoute.Dashboard)
                                    ErpModuleId.PROFIT_AND_LOSS,
                                    ErpModuleId.FINANCIAL_REPORTS -> navigateSingleTop(VyaparRoute.Reports)
                                    ErpModuleId.ACCOUNTING -> navigateSingleTop(VyaparRoute.Accounting())
                                    ErpModuleId.SALES_MANAGEMENT -> navigateFilteredTab(VyaparRoute.Sales("SALES"))
                                    ErpModuleId.PURCHASE_MANAGEMENT -> navigateSingleTop(VyaparRoute.Purchases())
                                    ErpModuleId.BILLING_POS -> navController.navigate(VyaparRoute.PosBilling()) { launchSingleTop = true }
                                    ErpModuleId.GST_INVOICING -> navigateSingleTop(VyaparRoute.Operations)
                                    ErpModuleId.PRODUCT_MANAGEMENT,
                                    ErpModuleId.INVENTORY_MANAGEMENT -> navigateFilteredTab(VyaparRoute.Inventory("ALL"))
                                    ErpModuleId.CUSTOMER_MANAGEMENT -> navigateSingleTop(VyaparRoute.Customers())
                                    ErpModuleId.SUPPLIER_MANAGEMENT -> navigateSingleTop(VyaparRoute.Parties)
                                    ErpModuleId.EXPENSE_MANAGEMENT -> navigateSingleTop(VyaparRoute.Expenses)
                                    ErpModuleId.AI_BUSINESS_ANALYST -> notify("Sign in with Google to use AI Business Analyst.", false)
                                    ErpModuleId.EMPLOYEE_MANAGEMENT -> navigateSingleTop(VyaparRoute.Employees)
                                    ErpModuleId.BUSINESS_SETTINGS -> onExitToSignIn()
                                }
                            }
                        )
                    }

                    composable<VyaparRoute.DocumentScanner> {
                        DocumentScannerScreen(
                            dashboardState = dashboardState,
                            documentService = null,
                            onNotify = notify
                        )
                    }

                    composable<VyaparRoute.VoiceAssistant> {
                        VoiceAssistantScreen(
                            dashboardState = dashboardState,
                            aiService = null,
                            onNavigateAction = { target ->
                                when (target) {
                                    VoiceQuickActionTarget.OPEN_SALES -> navigateFilteredTab(VyaparRoute.Sales("SALES"))
                                    VoiceQuickActionTarget.OPEN_LOW_STOCK -> navigateSingleTop(VyaparRoute.SmartInventory("LOW_STOCK"))
                                    VoiceQuickActionTarget.OPEN_RECEIVABLES -> navigateSingleTop(VyaparRoute.Customers("OUTSTANDING"))
                                    VoiceQuickActionTarget.OPEN_REPORTS -> navigateSingleTop(VyaparRoute.Reports)
                                    VoiceQuickActionTarget.OPEN_EXPENSES -> navigateSingleTop(VyaparRoute.Expenses)
                                    VoiceQuickActionTarget.OPEN_PURCHASES -> navigateSingleTop(VyaparRoute.Purchases())
                                    VoiceQuickActionTarget.OPEN_POS_BILLING -> navController.navigate(VyaparRoute.PosBilling()) { launchSingleTop = true }
                                    VoiceQuickActionTarget.OPEN_PREDICTIVE_ANALYTICS -> navigateSingleTop(VyaparRoute.PredictiveAnalytics)
                                }
                            }
                        )
                    }

                    composable<VyaparRoute.PredictiveAnalytics> {
                        PredictiveAnalyticsScreen(snapshot = snapshot)
                    }

                    composable<VyaparRoute.Employees> {
                        EmployeesScreen(
                            dashboardState = dashboardState,
                            mutationState = MutationState.Idle,
                            onSaveOrInviteEmployee = { _, _, _ -> notifySignInRequired() },
                            onSetEmployeeEnabled = { _, _, _, _ -> notifySignInRequired() },
                            onExitDemoMode = onExitToSignIn
                        )
                    }

                    composable<VyaparRoute.Branches> {
                        BranchesScreen(
                            dashboardState = dashboardState,
                            mutationState = MutationState.Idle,
                            onSaveBranch = { _, _ -> notifySignInRequired() },
                            onExecuteStockTransfer = { _, _, _, _, _, _, _, _ -> notifySignInRequired() },
                            onOpenFullReports = { navigateSingleTop(VyaparRoute.Reports) },
                            onExitDemoMode = onExitToSignIn
                        )
                    }
                }
            }
        }
    }

    productToPrintLabel?.let { prod ->
        PrintableBarcodeLabelDialog(
            businessName = demoBusiness.name,
            product = prod,
            onDismiss = { productToPrintLabel = null },
            onPrintStarted = { started ->
                productToPrintLabel = null
                notify(
                    if (started) "Opening system print preview for ${prod.name}." else "Print service unavailable.",
                    !started
                )
            }
        )
    }

    inspectedInvoice?.let { currentInv ->
        val party = snapshot.parties.firstOrNull { it.id == currentInv.partyId }
        InvoiceDetailDialog(
            business = demoBusiness,
            invoice = currentInv,
            party = party,
            payments = snapshot.paymentTransactions,
            auditLogs = snapshot.invoiceAuditLogs,
            isDemoMode = true,
            canEditSales = false,
            canIssueCreditNoteReturn = false,
            onDismiss = { inspectedInvoice = null },
            onResumeDraft = {},
            onRecordPayment = { _, _, _, _ -> notifySignInRequired() },
            onIssueCreditNoteReturn = { _, _, _, _, _ -> notifySignInRequired() },
            onCancelInvoice = { notifySignInRequired() },
            onNotify = notify
        )
    }

    inspectedPurchase?.let { currentPur ->
        PurchaseDetailDialog(
            business = demoBusiness,
            invoice = currentPur,
            payments = snapshot.paymentTransactions,
            auditLogs = snapshot.invoiceAuditLogs,
            itcRecords = snapshot.inputTaxRecords,
            canManagePurchases = false,
            onDismiss = { inspectedPurchase = null },
            onConvertPoToBill = { notifySignInRequired() },
            onRecordSupplierPayment = { _, _, _, _, _, _ -> notifySignInRequired() },
            onIssueDebitNoteReturn = { _, _, _, _, _, _ -> notifySignInRequired() },
            onCancelPurchase = { notifySignInRequired() }
        )
    }

    inspectedExpense?.let { exp ->
        ExpenseDetailDialog(
            expense = exp,
            canReverse = false,
            onDismiss = { inspectedExpense = null },
            onReverse = { notifySignInRequired() }
        )
    }
}
