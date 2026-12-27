package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.accounting.AccountingBasis
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.accounting.GeneratedFinancialReport
import com.example.domain.accounting.MetricTone
import com.example.domain.accounting.ProfitAndLossStatement
import com.example.domain.accounting.ReportFilterOptions
import com.example.domain.accounting.ReportFilterState
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle

/**
 * Full 6-dimension filter bottom sheet: Date range (on main bar), Product, Category, Customer, Supplier, Branch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportFilterBottomSheet(
    currentFilters: ReportFilterState,
    options: ReportFilterOptions,
    onDismiss: () -> Unit,
    onApply: (ReportFilterState) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var productId by remember(currentFilters) { mutableStateOf(currentFilters.productId) }
    var category by remember(currentFilters) { mutableStateOf(currentFilters.category) }
    var customerId by remember(currentFilters) { mutableStateOf(currentFilters.customerId) }
    var supplierId by remember(currentFilters) { mutableStateOf(currentFilters.supplierId) }
    var branchId by remember(currentFilters) { mutableStateOf(currentFilters.branchId) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.FilterList, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Filter Reports", style = MaterialTheme.typography.titleLarge)
                }
                TextButton(
                    onClick = {
                        productId = null
                        category = null
                        customerId = null
                        supplierId = null
                        branchId = null
                    },
                    modifier = Modifier.testTag("report_filters_clear_btn")
                ) { Text("Clear All") }
            }

            FilterDropdownField(
                label = "Product",
                selectedLabel = options.products.firstOrNull { it.first == productId }?.second ?: "All Products",
                items = listOf(null to "All Products") + options.products,
                onSelect = { productId = it }
            )

            FilterDropdownField(
                label = "Category",
                selectedLabel = category ?: "All Categories",
                items = listOf(null to "All Categories") + options.categories.map { it to it },
                onSelect = { category = it }
            )

            FilterDropdownField(
                label = "Customer",
                selectedLabel = options.customers.firstOrNull { it.first == customerId }?.second ?: "All Customers",
                items = listOf(null to "All Customers") + options.customers,
                onSelect = { customerId = it }
            )

            FilterDropdownField(
                label = "Supplier",
                selectedLabel = options.suppliers.firstOrNull { it.first == supplierId }?.second ?: "All Suppliers",
                items = listOf(null to "All Suppliers") + options.suppliers,
                onSelect = { supplierId = it }
            )

            FilterDropdownField(
                label = "Branch",
                selectedLabel = options.branches.firstOrNull { it.id == branchId }?.name ?: "All Branches",
                items = listOf(null to "All Branches") + options.branches.map { it.id to it.name },
                onSelect = { branchId = it }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        onApply(
                            currentFilters.copy(
                                productId = productId,
                                category = category,
                                customerId = customerId,
                                supplierId = supplierId,
                                branchId = branchId
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("report_filters_apply_btn")
                ) { Text("Apply Filters") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterDropdownField(
    label: String,
    selectedLabel: String,
    items: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            items.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportExportActionsBar(
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onSaveCsv: () -> Unit,
    onShareCsv: () -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onSavePdf,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("report_export_pdf_btn")
        ) {
            Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Export PDF", modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("PDF")
        }
        OutlinedButton(
            onClick = onSaveCsv,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("report_export_csv_btn")
        ) {
            Icon(Icons.Outlined.TableChart, contentDescription = "Export CSV", modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("CSV")
        }
        OutlinedButton(
            onClick = onSharePdf,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("report_share_pdf_btn")
        ) {
            Icon(Icons.Outlined.Share, contentDescription = "Share PDF", modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share PDF")
        }
        OutlinedButton(
            onClick = onShareCsv,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("report_share_csv_btn")
        ) {
            Icon(Icons.Outlined.Description, contentDescription = "Share CSV", modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share CSV")
        }
    }
}

@Composable
fun PnlBreakdownDetailCard(
    pnl: ProfitAndLossStatement,
    otherBasisPnl: ProfitAndLossStatement?,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    VyaparCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Profit & Loss Statement", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${pnl.basis.label} • ${pnl.periodLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusPill(
                text = pnl.basis.shortLabel.uppercase(),
                containerColor = if (pnl.basis == AccountingBasis.ACCRUAL) {
                    MaterialTheme.colorScheme.primaryContainer
                } else semantic.profitContainer,
                contentColor = if (pnl.basis == AccountingBasis.ACCRUAL) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else semantic.profit
            )
        }

        Spacer(Modifier.height(10.dp))

        PnlLineRow("Gross Revenue (excl. GST)", FinancialCalculator.formatInrPaise(pnl.grossRevenuePaise), MetricTone.PRIMARY)
        PnlLineRow("Less: Sales Returns / Credit Notes", "(${FinancialCalculator.formatInrPaise(pnl.salesReturnsPaise)})", MetricTone.WARNING)
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        PnlLineRow("Net Revenue", FinancialCalculator.formatInrPaise(pnl.netRevenuePaise), MetricTone.PRIMARY, bold = true)
        PnlLineRow("Less: Cost of Goods Sold (COGS)", "(${FinancialCalculator.formatInrPaise(pnl.costOfGoodsSoldPaise)})", MetricTone.NEUTRAL)
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        PnlLineRow(
            "Gross Profit (${String.format(java.util.Locale.US, "%.1f%%", pnl.grossMarginPercent)})",
            FinancialCalculator.formatInrPaise(pnl.grossProfitPaise),
            if (pnl.grossProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS,
            bold = true
        )
        PnlLineRow("Less: Operating Expenses (excl. ITC)", "(${FinancialCalculator.formatInrPaise(pnl.operatingExpensesPaise)})", MetricTone.WARNING)
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        PnlLineRow(
            "Operating Profit (${String.format(java.util.Locale.US, "%.1f%%", pnl.operatingMarginPercent)})",
            FinancialCalculator.formatInrPaise(pnl.operatingProfitPaise),
            if (pnl.operatingProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS,
            bold = true
        )
        PnlLineRow("Add: Other Income", FinancialCalculator.formatInrPaise(pnl.otherIncomePaise), MetricTone.PROFIT)
        PnlLineRow("Less: Other Expenses", "(${FinancialCalculator.formatInrPaise(pnl.otherExpensesPaise)})", MetricTone.WARNING)
        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        PnlLineRow(
            "Net Profit / (Loss) (${String.format(java.util.Locale.US, "%.1f%%", pnl.netMarginPercent)})",
            FinancialCalculator.formatInrPaise(pnl.netProfitPaise),
            if (pnl.netProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS,
            bold = true
        )

        if (otherBasisPnl != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${otherBasisPnl.basis.label} Net Profit (comparison)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = FinancialCalculator.formatInrPaise(otherBasisPnl.netProfitPaise),
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge),
                        color = if (otherBasisPnl.netProfitPaise >= 0L) semantic.profit else semantic.loss
                    )
                }
            }
        }
    }
}

@Composable
private fun PnlLineRow(
    label: String,
    amount: String,
    tone: MetricTone,
    bold: Boolean = false
) {
    val semantic = LocalVyaparColors.current
    val color = when (tone) {
        MetricTone.PROFIT -> semantic.profit
        MetricTone.WARNING -> semantic.warning
        MetricTone.LOSS -> semantic.loss
        MetricTone.PRIMARY -> MaterialTheme.colorScheme.primary
        MetricTone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = amount,
            style = VyaparMonoStyle.merge(if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium),
            color = color
        )
    }
}

@Composable
fun ReportMethodologyCard(
    report: GeneratedFinancialReport,
    modifier: Modifier = Modifier
) {
    if (report.formulaNotes.isEmpty() && report.doubleCountGuardNote.isBlank()) return
    VyaparCard(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text("Formulas, Accounting Basis & Integrity", style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(8.dp))
        report.formulaNotes.forEach { note ->
            Column(modifier = Modifier.padding(vertical = 3.dp)) {
                Text(
                    text = "${note.title} = ${note.formula}",
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = note.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (report.doubleCountGuardNote.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = report.doubleCountGuardNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
