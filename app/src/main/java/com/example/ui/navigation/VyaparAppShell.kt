package com.example.ui.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.example.core.di.AppContainer
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.CustomerNote
import com.example.data.model.ErpModuleId
import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.StockReferenceType
import com.example.data.model.UserRole
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.ui.components.VyaparTopBar
import com.example.ui.screens.AccountingScreen
import com.example.ui.screens.AddCustomerNoteDialog
import com.example.ui.screens.AiAnalystScreen
import com.example.ui.screens.ArchivePartyConfirmDialog
import com.example.ui.screens.BranchTransferDialog
import com.example.ui.screens.BranchesScreen
import com.example.ui.screens.BusinessOnboardingScreen
import com.example.ui.screens.BusinessSettingsScreen
import com.example.ui.screens.CollectCustomerPaymentDialog
import com.example.ui.screens.CreateBillDialog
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
import com.example.ui.screens.ManageBranchesDialog
import com.example.ui.screens.ModulesCatalogScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.OperationsHubScreen
import com.example.ui.screens.PartiesScreen
import com.example.ui.screens.PosBillingScreen
import com.example.ui.screens.DocumentScannerScreen
import com.example.ui.screens.PredictiveAnalyticsScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.domain.voice.VoiceQuickActionTarget
import com.example.ui.screens.PrintableBarcodeLabelDialog
import com.example.ui.screens.ProductEditorDialog
import com.example.ui.screens.PurchaseDetailDialog
import com.example.ui.screens.PurchaseEntryScreen
import com.example.ui.screens.PurchasesScreen
import com.example.ui.screens.QuickActionType
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SalesScreen
import com.example.ui.screens.SmartInventoryScreen
import com.example.ui.screens.StockHistoryScreen
import com.example.ui.screens.StockMovementDialog
import com.example.ui.screens.SupplierDetailScreen
import com.example.ui.screens.SupplierEditorDialog
import com.example.ui.viewmodel.AiAnalystViewModel
import com.example.ui.viewmodel.GstSandboxViewModel
import com.example.ui.viewmodel.WorkspaceViewModel
import kotlin.reflect.KClass

private data class TopLevelDestination(
    val route: VyaparRoute,
    val routeClass: KClass<out VyaparRoute>,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_LEVEL_DESTINATIONS = listOf(
    TopLevelDestination(
        route = VyaparRoute.Dashboard,
        routeClass = VyaparRoute.Dashboard::class,
        label = "Home",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home"
    ),
    TopLevelDestination(
        route = VyaparRoute.Sales(),
        routeClass = VyaparRoute.Sales::class,
        label = "Sales",
        selectedIcon = Icons.AutoMirrored.Filled.ReceiptLong,
        unselectedIcon = Icons.AutoMirrored.Outlined.ReceiptLong,
        testTag = "nav_sales"
    ),
    TopLevelDestination(
        route = VyaparRoute.Inventory(),
        routeClass = VyaparRoute.Inventory::class,
        label = "Inventory",
        selectedIcon = Icons.Filled.Inventory2,
        unselectedIcon = Icons.Outlined.Inventory2,
        testTag = "nav_inventory"
    ),
    TopLevelDestination(
        route = VyaparRoute.Reports,
        routeClass = VyaparRoute.Reports::class,
        label = "Reports",
        selectedIcon = Icons.Filled.Assessment,
        unselectedIcon = Icons.Outlined.Assessment,
        testTag = "nav_reports"
    ),
    TopLevelDestination(
        route = VyaparRoute.More,
        routeClass = VyaparRoute.More::class,
        label = "More",
        selectedIcon = Icons.Filled.MoreHoriz,
        unselectedIcon = Icons.Outlined.MoreHoriz,
        testTag = "nav_more"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VyaparAppShell(
    currentUserId: String,
    appContainer: AppContainer,
    workspaceViewModel: WorkspaceViewModel
) {
    val aiAnalystViewModel: AiAnalystViewModel = viewModel(
        key = "ai_$currentUserId",
        factory = viewModelFactory {
            initializer { AiAnalystViewModel(appContainer.aiService) }
        }
    )
    val gstSandboxViewModel: GstSandboxViewModel = viewModel(
        key = "gst_$currentUserId",
        factory = viewModelFactory {
            initializer { GstSandboxViewModel() }
        }
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    val dashboardState by workspaceViewModel.dashboardState.collectAsStateWithLifecycle()
    val businessesState by workspaceViewModel.businessesState.collectAsStateWithLifecycle()
    val userProfile by workspaceViewModel.userProfile.collectAsStateWithLifecycle()
    val preferences by workspaceViewModel.preferences.collectAsStateWithLifecycle()
    val mutationState by workspaceViewModel.mutationState.collectAsStateWithLifecycle()

    var showBusinessSwitcher by remember { mutableStateOf(false) }
    var autoOnboardingGuided by rememberSaveable { mutableStateOf(false) }
    var activeQuickAction by remember { mutableStateOf(QuickActionType.NONE) }
    var productToEdit by remember { mutableStateOf<Product?>(null) }
    var productToAdjustStock by remember { mutableStateOf<Product?>(null) }
    var productToTransfer by remember { mutableStateOf<Product?>(null) }
    var productToPrintLabel by remember { mutableStateOf<Product?>(null) }
    var showManageBranches by remember { mutableStateOf(false) }
    var inspectedInvoice by remember { mutableStateOf<Invoice?>(null) }
    var inspectedPurchase by remember { mutableStateOf<Invoice?>(null) }
    var partyToEdit by remember { mutableStateOf<Party?>(null) }
    var partyToArchive by remember { mutableStateOf<Party?>(null) }
    var customerForNote by remember { mutableStateOf<Party?>(null) }
    var customerPaymentTarget by remember { mutableStateOf<Pair<Party, List<Invoice>>?>(null) }
    var showCustomCategoryDialog by remember { mutableStateOf(false) }
    var inspectedExpense by remember { mutableStateOf<Expense?>(null) }

    val activeSuccess = (dashboardState as? UiState.Success)?.data
    val activeBusinessName = activeSuccess?.activeBusiness?.name
    val isDemoMode = activeSuccess?.isDemoMode ?: preferences.demoModeEnabled
    val isInOnboarding = currentDestination?.hasRoute(VyaparRoute.BusinessOnboarding::class) == true

    LaunchedEffect(mutationState) {
        when (val state = mutationState) {
            is MutationState.Success -> {
                snackbarHostState.showSnackbar(state.message)
                workspaceViewModel.clearMutationState()
            }
            is MutationState.Error -> {
                snackbarHostState.showSnackbar(state.message)
                workspaceViewModel.clearMutationState()
            }
            else -> Unit
        }
    }

    // Guide newly authenticated users with 0 businesses directly into Business Onboarding once
    LaunchedEffect(businessesState, preferences.demoModeEnabled) {
        val loadedList = (businessesState as? UiState.Success)?.data
        if (!autoOnboardingGuided &&
            loadedList != null &&
            loadedList.isEmpty() &&
            !preferences.demoModeEnabled &&
            !isInOnboarding
        ) {
            autoOnboardingGuided = true
            workspaceViewModel.clearMutationState()
            navController.navigate(VyaparRoute.BusinessOnboarding) {
                launchSingleTop = true
            }
        }
    }

    val navigateSingleTop: (VyaparRoute) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateFilteredTab: (VyaparRoute) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = false
            }
            launchSingleTop = true
        }
    }

    val openOnboarding: () -> Unit = {
        workspaceViewModel.clearMutationState()
        navController.navigate(VyaparRoute.BusinessOnboarding) {
            launchSingleTop = true
        }
    }

    val currentTitle = when {
        isInOnboarding -> "New Business Setup"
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
        currentDestination?.hasRoute(VyaparRoute.AiAnalyst::class) == true -> "AI Business Analyst"
        currentDestination?.hasRoute(VyaparRoute.Employees::class) == true -> "Employees & Access"
        currentDestination?.hasRoute(VyaparRoute.Branches::class) == true -> "Branches & Transfers"
        currentDestination?.hasRoute(VyaparRoute.BusinessSettings::class) == true -> "Business Settings"
        else -> TOP_LEVEL_DESTINATIONS.firstOrNull { dest ->
            currentDestination?.hasRoute(dest.routeClass) == true
        }?.label ?: "VyaparOS"
    }

    val isSalesChildRoute = currentDestination?.hasRoute(VyaparRoute.PosBilling::class) == true

    val isInventoryChildRoute = currentDestination?.hasRoute(VyaparRoute.SmartInventory::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.StockHistory::class) == true

    val isSecondaryMoreRoute = currentDestination?.hasRoute(VyaparRoute.Expenses::class) == true ||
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
        currentDestination?.hasRoute(VyaparRoute.AiAnalyst::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Employees::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.Branches::class) == true ||
        currentDestination?.hasRoute(VyaparRoute.BusinessSettings::class) == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (!isInOnboarding) {
                    VyaparTopBar(
                        title = currentTitle,
                        activeBusinessName = activeBusinessName,
                        isDemoMode = isDemoMode,
                        onSwitchBusinessClick = { showBusinessSwitcher = true },
                        onSettingsClick = { navigateSingleTop(VyaparRoute.BusinessSettings) }
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !isInOnboarding) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        TOP_LEVEL_DESTINATIONS.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.routeClass) == true ||
                                (dest.routeClass == VyaparRoute.Sales::class && isSalesChildRoute) ||
                                (dest.routeClass == VyaparRoute.Inventory::class && isInventoryChildRoute) ||
                                (dest.routeClass == VyaparRoute.More::class && isSecondaryMoreRoute)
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
                if (useNavRail && !isInOnboarding) {
                    NavigationRail {
                        Spacer(modifier = Modifier.height(8.dp))
                        TOP_LEVEL_DESTINATIONS.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.routeClass) == true ||
                                (dest.routeClass == VyaparRoute.Sales::class && isSalesChildRoute) ||
                                (dest.routeClass == VyaparRoute.Inventory::class && isInventoryChildRoute) ||
                                (dest.routeClass == VyaparRoute.More::class && isSecondaryMoreRoute)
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
                            onSelectDateFilter = { workspaceViewModel.setDateFilter(it) },
                            onSelectCustomDateRange = { start, end ->
                                workspaceViewModel.setCustomDateRange(start, end)
                            },
                            onCreateBusinessClick = openOnboarding,
                            onEnableDemoMode = { workspaceViewModel.setDemoMode(true) },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) },
                            onTriggerQuickAction = { action ->
                                when (action) {
                                    QuickActionType.CREATE_BILL -> {
                                        navController.navigate(VyaparRoute.PosBilling()) { launchSingleTop = true }
                                    }
                                    QuickActionType.RECORD_PURCHASE -> {
                                        navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL")) { launchSingleTop = true }
                                    }
                                    else -> if (isDemoMode) {
                                        workspaceViewModel.createProduct(Product())
                                    } else {
                                        activeQuickAction = action
                                    }
                                }
                            },
                            onOpenSales = { filterKey ->
                                navigateFilteredTab(VyaparRoute.Sales(initialFilter = filterKey))
                            },
                            onOpenInventory = { filterKey ->
                                navigateFilteredTab(VyaparRoute.Inventory(initialFilter = filterKey))
                            },
                            onOpenReports = { navigateSingleTop(VyaparRoute.Reports) },
                            onOpenExpenses = { navigateSingleTop(VyaparRoute.Expenses) },
                            onOpenSettings = { navigateSingleTop(VyaparRoute.BusinessSettings) }
                        )
                    }

                    composable<VyaparRoute.Sales> { entry ->
                        val args = entry.toRoute<VyaparRoute.Sales>()
                        SalesScreen(
                            dashboardState = dashboardState,
                            initialFilterKey = args.initialFilter,
                            onCreateBillClick = {
                                navController.navigate(VyaparRoute.PosBilling()) {
                                    launchSingleTop = true
                                }
                            },
                            onResumeDraftClick = { draft ->
                                navController.navigate(VyaparRoute.PosBilling(draftInvoiceId = draft.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onRecordPurchaseClick = {
                                navController.navigate(VyaparRoute.Purchases()) { launchSingleTop = true }
                            },
                            onOpenGstEngine = { navigateSingleTop(VyaparRoute.Operations) },
                            onRecordPayment = { inv, paise, mode, ref ->
                                workspaceViewModel.recordInvoicePayment(inv, paise, mode, ref)
                            },
                            onIssueCreditNoteReturn = { orig, lines, refundPaise, mode, reason ->
                                workspaceViewModel.issueCreditNoteReturn(orig, lines, refundPaise, mode, reason)
                            },
                            onCancelInvoice = { inv ->
                                workspaceViewModel.cancelInvoice(inv)
                            },
                            onNotify = { msg, err ->
                                workspaceViewModel.showMessage(msg, err)
                            },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.PosBilling> { entry ->
                        val args = entry.toRoute<VyaparRoute.PosBilling>()
                        PosBillingScreen(
                            dashboardState = dashboardState,
                            mutationState = mutationState,
                            draftInvoiceId = args.draftInvoiceId,
                            onSaveOrFinalize = { invoice, stockDelta, saveAsDraft, onDone ->
                                workspaceViewModel.saveOrFinalizePosInvoice(invoice, stockDelta, saveAsDraft, onDone)
                            },
                            onCreateCustomer = { party, onCreated ->
                                workspaceViewModel.createPartyAndReturn(party, isSupplier = false, onSuccess = onCreated)
                            },
                            onNotify = { msg, err ->
                                workspaceViewModel.showMessage(msg, err)
                            },
                            onOpenInvoiceDetail = { inv ->
                                inspectedInvoice = inv
                            },
                            onExitToSales = {
                                navController.popBackStack()
                            },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.Inventory> { entry ->
                        val args = entry.toRoute<VyaparRoute.Inventory>()
                        InventoryScreen(
                            dashboardState = dashboardState,
                            initialFilterKey = args.initialFilter,
                            onAddProductClick = { activeQuickAction = QuickActionType.ADD_PRODUCT },
                            onEditProduct = { productToEdit = it },
                            onAdjustStock = { productToAdjustStock = it },
                            onTransferStock = { productToTransfer = it },
                            onPrintLabel = { productToPrintLabel = it },
                            onArchiveOrRestore = { prod, archived ->
                                workspaceViewModel.archiveOrRestoreProduct(prod, archived)
                            },
                            onDeleteProduct = { prod ->
                                workspaceViewModel.deleteProduct(prod)
                            },
                            onImportProducts = { imported, skipped ->
                                workspaceViewModel.importProductsBatch(imported, skipped)
                            },
                            onNotify = { msg, err ->
                                workspaceViewModel.showMessage(msg, err)
                            },
                            onOpenSmartInventory = { bucket ->
                                navController.navigate(VyaparRoute.SmartInventory(bucket.name)) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenStockHistory = {
                                navController.navigate(VyaparRoute.StockHistory) {
                                    launchSingleTop = true
                                }
                            },
                            onManageBranches = { showManageBranches = true },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.SmartInventory> { entry ->
                        val args = entry.toRoute<VyaparRoute.SmartInventory>()
                        SmartInventoryScreen(
                            dashboardState = dashboardState,
                            initialBucketKey = args.initialBucket,
                            onAdjustStock = { productToAdjustStock = it },
                            onTransferStock = { productToTransfer = it },
                            onOpenStockHistory = {
                                navController.navigate(VyaparRoute.StockHistory) {
                                    launchSingleTop = true
                                }
                            },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.StockHistory> {
                        StockHistoryScreen(
                            dashboardState = dashboardState,
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.Reports> {
                        ReportsScreen(
                            dashboardState = dashboardState,
                            onSelectDateFilter = { workspaceViewModel.setDateFilter(it) },
                            onSelectCustomDateRange = { start, end ->
                                workspaceViewModel.setCustomDateRange(start, end)
                            },
                            onOpenSales = { filterKey ->
                                navigateFilteredTab(VyaparRoute.Sales(initialFilter = filterKey))
                            },
                            onOpenExpenses = { navigateSingleTop(VyaparRoute.Expenses) },
                            onOpenInventory = { filterKey ->
                                navigateFilteredTab(VyaparRoute.Inventory(initialFilter = filterKey))
                            },
                            onOpenAccounting = { navigateSingleTop(VyaparRoute.Accounting()) },
                            onOpenPredictiveAnalytics = { navigateSingleTop(VyaparRoute.PredictiveAnalytics) },
                            onNotify = { msg, err -> workspaceViewModel.showMessage(msg, err) },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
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
                            onOpenAiAnalyst = { navigateSingleTop(VyaparRoute.AiAnalyst) },
                            onOpenPredictiveAnalytics = { navigateSingleTop(VyaparRoute.PredictiveAnalytics) },
                            onOpenDocumentScanner = { navigateSingleTop(VyaparRoute.DocumentScanner) },
                            onOpenVoiceAssistant = { navigateSingleTop(VyaparRoute.VoiceAssistant) },
                            onOpenModulesCatalog = { navigateSingleTop(VyaparRoute.Modules) },
                            onOpenEmployees = { navigateSingleTop(VyaparRoute.Employees) },
                            onOpenBranches = { navigateSingleTop(VyaparRoute.Branches) },
                            onOpenBusinessSettings = { navigateSingleTop(VyaparRoute.BusinessSettings) }
                        )
                    }

                    composable<VyaparRoute.Purchases> { entry ->
                        val args = entry.toRoute<VyaparRoute.Purchases>()
                        PurchasesScreen(
                            dashboardState = dashboardState,
                            initialTabKey = args.initialTab,
                            onNewPurchaseBill = {
                                navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL")) {
                                    launchSingleTop = true
                                }
                            },
                            onNewPurchaseOrder = {
                                navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_ORDER")) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenSuppliers = { navigateSingleTop(VyaparRoute.Parties) },
                            onInspectPurchase = { inspectedPurchase = it },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.PurchaseEntry> { entry ->
                        val args = entry.toRoute<VyaparRoute.PurchaseEntry>()
                        PurchaseEntryScreen(
                            mode = args.mode,
                            convertFromPoId = args.convertFromPoId,
                            preselectedSupplierId = args.preselectedSupplierId,
                            dashboardState = dashboardState,
                            mutationState = mutationState,
                            onSaveOrFinalize = { invoice, key, poId, onDone ->
                                workspaceViewModel.saveOrFinalizePurchase(invoice, key, poId, onDone)
                            },
                            onQuickAddSupplier = { activeQuickAction = QuickActionType.ADD_SUPPLIER },
                            onNotify = { msg, err -> workspaceViewModel.showMessage(msg, err) },
                            onExitBack = { navController.popBackStack() }
                        )
                    }

                    composable<VyaparRoute.SupplierDetail> { entry ->
                        val args = entry.toRoute<VyaparRoute.SupplierDetail>()
                        SupplierDetailScreen(
                            supplierId = args.supplierId,
                            dashboardState = dashboardState,
                            onEditSupplier = { partyToEdit = it },
                            onToggleArchive = { partyToArchive = it },
                            onNewPurchaseBill = { supId ->
                                navController.navigate(
                                    VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL", preselectedSupplierId = supId)
                                ) { launchSingleTop = true }
                            },
                            onNewPurchaseOrder = { supId ->
                                navController.navigate(
                                    VyaparRoute.PurchaseEntry(mode = "PURCHASE_ORDER", preselectedSupplierId = supId)
                                ) { launchSingleTop = true }
                            },
                            onInspectInvoice = { inspectedPurchase = it }
                        )
                    }

                    composable<VyaparRoute.Expenses> {
                        ExpensesScreen(
                            dashboardState = dashboardState,
                            onAddExpenseClick = { activeQuickAction = QuickActionType.ADD_EXPENSE },
                            onAddCategoryClick = { showCustomCategoryDialog = true },
                            onOpenAccounting = { navigateSingleTop(VyaparRoute.Accounting()) },
                            onExpenseClick = { inspectedExpense = it },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.Accounting> { entry ->
                        val args = entry.toRoute<VyaparRoute.Accounting>()
                        AccountingScreen(
                            dashboardState = dashboardState,
                            initialTab = args.initialTab,
                            onPostManualJournal = { journal ->
                                workspaceViewModel.postManualJournalEntry(journal)
                            },
                            onReverseJournal = { journal, reason ->
                                workspaceViewModel.reverseJournalEntry(journal, reason)
                            },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.Customers> { entry ->
                        val args = entry.toRoute<VyaparRoute.Customers>()
                        CustomersScreen(
                            dashboardState = dashboardState,
                            initialSegment = args.initialSegment,
                            onAddCustomerClick = { activeQuickAction = QuickActionType.ADD_CUSTOMER },
                            onCustomerClick = { customerId ->
                                if (customerId.isNotBlank()) {
                                    navController.navigate(VyaparRoute.CustomerDetail(customerId)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onEditCustomerClick = { partyToEdit = it },
                            onToggleArchiveCustomer = { partyToArchive = it },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.CustomerDetail> { entry ->
                        val args = entry.toRoute<VyaparRoute.CustomerDetail>()
                        CustomerDetailScreen(
                            customerId = args.customerId,
                            dashboardState = dashboardState,
                            onEditCustomer = { partyToEdit = it },
                            onAddNote = { customerForNote = it },
                            onDeleteNote = { note: CustomerNote -> workspaceViewModel.deleteCustomerNote(note.id) },
                            onCollectPayment = { party, openInvs ->
                                customerPaymentTarget = party to openInvs
                            },
                            onNewBill = {
                                navController.navigate(VyaparRoute.PosBilling()) { launchSingleTop = true }
                            },
                            onToggleArchive = { partyToArchive = it },
                            onOpenInvoice = { inspectedInvoice = it },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.Parties> {
                        PartiesScreen(
                            dashboardState = dashboardState,
                            onAddPartyClick = { partyType ->
                                activeQuickAction = if (partyType == PartyType.SUPPLIER) {
                                    QuickActionType.ADD_SUPPLIER
                                } else {
                                    QuickActionType.ADD_CUSTOMER
                                }
                            },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) },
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
                            onEditPartyClick = { partyToEdit = it },
                            onToggleArchiveParty = { partyToArchive = it }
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
                                    ErpModuleId.AI_BUSINESS_ANALYST -> navigateSingleTop(VyaparRoute.AiAnalyst)
                                    ErpModuleId.EMPLOYEE_MANAGEMENT -> navigateSingleTop(VyaparRoute.Employees)
                                    ErpModuleId.BUSINESS_SETTINGS -> navigateSingleTop(VyaparRoute.BusinessSettings)
                                }
                            }
                        )
                    }

                    composable<VyaparRoute.DocumentScanner> {
                        DocumentScannerScreen(
                            dashboardState = dashboardState,
                            documentService = appContainer.documentIntelligenceService,
                            onSaveExpenseConfirmed = { expense ->
                                workspaceViewModel.createExpense(expense) {
                                    workspaceViewModel.showMessage("Confirmed expense saved & journal posted.")
                                }
                            },
                            onPostPurchaseConfirmed = { invoice, idempotencyKey ->
                                workspaceViewModel.saveOrFinalizePurchase(
                                    invoice = invoice,
                                    idempotencyKey = idempotencyKey
                                )
                            },
                            onAddProductsConfirmed = { products ->
                                products.forEach { prod ->
                                    workspaceViewModel.createProduct(prod)
                                }
                                workspaceViewModel.showMessage("Added ${products.size} reviewed product(s) to catalog.")
                            },
                            onNotify = { msg, err -> workspaceViewModel.showMessage(msg, err) }
                        )
                    }

                    composable<VyaparRoute.VoiceAssistant> {
                        VoiceAssistantScreen(
                            dashboardState = dashboardState,
                            aiService = appContainer.aiService,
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
                        val snap = (dashboardState as? UiState.Success)?.data?.snapshot ?: com.example.data.repository.WorkspaceSnapshot()
                        PredictiveAnalyticsScreen(snapshot = snap)
                    }

                    composable<VyaparRoute.AiAnalyst> {
                        AiAnalystScreen(
                            dashboardState = dashboardState,
                            aiViewModel = aiAnalystViewModel,
                            onCreateBusinessClick = openOnboarding
                        )
                    }

                    composable<VyaparRoute.Employees> {
                        EmployeesScreen(
                            dashboardState = dashboardState,
                            mutationState = mutationState,
                            onSaveOrInviteEmployee = { employee, isInvite, onDone ->
                                workspaceViewModel.saveOrInviteEmployee(employee, isInvite, onDone)
                            },
                            onSetEmployeeEnabled = { employee, enabled, reason, onDone ->
                                workspaceViewModel.setEmployeeAccountEnabled(employee, enabled, reason, onDone)
                            },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.Branches> {
                        BranchesScreen(
                            dashboardState = dashboardState,
                            mutationState = mutationState,
                            onSaveBranch = { branch, onDone ->
                                workspaceViewModel.saveBranch(branch, onDone)
                            },
                            onExecuteStockTransfer = { prodId, srcId, srcName, dstId, dstName, qtyMillis, notes, onDone ->
                                workspaceViewModel.executeBranchStockTransfer(
                                    productId = prodId,
                                    sourceBranchId = srcId,
                                    sourceBranchName = srcName,
                                    targetBranchId = dstId,
                                    targetBranchName = dstName,
                                    quantityMillis = qtyMillis,
                                    notes = notes,
                                    onSuccess = onDone
                                )
                            },
                            onOpenFullReports = { navigateSingleTop(VyaparRoute.Reports) },
                            onExitDemoMode = { workspaceViewModel.setDemoMode(false) }
                        )
                    }

                    composable<VyaparRoute.BusinessSettings> {
                        BusinessSettingsScreen(
                            dashboardState = dashboardState,
                            preferences = preferences,
                            mutationState = mutationState,
                            onStartOnboarding = openOnboarding,
                            onSelectBusiness = { id -> workspaceViewModel.selectBusiness(id) },
                            onUpdateBusiness = { profile, onDone ->
                                workspaceViewModel.saveBusiness(profile, onDone)
                            },
                            onUpdateBusinessSettings = { bizId, settings, onDone ->
                                workspaceViewModel.updateBusinessSettings(bizId, settings, onDone)
                            },
                            onUpdateUserProfile = { name, phone, designation, onDone ->
                                workspaceViewModel.updateUserProfile(name, phone, designation, onDone)
                            },
                            onAddOrUpdateMember = { bizId, uid, name, email, role, status, onDone ->
                                workspaceViewModel.addOrUpdateMember(bizId, uid, name, email, role, status, onDone)
                            },
                            onRemoveMember = { bizId, uid, onDone ->
                                workspaceViewModel.removeMember(bizId, uid, onDone)
                            },
                            onClearMutationState = { workspaceViewModel.clearMutationState() },
                            onToggleDemoMode = { enabled -> workspaceViewModel.setDemoMode(enabled) },
                            onSelectTheme = { theme -> workspaceViewModel.setThemePreference(theme) }
                        )
                    }

                    composable<VyaparRoute.BusinessOnboarding> {
                        val existingBusinesses = (businessesState as? UiState.Success)?.data.orEmpty()
                        BusinessOnboardingScreen(
                            userProfile = userProfile,
                            mutationState = mutationState,
                            hasExistingBusinesses = existingBusinesses.isNotEmpty(),
                            onSubmitOnboarding = { profile, settings ->
                                workspaceViewModel.saveBusinessOnboarding(profile, settings) {
                                    navController.popBackStack()
                                }
                            },
                            onTryDemoMode = {
                                workspaceViewModel.setDemoMode(true)
                                navController.popBackStack()
                            },
                            onNavigateBack = { navController.popBackStack() },
                            onClearError = { workspaceViewModel.clearMutationState() }
                        )
                    }
                }
            }
        }
    }

    val currentBusiness = activeSuccess?.activeBusiness
    if (currentBusiness != null) {
        when (activeQuickAction) {
            QuickActionType.CREATE_BILL -> {
                CreateBillDialog(
                    business = currentBusiness,
                    parties = activeSuccess.snapshot.parties,
                    products = activeSuccess.snapshot.products,
                    existingInvoiceCount = activeSuccess.snapshot.invoices.size,
                    onDismiss = { activeQuickAction = QuickActionType.NONE },
                    onSubmit = { invoice, stockDelta ->
                        workspaceViewModel.createInvoice(invoice, stockDelta) {
                            activeQuickAction = QuickActionType.NONE
                        }
                    }
                )
            }
            QuickActionType.ADD_PRODUCT -> {
                ProductEditorDialog(
                    existingProduct = null,
                    existingProducts = activeSuccess.snapshot.products,
                    onDismiss = { activeQuickAction = QuickActionType.NONE },
                    onSubmit = { product ->
                        workspaceViewModel.createProduct(product) {
                            activeQuickAction = QuickActionType.NONE
                        }
                    }
                )
            }
            QuickActionType.RECORD_PURCHASE -> {
                activeQuickAction = QuickActionType.NONE
                navController.navigate(VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL")) { launchSingleTop = true }
            }
            QuickActionType.ADD_EXPENSE -> {
                ExpenseEntryDialog(
                    customCategories = activeSuccess.snapshot.customExpenseCategories,
                    receiptOcrService = appContainer.receiptOcrService,
                    onDismiss = { activeQuickAction = QuickActionType.NONE },
                    onSubmit = { expense ->
                        workspaceViewModel.createExpense(expense) {
                            activeQuickAction = QuickActionType.NONE
                        }
                    }
                )
            }
            QuickActionType.ADD_CUSTOMER,
            QuickActionType.ADD_SUPPLIER -> {
                val defaultType = if (activeQuickAction == QuickActionType.ADD_SUPPLIER) {
                    PartyType.SUPPLIER
                } else {
                    PartyType.CUSTOMER
                }
                SupplierEditorDialog(
                    defaultType = defaultType,
                    defaultStateCode = currentBusiness.stateCode,
                    onDismiss = { activeQuickAction = QuickActionType.NONE },
                    onSubmit = { party ->
                        workspaceViewModel.createParty(
                            party = party,
                            isSupplier = party.isSupplierAccount
                        ) {
                            activeQuickAction = QuickActionType.NONE
                        }
                    }
                )
            }
            QuickActionType.NONE -> Unit
        }

        productToEdit?.let { editing ->
            ProductEditorDialog(
                existingProduct = editing,
                existingProducts = activeSuccess.snapshot.products,
                onDismiss = { productToEdit = null },
                onSubmit = { updated ->
                    workspaceViewModel.updateProduct(updated) {
                        productToEdit = null
                    }
                }
            )
        }

        productToAdjustStock?.let { prod ->
            StockMovementDialog(
                product = prod,
                branches = activeSuccess.snapshot.branches,
                onDismiss = { productToAdjustStock = null },
                onSubmit = { type, deltaMillis, unitCostPaise, branch, notes ->
                    workspaceViewModel.recordStockMovement(
                        productId = prod.id,
                        movementType = type,
                        quantityDeltaMillis = deltaMillis,
                        unitCostPaise = unitCostPaise,
                        branchId = branch.id,
                        branchName = branch.name,
                        referenceType = StockReferenceType.MANUAL,
                        notes = notes
                    ) {
                        productToAdjustStock = null
                    }
                }
            )
        }

        productToTransfer?.let { prod ->
            BranchTransferDialog(
                product = prod,
                branches = activeSuccess.snapshot.branches,
                onDismiss = { productToTransfer = null },
                onSubmit = { source, target, qtyMillis, notes ->
                    workspaceViewModel.transferStockBetweenBranches(
                        product = prod,
                        sourceBranchId = source.id,
                        sourceBranchName = source.name,
                        targetBranchId = target.id,
                        targetBranchName = target.name,
                        quantityMillis = qtyMillis,
                        notes = notes
                    ) {
                        productToTransfer = null
                    }
                }
            )
        }

        productToPrintLabel?.let { prod ->
            PrintableBarcodeLabelDialog(
                businessName = currentBusiness.name,
                product = prod,
                onDismiss = { productToPrintLabel = null },
                onPrintStarted = { started ->
                    productToPrintLabel = null
                    workspaceViewModel.showMessage(
                        if (started) "Opening system print preview for ${prod.name}." else "Print service unavailable.",
                        isError = !started
                    )
                }
            )
        }

        if (showManageBranches) {
            ManageBranchesDialog(
                branches = activeSuccess.snapshot.branches,
                canManage = !activeSuccess.isDemoMode,
                onDismiss = { showManageBranches = false },
                onCreateBranch = { branch ->
                    workspaceViewModel.createBranch(branch)
                }
            )
        }

        inspectedInvoice?.let { currentInv ->
            val latestInv = activeSuccess.snapshot.invoices.firstOrNull { it.id == currentInv.id } ?: currentInv
            val party = activeSuccess.snapshot.parties.firstOrNull { it.id == latestInv.partyId }
            val canSell = RolePermissionMatrix.hasPermission(activeSuccess.activeRole, ErpPermission.CREATE_SALES_INVOICE)
            val canRestore = activeSuccess.activeRole != UserRole.SALESPERSON && activeSuccess.activeRole != UserRole.ACCOUNTANT
            InvoiceDetailDialog(
                business = currentBusiness,
                invoice = latestInv,
                party = party,
                payments = activeSuccess.snapshot.paymentTransactions,
                auditLogs = activeSuccess.snapshot.invoiceAuditLogs,
                isDemoMode = activeSuccess.isDemoMode,
                canEditSales = canSell,
                canIssueCreditNoteReturn = canRestore,
                onDismiss = { inspectedInvoice = null },
                onResumeDraft = { draft ->
                    inspectedInvoice = null
                    navController.navigate(VyaparRoute.PosBilling(draftInvoiceId = draft.id)) {
                        launchSingleTop = true
                    }
                },
                onRecordPayment = { inv, paise, mode, ref ->
                    workspaceViewModel.recordInvoicePayment(inv, paise, mode, ref)
                },
                onIssueCreditNoteReturn = { orig, lines, refundPaise, mode, reason ->
                    workspaceViewModel.issueCreditNoteReturn(orig, lines, refundPaise, mode, reason)
                },
                onCancelInvoice = { inv ->
                    workspaceViewModel.cancelInvoice(inv)
                },
                onNotify = { msg, err ->
                    workspaceViewModel.showMessage(msg, err)
                }
            )
        }

        inspectedPurchase?.let { currentPur ->
            val latestPur = activeSuccess.snapshot.invoices.firstOrNull { it.id == currentPur.id } ?: currentPur
            val canManagePurchases = RolePermissionMatrix.hasPermission(activeSuccess.activeRole, ErpPermission.CREATE_PURCHASE_BILL)
            PurchaseDetailDialog(
                business = currentBusiness,
                invoice = latestPur,
                payments = activeSuccess.snapshot.paymentTransactions,
                auditLogs = activeSuccess.snapshot.invoiceAuditLogs,
                itcRecords = activeSuccess.snapshot.inputTaxRecords,
                canManagePurchases = canManagePurchases,
                onDismiss = { inspectedPurchase = null },
                onConvertPoToBill = { po ->
                    navController.navigate(
                        VyaparRoute.PurchaseEntry(mode = "PURCHASE_BILL", convertFromPoId = po.id)
                    ) { launchSingleTop = true }
                },
                onRecordSupplierPayment = { inv, amountPaise, mode, key, ref, notes ->
                    workspaceViewModel.recordSupplierPayment(inv, amountPaise, mode, key, ref, notes)
                },
                onIssueDebitNoteReturn = { orig, lines, refundPaise, mode, key, reason ->
                    workspaceViewModel.issueDebitNotePurchaseReturn(orig, lines, refundPaise, mode, key, reason)
                },
                onCancelPurchase = { inv ->
                    workspaceViewModel.cancelInvoice(inv)
                }
            )
        }

        partyToEdit?.let { editing ->
            SupplierEditorDialog(
                existingParty = editing,
                defaultStateCode = currentBusiness.stateCode,
                onDismiss = { partyToEdit = null },
                onSubmit = { updated ->
                    workspaceViewModel.updateParty(updated, updated.isSupplierAccount) {
                        partyToEdit = null
                    }
                }
            )
        }

        partyToArchive?.let { target ->
            ArchivePartyConfirmDialog(
                party = target,
                onDismiss = { partyToArchive = null },
                onConfirm = { archived ->
                    workspaceViewModel.archiveOrRestoreParty(target, archived) {
                        partyToArchive = null
                    }
                }
            )
        }

        customerForNote?.let { target ->
            AddCustomerNoteDialog(
                customer = target,
                onDismiss = { customerForNote = null },
                onSubmit = { note ->
                    workspaceViewModel.addCustomerNote(note) {
                        customerForNote = null
                    }
                }
            )
        }

        customerPaymentTarget?.let { (customer, openInvs) ->
            val freshOpen = activeSuccess.snapshot.invoices.filter {
                it.partyId == customer.id &&
                    it.outstandingPaise > 0L &&
                    openInvs.any { old -> old.id == it.id }
            }.ifEmpty { openInvs }
            CollectCustomerPaymentDialog(
                customerName = customer.name,
                openInvoices = freshOpen,
                onDismiss = { customerPaymentTarget = null },
                onSubmit = { inv, amountPaise, mode, ref, notes ->
                    workspaceViewModel.recordInvoicePayment(inv, amountPaise, mode, ref, notes) {
                        customerPaymentTarget = null
                    }
                }
            )
        }

        if (showCustomCategoryDialog) {
            CustomCategoryDialog(
                onDismiss = { showCustomCategoryDialog = false },
                onSubmit = { category ->
                    workspaceViewModel.createCustomExpenseCategory(category) {
                        showCustomCategoryDialog = false
                    }
                }
            )
        }

        inspectedExpense?.let { currentExp ->
            val latestExp = activeSuccess.snapshot.expenses.firstOrNull { it.id == currentExp.id } ?: currentExp
            val canManageExp = RolePermissionMatrix.hasPermission(activeSuccess.activeRole, ErpPermission.MANAGE_EXPENSES) && !isDemoMode
            ExpenseDetailDialog(
                expense = latestExp,
                canReverse = canManageExp,
                onDismiss = { inspectedExpense = null },
                onReverse = { reason ->
                    workspaceViewModel.reverseExpense(latestExp, reason) {
                        inspectedExpense = null
                    }
                }
            )
        }
    }

    if (showBusinessSwitcher) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBusinessSwitcher = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Switch Business Workspace",
                    style = MaterialTheme.typography.titleLarge
                )
                val businesses = activeSuccess?.businesses.orEmpty()
                businesses.forEach { biz ->
                    val selected = !isDemoMode && biz.id == activeSuccess?.activeBusiness?.id
                    ListItem(
                        headlineContent = { Text(biz.name) },
                        supportingContent = { Text("${biz.parsedBusinessType.label} • ${biz.city.ifBlank { biz.stateName }}") },
                        trailingContent = {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Active workspace",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        modifier = Modifier.clickable {
                            workspaceViewModel.selectBusiness(biz.id)
                            showBusinessSwitcher = false
                        }
                    )
                }
                Button(
                    onClick = {
                        showBusinessSwitcher = false
                        openOnboarding()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("switcher_create_business_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddBusiness,
                        contentDescription = "New business",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Create New Business")
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
