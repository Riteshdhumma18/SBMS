package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.core.util.LogoImageHelper
import com.example.data.model.BusinessProfile
import com.example.data.model.UserRole
import com.example.domain.accounting.BusinessAlert
import com.example.domain.accounting.BusinessAlertSeverity
import com.example.domain.accounting.BusinessAlertType
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.ui.components.DailySalesBarChart
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.ExpenseDonutChart
import com.example.ui.components.MetricKpiCard
import com.example.ui.components.MonthlyRevenueBarChart
import com.example.ui.components.ProfitTrendLineChart
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TopSellingProductsCard
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    onSelectDateFilter: (DashboardDateFilter) -> Unit,
    onSelectCustomDateRange: (Long, Long) -> Unit,
    onCreateBusinessClick: () -> Unit,
    onEnableDemoMode: () -> Unit,
    onExitDemoMode: () -> Unit,
    onTriggerQuickAction: (QuickActionType) -> Unit,
    onOpenSales: (String) -> Unit,
    onOpenInventory: (String) -> Unit,
    onOpenReports: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomRangePicker by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> {
                VyaparLoadingState(message = "Loading business dashboard...")
            }

            is UiState.Error -> {
                Box(modifier = Modifier.padding(16.dp)) {
                    VyaparErrorState(
                        title = "Workspace sync issue",
                        message = dashboardState.message
                    )
                }
            }

            is UiState.Empty -> {
                Box(modifier = Modifier.padding(16.dp)) {
                    VyaparEmptyState(
                        icon = Icons.Outlined.Storefront,
                        title = dashboardState.title,
                        message = dashboardState.message
                    )
                }
            }

            is UiState.Success -> {
                val data = dashboardState.data
                val activeBusiness = data.activeBusiness
                val analytics = data.analytics
                val semantic = LocalVyaparColors.current

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    if (activeBusiness == null) {
                        item {
                            NoBusinessOnboardingCard(
                                onCreateBusinessClick = onCreateBusinessClick,
                                onEnableDemoMode = onEnableDemoMode
                            )
                        }
                    } else {
                        item {
                            val logoBitmap = remember(activeBusiness.logoBase64) {
                                LogoImageHelper.decodeBase64ToImageBitmap(activeBusiness.logoBase64)
                            }
                            ActiveWorkspaceHeroCard(
                                business = activeBusiness,
                                activeRole = data.activeRole,
                                logoBitmap = logoBitmap,
                                financialYearLabel = data.businessSettings?.financialYearLabel ?: "FY 2026-27",
                                onManageClick = onOpenSettings
                            )
                        }

                        // Date Filter Chips
                        item {
                            DateFilterChipRow(
                                selectedFilter = data.dateFilter,
                                customLabel = if (data.dateFilter == DashboardDateFilter.CUSTOM) analytics.dateWindow.label else null,
                                onSelect = { filter ->
                                    if (filter == DashboardDateFilter.CUSTOM) {
                                        showCustomRangePicker = true
                                    } else {
                                        onSelectDateFilter(filter)
                                    }
                                }
                            )
                        }

                        // Selected Window Summary Strip
                        item {
                            SelectedPeriodStrip(
                                windowLabel = analytics.dateWindow.label,
                                salesPaise = analytics.periodSummary.totalSalesPaise,
                                purchasesPaise = analytics.periodSummary.totalPurchasesPaise,
                                expensesPaise = analytics.periodSummary.totalExpensesPaise,
                                profitPaise = analytics.periodSummary.netProfitPaise,
                                onClick = onOpenReports
                            )
                        }

                        if (RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.VIEW_DASHBOARD)) {
                            // 1..4 Today's Snapshot
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader(
                                        title = "Today's Snapshot",
                                        actionLabel = "Sales Log",
                                        onActionClick = { onOpenSales("SALES") }
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        MetricKpiCard(
                                            label = "Today's Sales",
                                            value = FinancialCalculator.formatInrCompact(analytics.todaySalesPaise),
                                            subtitle = "Taxable net of returns",
                                            accentColor = semantic.profit,
                                            icon = Icons.AutoMirrored.Outlined.TrendingUp,
                                            onClick = { onOpenSales("SALES") },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_today_sales")
                                        )
                                        MetricKpiCard(
                                            label = "Today's Purchases",
                                            value = FinancialCalculator.formatInrCompact(analytics.todayPurchasesPaise),
                                            subtitle = "Inward bills net of debit",
                                            accentColor = MaterialTheme.colorScheme.primary,
                                            icon = Icons.Outlined.ShoppingBag,
                                            onClick = { onOpenSales("PURCHASES") },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_today_purchases")
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        MetricKpiCard(
                                            label = "Today's Expenses",
                                            value = FinancialCalculator.formatInrCompact(analytics.todayExpensesPaise),
                                            subtitle = "Operating outgo",
                                            accentColor = semantic.warning,
                                            icon = Icons.Outlined.Payments,
                                            onClick = onOpenExpenses,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_today_expenses")
                                        )
                                        MetricKpiCard(
                                            label = "Today's Gross Profit",
                                            value = FinancialCalculator.formatInrCompact(analytics.todayGrossProfitPaise),
                                            subtitle = "Sales minus purchases",
                                            accentColor = if (analytics.todayGrossProfitPaise >= 0L) semantic.profit else semantic.loss,
                                            icon = Icons.Outlined.AttachMoney,
                                            onClick = onOpenReports,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_today_gross_profit")
                                        )
                                    }
                                }
                            }

                            // 5..7 Month-to-Date Performance
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader(
                                        title = "Month-to-Date Performance",
                                        actionLabel = "P&L Report",
                                        onActionClick = onOpenReports
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        MetricKpiCard(
                                            label = "MTD Revenue",
                                            value = FinancialCalculator.formatInrCompact(analytics.mtdRevenuePaise),
                                            subtitle = "Current month net sales",
                                            accentColor = MaterialTheme.colorScheme.primary,
                                            icon = Icons.Outlined.AccountBalance,
                                            onClick = onOpenReports,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_mtd_revenue")
                                        )
                                        MetricKpiCard(
                                            label = "MTD Expenses",
                                            value = FinancialCalculator.formatInrCompact(analytics.mtdExpensesPaise),
                                            subtitle = "Current month opex",
                                            accentColor = semantic.warning,
                                            icon = Icons.Outlined.Receipt,
                                            onClick = onOpenExpenses,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_mtd_expenses")
                                        )
                                    }
                                    MetricKpiCard(
                                        label = "Month-to-Date Net Profit",
                                        value = FinancialCalculator.formatInrPaise(analytics.mtdProfitPaise),
                                        subtitle = "MTD Revenue minus Purchases (${FinancialCalculator.formatInrCompact(analytics.mtdPurchasesPaise)}) & Expenses",
                                        accentColor = if (analytics.mtdProfitPaise >= 0L) semantic.profit else semantic.loss,
                                        icon = Icons.Outlined.Assessment,
                                        onClick = onOpenReports,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("kpi_mtd_profit")
                                    )
                                }
                            }

                            // 8..10 Receivables, Payables, Inventory Valuation
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader(title = "Working Capital & Stock")
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        MetricKpiCard(
                                            label = "Customer Receivables",
                                            value = FinancialCalculator.formatInrCompact(analytics.outstandingCustomerPaymentsPaise),
                                            subtitle = "${analytics.openReceivableInvoicesCount} open bills",
                                            accentColor = semantic.warning,
                                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                            onClick = { onOpenSales("RECEIVABLES") },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_receivables")
                                        )
                                        MetricKpiCard(
                                            label = "Supplier Payables",
                                            value = FinancialCalculator.formatInrCompact(analytics.supplierPayablesPaise),
                                            subtitle = "${analytics.openPayableBillsCount} due bills",
                                            accentColor = semantic.loss,
                                            icon = Icons.Outlined.AccountBalanceWallet,
                                            onClick = { onOpenSales("PAYABLES") },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("kpi_payables")
                                        )
                                    }
                                    MetricKpiCard(
                                        label = "Total Inventory Valuation",
                                        value = FinancialCalculator.formatInrPaise(analytics.inventoryValuationPaise),
                                        subtitle = "${analytics.activeProductsCount} active SKUs • ${analytics.lowStockCount} low stock • ${analytics.expiringSoonCount} expiring",
                                        accentColor = MaterialTheme.colorScheme.primary,
                                        icon = Icons.Outlined.Inventory2,
                                        onClick = { onOpenInventory("ALL") },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("kpi_inventory_valuation")
                                    )
                                }
                            }
                        }

                        // 6 Quick Actions
                        item {
                            QuickActionsGrid(
                                role = data.activeRole,
                                onTriggerQuickAction = onTriggerQuickAction,
                                onOpenReports = onOpenReports
                            )
                        }

                        // Business Insights & Alerts
                        item {
                            BusinessInsightsSection(
                                alerts = analytics.alerts,
                                onAlertClick = { alert ->
                                    when (alert.type) {
                                        BusinessAlertType.LOW_STOCK -> onOpenInventory("LOW_STOCK")
                                        BusinessAlertType.EXPIRING_PRODUCTS -> onOpenInventory("EXPIRING")
                                        BusinessAlertType.OUTSTANDING_PAYMENTS -> onOpenSales("RECEIVABLES")
                                        BusinessAlertType.UNUSUAL_EXPENSE -> onOpenExpenses()
                                        BusinessAlertType.DECLINING_SALES -> onOpenReports()
                                    }
                                }
                            )
                        }

                        // 5 Modern Financial Charts
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionHeader(
                                    title = "Financial Analytics",
                                    actionLabel = "Full Reports",
                                    onActionClick = onOpenReports
                                )
                                DailySalesBarChart(
                                    points = analytics.dailySalesSeries,
                                    onClick = { onOpenSales("SALES") }
                                )
                                MonthlyRevenueBarChart(
                                    points = analytics.monthlyRevenueSeries,
                                    onClick = onOpenReports
                                )
                                ProfitTrendLineChart(
                                    points = analytics.profitTrendSeries,
                                    onClick = onOpenReports
                                )
                                ExpenseDonutChart(
                                    slices = analytics.expenseBreakdown,
                                    onClick = onOpenExpenses
                                )
                                TopSellingProductsCard(
                                    products = analytics.topSellingProducts,
                                    onClick = { onOpenInventory("ALL") }
                                )
                            }
                        }

                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }

    if (showCustomRangePicker) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showCustomRangePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = pickerState.selectedStartDateMillis
                        val end = pickerState.selectedEndDateMillis ?: start
                        if (start != null && end != null) {
                            onSelectCustomDateRange(start, end)
                        }
                        showCustomRangePicker = false
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomRangePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DateRangePicker(
                state = pickerState,
                title = { Text("Select Custom Date Range", modifier = Modifier.padding(16.dp)) },
                modifier = Modifier.height(420.dp)
            )
        }
    }
}

@Composable
private fun DateFilterChipRow(
    selectedFilter: DashboardDateFilter,
    customLabel: String?,
    onSelect: (DashboardDateFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DashboardDateFilter.entries.forEach { filter ->
            val label = if (filter == DashboardDateFilter.CUSTOM && !customLabel.isNullOrBlank()) {
                customLabel
            } else {
                filter.label
            }
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onSelect(filter) },
                label = { Text(label) },
                leadingIcon = if (filter == DashboardDateFilter.CUSTOM) {
                    {
                        Icon(
                            imageVector = Icons.Outlined.DateRange,
                            contentDescription = "Custom date range",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun SelectedPeriodStrip(
    windowLabel: String,
    salesPaise: Long,
    purchasesPaise: Long,
    expensesPaise: Long,
    profitPaise: Long,
    onClick: () -> Unit
) {
    val semantic = LocalVyaparColors.current
    VyaparCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Period Summary: $windowLabel",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Net ${FinancialCalculator.formatInrCompact(profitPaise)}",
                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge),
                color = if (profitPaise >= 0L) semantic.profit else semantic.loss
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PeriodMiniCol("Sales", FinancialCalculator.formatInrCompact(salesPaise))
            PeriodMiniCol("Purchases", FinancialCalculator.formatInrCompact(purchasesPaise))
            PeriodMiniCol("Expenses", FinancialCalculator.formatInrCompact(expensesPaise))
        }
    }
}

@Composable
private fun PeriodMiniCol(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
        )
    }
}

@Composable
private fun QuickActionsGrid(
    role: UserRole,
    onTriggerQuickAction: (QuickActionType) -> Unit,
    onOpenReports: () -> Unit
) {
    val canSell = RolePermissionMatrix.hasPermission(role, ErpPermission.CREATE_SALES_INVOICE)
    val canManageProd = RolePermissionMatrix.hasPermission(role, ErpPermission.MANAGE_PRODUCTS)
    val canPurchase = RolePermissionMatrix.hasPermission(role, ErpPermission.CREATE_PURCHASE_BILL)
    val canExpense = RolePermissionMatrix.hasPermission(role, ErpPermission.MANAGE_EXPENSES)
    val canCustomer = RolePermissionMatrix.hasPermission(role, ErpPermission.MANAGE_CUSTOMERS)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title = "Quick Actions")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickActionButtonCard(
                icon = Icons.Outlined.Receipt,
                label = "Create New Bill",
                enabled = canSell,
                onClick = { onTriggerQuickAction(QuickActionType.CREATE_BILL) },
                testTag = "qa_create_bill",
                modifier = Modifier.weight(1f)
            )
            QuickActionButtonCard(
                icon = Icons.Outlined.AddBox,
                label = "Add Product",
                enabled = canManageProd,
                onClick = { onTriggerQuickAction(QuickActionType.ADD_PRODUCT) },
                testTag = "qa_add_product",
                modifier = Modifier.weight(1f)
            )
            QuickActionButtonCard(
                icon = Icons.Outlined.AddShoppingCart,
                label = "Record Purchase",
                enabled = canPurchase,
                onClick = { onTriggerQuickAction(QuickActionType.RECORD_PURCHASE) },
                testTag = "qa_record_purchase",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickActionButtonCard(
                icon = Icons.Outlined.Payments,
                label = "Add Expense",
                enabled = canExpense,
                onClick = { onTriggerQuickAction(QuickActionType.ADD_EXPENSE) },
                testTag = "qa_add_expense",
                modifier = Modifier.weight(1f)
            )
            QuickActionButtonCard(
                icon = Icons.Outlined.PersonAdd,
                label = "Add Customer",
                enabled = canCustomer,
                onClick = { onTriggerQuickAction(QuickActionType.ADD_CUSTOMER) },
                testTag = "qa_add_customer",
                modifier = Modifier.weight(1f)
            )
            QuickActionButtonCard(
                icon = Icons.Outlined.Assessment,
                label = "View Reports",
                enabled = true,
                onClick = onOpenReports,
                testTag = "qa_view_reports",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickActionButtonCard(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shadowElevation = if (enabled) 1.dp else 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (enabled) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BusinessInsightsSection(
    alerts: List<BusinessAlert>,
    onAlertClick: (BusinessAlert) -> Unit
) {
    val semantic = LocalVyaparColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title = "Business Insights & Alerts")
        if (alerts.isEmpty()) {
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "All business signals healthy",
                        tint = semantic.profit
                    )
                    Column {
                        Text(
                            text = "All Operations Healthy",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "No low stock, expiring SKUs, overdue receivables, or expense spikes detected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            alerts.forEach { alert ->
                val accentColor: Color
                val containerColor: Color
                when (alert.severity) {
                    BusinessAlertSeverity.CRITICAL -> {
                        accentColor = semantic.loss
                        containerColor = semantic.lossContainer
                    }
                    BusinessAlertSeverity.WARNING -> {
                        accentColor = semantic.warning
                        containerColor = semantic.warningContainer
                    }
                    BusinessAlertSeverity.INFO -> {
                        accentColor = MaterialTheme.colorScheme.primary
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    }
                }
                val icon = when (alert.type) {
                    BusinessAlertType.LOW_STOCK -> Icons.Outlined.Inventory2
                    BusinessAlertType.OUTSTANDING_PAYMENTS -> Icons.Outlined.AccountBalanceWallet
                    BusinessAlertType.UNUSUAL_EXPENSE -> Icons.Outlined.WarningAmber
                    BusinessAlertType.DECLINING_SALES -> Icons.AutoMirrored.Outlined.TrendingDown
                    BusinessAlertType.EXPIRING_PRODUCTS -> Icons.Outlined.Schedule
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onAlertClick(alert) }
                        .testTag(alert.id),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(containerColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = alert.title,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = alert.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                StatusPill(
                                    text = alert.metricBadge,
                                    containerColor = containerColor,
                                    contentColor = accentColor
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = alert.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = alert.actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoBusinessOnboardingCard(
    onCreateBusinessClick: () -> Unit,
    onEnableDemoMode: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusPill(
                text = "COMPLETE BUSINESS ONBOARDING",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "Register your first business workspace",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Set up your trade identity, GST/PAN registration, store logo, and financial year preferences with strict business-level Cloud Firestore isolation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCreateBusinessClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("onboarding_create_business_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddBusiness,
                        contentDescription = "Start onboarding",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Start Onboarding")
                }
                OutlinedButton(
                    onClick = onEnableDemoMode,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("onboarding_demo_mode_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Science,
                        contentDescription = "Try isolated demo mode",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Demo Mode")
                }
            }
        }
    }
}

@Composable
private fun ActiveWorkspaceHeroCard(
    business: BusinessProfile,
    activeRole: UserRole,
    logoBitmap: ImageBitmap?,
    financialYearLabel: String,
    onManageClick: () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
        )
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primary
    ) {
        Column(
            modifier = Modifier
                .background(gradient)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = business.parsedBusinessType.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = activeRole.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    text = "${business.invoicePrefix} • $financialYearLabel",
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium),
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (logoBitmap != null) {
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = "${business.name} logo",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = business.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        text = "${business.businessCategory} • ${business.city.ifBlank { business.stateName }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    )
                }
                OutlinedButton(
                    onClick = onManageClick,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.45f))
                ) {
                    Text(text = "Manage", color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}
