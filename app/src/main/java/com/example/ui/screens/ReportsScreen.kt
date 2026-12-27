package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.core.util.ReportExportUtility
import com.example.data.model.BusinessProfile
import com.example.domain.accounting.AccountingBasis
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.FinancialReportEngine
import com.example.domain.accounting.FinancialReportType
import com.example.domain.accounting.GeneratedFinancialReport
import com.example.domain.accounting.MetricTone
import com.example.domain.accounting.ReportColumnAlign
import com.example.domain.accounting.ReportDatePreset
import com.example.domain.accounting.ReportFilterState
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.ProfitWaterfallChartCard
import com.example.ui.components.ReportMetricBarChartCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    onSelectDateFilter: (DashboardDateFilter) -> Unit,
    onSelectCustomDateRange: (Long, Long) -> Unit,
    onOpenSales: (String) -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenInventory: (String) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAccounting: () -> Unit = {},
    onOpenPredictiveAnalytics: () -> Unit = {},
    onNotify: (String, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var selectedReportName by rememberSaveable { mutableStateOf(FinancialReportType.PROFIT_AND_LOSS.name) }
    var selectedPresetName by rememberSaveable { mutableStateOf(ReportDatePreset.THIS_FY.name) }
    var selectedBasisName by rememberSaveable { mutableStateOf(AccountingBasis.ACCRUAL.name) }
    var customStartMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var customEndMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var customerId by rememberSaveable { mutableStateOf<String?>(null) }
    var supplierId by rememberSaveable { mutableStateOf<String?>(null) }
    var branchId by rememberSaveable { mutableStateOf<String?>(null) }

    var showCustomPicker by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val selectedReport = remember(selectedReportName) {
        FinancialReportType.entries.firstOrNull { it.name == selectedReportName }
            ?: FinancialReportType.PROFIT_AND_LOSS
    }
    val selectedPreset = remember(selectedPresetName) {
        ReportDatePreset.entries.firstOrNull { it.name == selectedPresetName }
            ?: ReportDatePreset.THIS_FY
    }
    val selectedBasis = remember(selectedBasisName) {
        AccountingBasis.entries.firstOrNull { it.name == selectedBasisName }
            ?: AccountingBasis.ACCRUAL
    }
    val filterState = ReportFilterState(
        dateFilter = when (selectedPreset) {
            ReportDatePreset.TODAY -> DashboardDateFilter.TODAY
            ReportDatePreset.THIS_WEEK -> DashboardDateFilter.THIS_WEEK
            ReportDatePreset.THIS_MONTH -> DashboardDateFilter.THIS_MONTH
            ReportDatePreset.CUSTOM -> DashboardDateFilter.CUSTOM
            else -> DashboardDateFilter.THIS_MONTH
        },
        customStartMillis = customStartMillis,
        customEndMillis = customEndMillis,
        productId = productId,
        category = category,
        customerId = customerId,
        supplierId = supplierId,
        branchId = branchId,
        accountingBasis = selectedBasis
    )

    var pendingExportBundle by remember { mutableStateOf<Pair<BusinessProfile, GeneratedFinancialReport>?>(null) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val bundle = pendingExportBundle ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            ReportExportUtility.writePdfToUri(context, uri, bundle.first, bundle.second)
                .onSuccess { onNotify("Saved ${bundle.second.title} PDF.", false) }
                .onFailure { onNotify(it.localizedMessage ?: "PDF export failed.", true) }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val bundle = pendingExportBundle ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            ReportExportUtility.writeCsvToUri(context, uri, bundle.first, bundle.second)
                .onSuccess { onNotify("Saved ${bundle.second.title} CSV.", false) }
                .onFailure { onNotify(it.localizedMessage ?: "CSV export failed.", true) }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Compiling financial statements and 13 reports...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) { VyaparErrorState(message = dashboardState.message) }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(Icons.Outlined.Assessment, dashboardState.title, dashboardState.message)
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val business = data.activeBusiness ?: BusinessProfile(name = "VyaparOS")
                val fyStart = (data.businessSettings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
                val semantic = LocalVyaparColors.current

                val dateWindow = remember(selectedPreset, customStartMillis, customEndMillis, fyStart) {
                    FinancialReportEngine.resolvePresetWindow(
                        preset = selectedPreset,
                        customStartMillis = customStartMillis,
                        customEndMillis = customEndMillis,
                        financialYearStartMonth = fyStart
                    )
                }

                val filterOptions = remember(data.snapshot) {
                    FinancialReportEngine.buildFilterOptions(data.snapshot)
                }

                val report = remember(selectedReport, data.snapshot, filterState, dateWindow, fyStart) {
                    FinancialReportEngine.generateReport(
                        reportType = selectedReport,
                        snapshot = data.snapshot,
                        filters = filterState,
                        dateWindow = dateWindow,
                        financialYearStartMonth = fyStart
                    )
                }

                val otherBasisPnl = remember(selectedReport, data.snapshot, filterState, dateWindow, selectedBasis) {
                    if (selectedReport == FinancialReportType.PROFIT_AND_LOSS) {
                        val altBasis = if (selectedBasis == AccountingBasis.ACCRUAL) AccountingBasis.CASH else AccountingBasis.ACCRUAL
                        FinancialReportEngine.computeProfitAndLoss(data.snapshot, filterState, dateWindow, altBasis)
                    } else null
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize()
                        .testTag("reports_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    // 13-Report Selector Strip
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "13 Financial Reports",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = onOpenPredictiveAnalytics,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("reports_open_predictive_btn")
                                    ) {
                                        Icon(Icons.Outlined.AutoGraph, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Forecast")
                                    }
                                    TextButton(
                                        onClick = onOpenAccounting,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("reports_open_accounting_btn")
                                    ) {
                                        Icon(Icons.Outlined.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ledger")
                                    }
                                }
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("reports_type_strip")
                            ) {
                                items(FinancialReportType.entries, key = { it.name }) { type ->
                                    FilterChip(
                                        selected = selectedReport == type,
                                        onClick = { selectedReportName = type.name },
                                        label = { Text(type.shortLabel) },
                                        modifier = Modifier.testTag("report_chip_${type.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Date Presets + Multi-Dimension Filter Button
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showFilterSheet = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("reports_open_filters_btn")
                            ) {
                                Icon(Icons.Outlined.FilterList, contentDescription = "Filters", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (filterState.activeDimensionFilterCount > 0) {
                                        "Filters (${filterState.activeDimensionFilterCount})"
                                    } else "Filters"
                                )
                            }
                            ReportDatePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = selectedPreset == preset,
                                    onClick = {
                                        if (preset == ReportDatePreset.CUSTOM) {
                                            showCustomPicker = true
                                        } else {
                                            selectedPresetName = preset.name
                                            when (preset) {
                                                ReportDatePreset.TODAY -> onSelectDateFilter(DashboardDateFilter.TODAY)
                                                ReportDatePreset.THIS_WEEK -> onSelectDateFilter(DashboardDateFilter.THIS_WEEK)
                                                ReportDatePreset.THIS_MONTH -> onSelectDateFilter(DashboardDateFilter.THIS_MONTH)
                                                else -> Unit
                                            }
                                        }
                                    },
                                    label = {
                                        Text(
                                            if (preset == ReportDatePreset.CUSTOM && selectedPreset == ReportDatePreset.CUSTOM) {
                                                dateWindow.label
                                            } else preset.label
                                        )
                                    },
                                    modifier = Modifier.testTag("reports_preset_${preset.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Report Header + Accounting Basis Toggle
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(report.title, style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        text = report.filterSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    text = report.basisLabel.uppercase(),
                                    containerColor = if (report.basis == AccountingBasis.CASH) semantic.profitContainer else MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = if (report.basis == AccountingBasis.CASH) semantic.profit else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            if (selectedReport.supportsBasisToggle) {
                                Spacer(Modifier.height(10.dp))
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    AccountingBasis.entries.forEachIndexed { idx, basis ->
                                        SegmentedButton(
                                            selected = selectedBasis == basis,
                                            onClick = { selectedBasisName = basis.name },
                                            shape = SegmentedButtonDefaults.itemShape(idx, AccountingBasis.entries.size),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("report_basis_${basis.name.lowercase()}")
                                        ) {
                                            Text(basis.label)
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            ReportExportActionsBar(
                                onSavePdf = {
                                    pendingExportBundle = business to report
                                    savePdfLauncher.launch(ReportExportUtility.suggestedFilename(report, "pdf"))
                                },
                                onSharePdf = {
                                    ReportExportUtility.shareReportPdf(context, business, report)
                                        .onFailure { onNotify(it.localizedMessage ?: "Unable to share PDF.", true) }
                                },
                                onSaveCsv = {
                                    pendingExportBundle = business to report
                                    saveCsvLauncher.launch(ReportExportUtility.suggestedFilename(report, "csv"))
                                },
                                onShareCsv = {
                                    ReportExportUtility.shareReportCsv(context, business, report)
                                        .onFailure { onNotify(it.localizedMessage ?: "Unable to share CSV.", true) }
                                }
                            )
                        }
                    }

                    // Summary KPIs
                    if (report.summaryMetrics.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                report.summaryMetrics.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { metric ->
                                            val valueColor = when (metric.tone) {
                                                MetricTone.PROFIT -> semantic.profit
                                                MetricTone.WARNING -> semantic.warning
                                                MetricTone.LOSS -> semantic.loss
                                                MetricTone.PRIMARY -> MaterialTheme.colorScheme.primary
                                                MetricTone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
                                            }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Text(metric.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(metric.value, style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium), color = valueColor)
                                                    if (metric.hint.isNotBlank()) {
                                                        Text(metric.hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // Report Chart
                    item {
                        val pnl = report.pnlStatement
                        if (pnl != null) {
                            ProfitWaterfallChartCard(pnl = pnl)
                        } else {
                            ReportMetricBarChartCard(
                                title = report.chartTitle,
                                subtitle = report.chartSubtitle,
                                points = report.chartPoints,
                                primaryLabel = if (report.reportType == FinancialReportType.CASH_FLOW) "Inflow" else if (report.reportType == FinancialReportType.TAX_SUMMARY) "Output" else "Value",
                                secondaryLabel = report.secondaryChartLabel
                            )
                        }
                    }

                    // Full 10-line P&L Statement OR Tabular Report
                    if (report.pnlStatement != null) {
                        item {
                            PnlBreakdownDetailCard(
                                pnl = report.pnlStatement,
                                otherBasisPnl = otherBasisPnl
                            )
                        }
                    } else {
                        item {
                            SectionHeader(
                                title = "Detailed Rows (${report.rows.size})",
                                actionLabel = when (report.reportType) {
                                    FinancialReportType.EXPENSE -> "Expenses"
                                    FinancialReportType.INVENTORY_VALUATION, FinancialReportType.STOCK_MOVEMENT -> "Inventory"
                                    else -> "Sales"
                                },
                                onActionClick = {
                                    when (report.reportType) {
                                        FinancialReportType.EXPENSE -> onOpenExpenses()
                                        FinancialReportType.INVENTORY_VALUATION, FinancialReportType.STOCK_MOVEMENT -> onOpenInventory("ALL")
                                        else -> onOpenSales("ALL")
                                    }
                                }
                            )
                        }

                        item {
                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                // Column header
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    report.columns.forEach { col ->
                                        Text(
                                            text = col.header,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = if (col.align == ReportColumnAlign.END) TextAlign.End else TextAlign.Start,
                                            modifier = Modifier.weight(col.weight),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                HorizontalDivider()

                                if (report.rows.isEmpty()) {
                                    Box(modifier = Modifier.padding(vertical = 20.dp)) {
                                        Text(
                                            text = "No finalized records match your selected period and filters.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    report.rows.forEachIndexed { idx, row ->
                                        val rowColor = when (row.tone) {
                                            MetricTone.PROFIT -> semantic.profit
                                            MetricTone.WARNING -> semantic.warning
                                            MetricTone.LOSS -> semantic.loss
                                            MetricTone.PRIMARY -> MaterialTheme.colorScheme.primary
                                            MetricTone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            report.columns.forEachIndexed { cIdx, col ->
                                                val cell = row.cells.getOrNull(cIdx).orEmpty()
                                                val parts = cell.split("\n")
                                                Column(
                                                    modifier = Modifier.weight(col.weight),
                                                    horizontalAlignment = if (col.align == ReportColumnAlign.END) Alignment.End else Alignment.Start
                                                ) {
                                                    Text(
                                                        text = parts.first(),
                                                        style = if (col.align == ReportColumnAlign.END) {
                                                            VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                                                        } else MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (row.emphasize) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (cIdx == report.columns.lastIndex) rowColor else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (parts.size > 1) {
                                                        Text(
                                                            text = parts.drop(1).joinToString(" • "),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (idx < report.rows.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                        }
                                    }

                                    report.totalsRow?.let { tot ->
                                        HorizontalDivider(thickness = 1.5.dp, modifier = Modifier.padding(top = 4.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            report.columns.forEachIndexed { cIdx, col ->
                                                Text(
                                                    text = tot.cells.getOrNull(cIdx).orEmpty(),
                                                    style = if (col.align == ReportColumnAlign.END) {
                                                        VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium)
                                                    } else MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = if (col.align == ReportColumnAlign.END) TextAlign.End else TextAlign.Start,
                                                    modifier = Modifier.weight(col.weight),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Formula & Integrity Card
                    item {
                        ReportMethodologyCard(report = report)
                    }

                    item { Spacer(modifier = Modifier.height(20.dp)) }
                }

                if (showFilterSheet) {
                    ReportFilterBottomSheet(
                        currentFilters = filterState,
                        options = filterOptions,
                        onDismiss = { showFilterSheet = false },
                        onApply = { updated ->
                            productId = updated.productId
                            category = updated.category
                            customerId = updated.customerId
                            supplierId = updated.supplierId
                            branchId = updated.branchId
                        }
                    )
                }
            }
        }
    }

    if (showCustomPicker) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showCustomPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = pickerState.selectedStartDateMillis
                        val e = pickerState.selectedEndDateMillis ?: s
                        if (s != null && e != null) {
                            customStartMillis = s
                            customEndMillis = e
                            selectedPresetName = ReportDatePreset.CUSTOM.name
                            onSelectCustomDateRange(s, e)
                        }
                        showCustomPicker = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomPicker = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.height(420.dp))
        }
    }
}
