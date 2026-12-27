package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.BranchLocation
import com.example.data.model.IndianStates
import com.example.data.model.StockTransferRecord
import com.example.data.model.StockTransferStatus
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.branch.BranchSummaryMetrics
import com.example.domain.branch.ConsolidatedBranchReport
import com.example.domain.branch.MultiBranchEngine
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BRANCH_TABS = listOf("Branches", "Reports", "Transfers")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BranchesScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    mutationState: MutationState = MutationState.Idle,
    onSaveBranch: (BranchLocation, () -> Unit) -> Unit = { _, _ -> },
    onExecuteStockTransfer: (
        productId: String,
        sourceBranchId: String,
        sourceBranchName: String,
        targetBranchId: String,
        targetBranchName: String,
        quantityMillis: Long,
        notes: String?,
        onSuccess: () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onOpenFullReports: () -> Unit = {},
    onExitDemoMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var reportSelectedBranchId by rememberSaveable { mutableStateOf("ALL") }

    var showBranchEditor by remember { mutableStateOf(false) }
    var editingBranch by remember { mutableStateOf<BranchLocation?>(null) }

    var showTransferDialog by remember { mutableStateOf(false) }
    var transferSourceBranchId by remember { mutableStateOf<String?>(null) }

    val data = (dashboardState as? UiState.Success)?.data
    val canManageBranches = data != null && RolePermissionMatrix.hasEffectivePermission(
        data.activeMembership,
        data.activeRole,
        ErpPermission.EDIT_BUSINESS_SETTINGS
    )
    val canTransferStock = data != null && RolePermissionMatrix.hasEffectivePermission(
        data.activeMembership,
        data.activeRole,
        ErpPermission.MANAGE_INVENTORY
    )

    val branchReport = remember(data?.snapshot, data?.activeMembership, data?.activeRole) {
        if (data == null) ConsolidatedBranchReport()
        else MultiBranchEngine.buildBranchReport(
            snapshot = data.snapshot,
            membership = data.activeMembership,
            role = data.activeRole
        )
    }

    val allActiveBranches = remember(data?.snapshot?.branches) {
        data?.snapshot?.branches?.filter { it.active }.orEmpty()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (data != null && !data.isDemoMode) {
                if (selectedTab == 2 && canTransferStock && allActiveBranches.size >= 2) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            transferSourceBranchId = branchReport.branches.firstOrNull()?.branch?.id
                            showTransferDialog = true
                        },
                        icon = { Icon(Icons.Outlined.SwapHoriz, contentDescription = "New transfer") },
                        text = { Text("New Transfer") },
                        modifier = Modifier.testTag("fab_new_stock_transfer")
                    )
                } else if (selectedTab == 0 && canManageBranches) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingBranch = null
                            showBranchEditor = true
                        },
                        icon = { Icon(Icons.Outlined.AddBusiness, contentDescription = "Add branch") },
                        text = { Text("Add Branch") },
                        modifier = Modifier.testTag("fab_add_branch")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (dashboardState) {
                is UiState.Loading -> VyaparLoadingState(message = "Loading branches & inventory...")
                is UiState.Error -> VyaparErrorState(message = dashboardState.message)
                is UiState.Empty -> VyaparEmptyState(
                    icon = Icons.Outlined.Storefront,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
                is UiState.Success -> {
                    val activeData = dashboardState.data
                    Column(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxSize()
                    ) {
                        if (activeData.isDemoMode) {
                            DemoModeBanner(
                                onExitDemo = onExitDemoMode,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        AccessScopeBanner(
                            report = branchReport,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        PrimaryTabRow(selectedTabIndex = selectedTab) {
                            BRANCH_TABS.forEachIndexed { idx, title ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("branch_tab_${title.lowercase()}")
                                )
                            }
                        }

                        when (selectedTab) {
                            0 -> BranchesListTab(
                                report = branchReport,
                                canManageBranches = canManageBranches && !activeData.isDemoMode,
                                canTransferStock = canTransferStock && !activeData.isDemoMode && allActiveBranches.size >= 2,
                                onEditBranch = {
                                    editingBranch = it
                                    showBranchEditor = true
                                },
                                onViewBranchReport = { branchId ->
                                    reportSelectedBranchId = branchId
                                    selectedTab = 1
                                },
                                onTransferFromBranch = { branchId ->
                                    transferSourceBranchId = branchId
                                    showTransferDialog = true
                                }
                            )
                            1 -> BranchReportsTab(
                                report = branchReport,
                                selectedBranchId = reportSelectedBranchId,
                                onSelectBranchId = { reportSelectedBranchId = it },
                                onOpenFullReports = onOpenFullReports
                            )
                            2 -> StockTransfersTab(
                                transfers = activeData.snapshot.stockTransfers,
                                canTransferStock = canTransferStock && !activeData.isDemoMode && allActiveBranches.size >= 2,
                                onStartTransfer = {
                                    transferSourceBranchId = branchReport.branches.firstOrNull()?.branch?.id
                                    showTransferDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBranchEditor && data != null) {
        BranchEditorDialog(
            initial = editingBranch,
            employees = data.snapshot.employees,
            defaultStateCode = data.activeBusiness?.stateCode.orEmpty(),
            isSaving = mutationState is MutationState.InProgress,
            onDismiss = {
                if (mutationState !is MutationState.InProgress) {
                    showBranchEditor = false
                    editingBranch = null
                }
            },
            onSave = { updated ->
                onSaveBranch(updated) {
                    showBranchEditor = false
                    editingBranch = null
                }
            }
        )
    }

    if (showTransferDialog && data != null) {
        BranchStockTransferDialog(
            products = data.snapshot.products,
            allBranches = allActiveBranches,
            initialSourceBranchId = transferSourceBranchId,
            membership = data.activeMembership,
            role = data.activeRole,
            isSaving = mutationState is MutationState.InProgress,
            onDismiss = {
                if (mutationState !is MutationState.InProgress) {
                    showTransferDialog = false
                }
            },
            onConfirmTransfer = { prodId, srcId, srcName, dstId, dstName, qtyMillis, notes ->
                onExecuteStockTransfer(prodId, srcId, srcName, dstId, dstName, qtyMillis, notes) {
                    showTransferDialog = false
                }
            }
        )
    }
}

@Composable
private fun AccessScopeBanner(
    report: ConsolidatedBranchReport,
    modifier: Modifier = Modifier
) {
    val isRestricted = !report.isConsolidatedAllBranches
    val containerColor = if (isRestricted) {
        LocalVyaparColors.current.warningContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    }
    val contentColor = if (isRestricted) {
        LocalVyaparColors.current.warning
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .testTag(if (isRestricted) "branch_restricted_banner" else "branch_consolidated_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isRestricted) Icons.Outlined.Lock else Icons.Outlined.VerifiedUser,
                contentDescription = if (isRestricted) "Restricted branch access" else "Consolidated access",
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = report.restrictedNotice
                    ?: "Consolidated all-branch view enabled (${report.branches.size} active ${if (report.branches.size == 1) "branch" else "branches"}).",
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BranchesListTab(
    report: ConsolidatedBranchReport,
    canManageBranches: Boolean,
    canTransferStock: Boolean,
    onEditBranch: (BranchLocation) -> Unit,
    onViewBranchReport: (String) -> Unit,
    onTransferFromBranch: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("branches_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            BranchKpiStrip(report = report)
        }

        if (report.branches.isEmpty()) {
            item {
                VyaparEmptyState(
                    icon = Icons.Outlined.Storefront,
                    title = "No accessible branches",
                    message = report.restrictedNotice ?: "Add your first store or warehouse branch to begin tracking multi-branch stock and sales."
                )
            }
        } else {
            items(report.branches, key = { it.branch.id }) { metrics ->
                BranchDetailCard(
                    metrics = metrics,
                    canManageBranches = canManageBranches,
                    canTransferStock = canTransferStock,
                    onEdit = { onEditBranch(metrics.branch) },
                    onViewReport = { onViewBranchReport(metrics.branch.id) },
                    onTransfer = { onTransferFromBranch(metrics.branch.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun BranchKpiStrip(report: ConsolidatedBranchReport) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BranchKpiTile(label = "Branches", value = "${report.branches.size}")
        BranchKpiTile(label = "Inventory Value", value = FinancialCalculator.formatInrCompact(report.totalInventoryValuationPaise))
        BranchKpiTile(label = "Net Sales", value = FinancialCalculator.formatInrCompact(report.totalNetSalesPaise))
        BranchKpiTile(label = "Staff", value = "${report.totalActiveEmployees}")
        BranchKpiTile(label = "Transfers", value = "${report.totalTransfersCount}")
    }
}

@Composable
private fun BranchKpiTile(label: String, value: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.widthIn(min = 112.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BranchDetailCard(
    metrics: BranchSummaryMetrics,
    canManageBranches: Boolean,
    canTransferStock: Boolean,
    onEdit: () -> Unit,
    onViewReport: () -> Unit,
    onTransfer: () -> Unit
) {
    val branch = metrics.branch
    val stateName = branch.stateCode?.let { IndianStates.findByCode(it)?.name }

    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("branch_card_${branch.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Storefront,
                        contentDescription = branch.name,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(branch.name, style = MaterialTheme.typography.titleMedium)
                        if (branch.isPrimary) {
                            StatusPill(
                                text = "HQ",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append(branch.code)
                            if (!branch.city.isNullOrBlank()) append(" • ${branch.city}")
                            if (!stateName.isNullOrBlank()) append(" ($stateName)")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            StatusPill(
                text = "${metrics.activeEmployeeCount} staff",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        if (!branch.address.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = branch.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = Icons.Outlined.PersonOutline,
                    contentDescription = "Branch manager",
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Manager: ${branch.managerName?.ifBlank { "Unassigned" } ?: "Unassigned"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!branch.phone.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Phone,
                        contentDescription = "Branch phone",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = branch.phone,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BranchMetricCol("Stock SKUs", "${metrics.skuCount} (${metrics.lowStockCount} low)")
            BranchMetricCol("Stock Value", FinancialCalculator.formatInrCompact(metrics.inventoryValuationPaise))
            BranchMetricCol("Net Sales", FinancialCalculator.formatInrCompact(metrics.netSalesPaise))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BranchMetricCol("Purchases", FinancialCalculator.formatInrCompact(metrics.purchaseTotalPaise))
            BranchMetricCol("Expenses", FinancialCalculator.formatInrCompact(metrics.expenseTotalPaise))
            BranchMetricCol("Transfers", "In ${metrics.incomingTransfersCount} / Out ${metrics.outgoingTransfersCount}")
        }

        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = onViewReport,
                modifier = Modifier.testTag("branch_report_btn_${branch.id}")
            ) {
                Icon(Icons.Outlined.Assessment, contentDescription = "Branch report", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Report")
            }
            if (canTransferStock) {
                OutlinedButton(
                    onClick = onTransfer,
                    modifier = Modifier.testTag("branch_transfer_btn_${branch.id}")
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = "Transfer stock", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Transfer")
                }
            }
            if (canManageBranches) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("branch_edit_btn_${branch.id}")
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit branch", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit")
                }
            }
        }
    }
}

@Composable
private fun BranchMetricCol(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BranchReportsTab(
    report: ConsolidatedBranchReport,
    selectedBranchId: String,
    onSelectBranchId: (String) -> Unit,
    onOpenFullReports: () -> Unit
) {
    val focusedBranch = report.branches.firstOrNull { it.branch.id == selectedBranchId }
    val showConsolidated = selectedBranchId == "ALL" || focusedBranch == null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("branch_reports_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showConsolidated,
                    onClick = { onSelectBranchId("ALL") },
                    label = {
                        Text(if (report.isConsolidatedAllBranches) "Consolidated All" else "Assigned Combined")
                    },
                    modifier = Modifier.testTag("report_chip_consolidated")
                )
                report.branches.forEach { b ->
                    FilterChip(
                        selected = !showConsolidated && b.branch.id == selectedBranchId,
                        onClick = { onSelectBranchId(b.branch.id) },
                        label = { Text(b.branch.name) },
                        modifier = Modifier.testTag("report_chip_${b.branch.id}")
                    )
                }
            }
        }

        item {
            val sales = if (showConsolidated) report.totalSalesRevenuePaise else focusedBranch.salesRevenuePaise
            val returns = if (showConsolidated) report.totalSalesReturnsPaise else focusedBranch.salesReturnsPaise
            val netSales = if (showConsolidated) report.totalNetSalesPaise else focusedBranch.netSalesPaise
            val purchases = if (showConsolidated) report.totalPurchasePaise else focusedBranch.purchaseTotalPaise
            val expenses = if (showConsolidated) report.totalExpensePaise else focusedBranch.expenseTotalPaise
            val contrib = if (showConsolidated) report.totalNetContributionPaise else focusedBranch.netContributionPaise
            val invValue = if (showConsolidated) report.totalInventoryValuationPaise else focusedBranch.inventoryValuationPaise

            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (showConsolidated) {
                        if (report.isConsolidatedAllBranches) "Consolidated Business Summary" else "Assigned Branches Summary"
                    } else {
                        "${focusedBranch.branch.name} Summary"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Excludes inter-branch stock transfers so revenue & purchases are never double-counted.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                ReportSummaryRow("Gross Sales (Taxable)", FinancialCalculator.formatInrPaise(sales))
                ReportSummaryRow("Sales Returns (Credit Notes)", "- ${FinancialCalculator.formatInrPaise(returns)}")
                ReportSummaryRow("Net Revenue", FinancialCalculator.formatInrPaise(netSales), bold = true)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ReportSummaryRow("Net Purchases", FinancialCalculator.formatInrPaise(purchases))
                ReportSummaryRow("Operating Expenses", FinancialCalculator.formatInrPaise(expenses))
                ReportSummaryRow(
                    "Branch Contribution (Cash Outlay Basis)",
                    FinancialCalculator.formatInrPaise(contrib),
                    bold = true,
                    valueColor = if (contrib >= 0L) LocalVyaparColors.current.profit else LocalVyaparColors.current.loss
                )
                ReportSummaryRow("Inventory Valuation at Cost", FinancialCalculator.formatInrPaise(invValue))

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenFullReports,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_full_financial_reports_btn")
                ) {
                    Icon(Icons.Outlined.Assessment, contentDescription = "Open full reports", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Full P&L & Tax Reports")
                }
            }
        }

        if (report.branches.size >= 2) {
            item {
                BranchComparisonChartCard(branches = report.branches)
            }
        }

        items(report.branches, key = { "rep_${it.branch.id}" }) { metrics ->
            val share = report.salesSharePercent(metrics)
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(metrics.branch.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${metrics.salesCount} sales • ${metrics.purchaseCount} purchases • ${metrics.skuCount} active SKUs",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "$share% share",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (share / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BranchMetricCol("Net Sales", FinancialCalculator.formatInrCompact(metrics.netSalesPaise))
                    BranchMetricCol("Purchases", FinancialCalculator.formatInrCompact(metrics.purchaseTotalPaise))
                    BranchMetricCol("Expenses", FinancialCalculator.formatInrCompact(metrics.expenseTotalPaise))
                    BranchMetricCol("Stock Value", FinancialCalculator.formatInrCompact(metrics.inventoryValuationPaise))
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun ReportSummaryRow(
    label: String,
    value: String,
    bold: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = valueColor
        )
    }
}

@Composable
private fun BranchComparisonChartCard(branches: List<BranchSummaryMetrics>) {
    val salesColor = LocalVyaparColors.current.profit
    val purchaseColor = MaterialTheme.colorScheme.primary
    val expenseColor = LocalVyaparColors.current.warning
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxVal = branches.maxOfOrNull {
        maxOf(it.netSalesPaise, it.purchaseTotalPaise, it.expenseTotalPaise)
    }?.coerceAtLeast(1L) ?: 1L

    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Text("Branch Financial Comparison", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ChartLegendDot("Sales", salesColor)
            ChartLegendDot("Purchases", purchaseColor)
            ChartLegendDot("Expenses", expenseColor)
        }
        Spacer(modifier = Modifier.height(12.dp))
        branches.forEach { b ->
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(b.branch.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    Text(
                        FinancialCalculator.formatInrCompact(b.netSalesPaise),
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                        color = salesColor
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                ) {
                    val barH = 7.dp.toPx()
                    val gap = 3.dp.toPx()
                    val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    val values = listOf(
                        b.netSalesPaise to salesColor,
                        b.purchaseTotalPaise to purchaseColor,
                        b.expenseTotalPaise to expenseColor
                    )
                    values.forEachIndexed { idx, (value, color) ->
                        val top = idx * (barH + gap)
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, top),
                            size = Size(size.width, barH),
                            cornerRadius = radius
                        )
                        val w = (value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) * size.width
                        if (w > 0f) {
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(0f, top),
                                size = Size(w.coerceAtLeast(4f), barH),
                                cornerRadius = radius
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StockTransfersTab(
    transfers: List<StockTransferRecord>,
    canTransferStock: Boolean,
    onStartTransfer: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stock_transfers_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (canTransferStock) {
            item {
                Button(
                    onClick = onStartTransfer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_start_stock_transfer")
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = "Transfer stock", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Transfer Stock Between Branches")
                }
            }
        }

        if (transfers.isEmpty()) {
            item {
                VyaparEmptyState(
                    icon = Icons.Outlined.SwapHoriz,
                    title = "No stock transfers yet",
                    message = "Move inventory between warehouses and showrooms with full inter-branch audit tracking."
                )
            }
        } else {
            items(transfers, key = { it.id.ifBlank { it.transferNumber } }) { transfer ->
                val (statusBg, statusFg) = when (transfer.parsedStatus) {
                    StockTransferStatus.COMPLETED -> LocalVyaparColors.current.profitContainer to LocalVyaparColors.current.profit
                    StockTransferStatus.IN_TRANSIT -> LocalVyaparColors.current.warningContainer to LocalVyaparColors.current.warning
                    StockTransferStatus.CANCELLED -> LocalVyaparColors.current.lossContainer to LocalVyaparColors.current.loss
                }
                VyaparCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transfer_card_${transfer.transferNumber}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = transfer.transferNumber,
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(transfer.productName, style = MaterialTheme.typography.titleSmall)
                        }
                        StatusPill(
                            text = transfer.parsedStatus.label,
                            containerColor = statusBg,
                            contentColor = statusFg
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(transfer.sourceBranchName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "to",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(transfer.targetBranchName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Qty: ${formatQtyMillis(transfer.quantityMillis)} ${transfer.unit}",
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Value: ${FinancialCalculator.formatInrPaise(transfer.totalValuePaise)}",
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!transfer.notes.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = transfer.notes,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val dateStr = if (transfer.effectiveDateMillis > 0L) formatter.format(Date(transfer.effectiveDateMillis)) else "Recent"
                    Text(
                        text = "By ${transfer.requestedByName.ifBlank { "Team" }} • $dateStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}
