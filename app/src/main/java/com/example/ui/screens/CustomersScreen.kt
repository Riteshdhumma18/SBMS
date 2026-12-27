package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.data.model.Party
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.crm.CustomerCrmEngine
import com.example.domain.crm.CustomerProfileMetrics
import com.example.domain.crm.CustomerSegment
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

@Composable
fun CustomersScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    initialSegment: String = "ALL",
    onAddCustomerClick: () -> Unit,
    onCustomerClick: (String) -> Unit,
    onEditCustomerClick: (Party) -> Unit,
    onToggleArchiveCustomer: (Party) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSegment by rememberSaveable(initialSegment) { mutableStateOf(initialSegment) }
    var selectedGroup by rememberSaveable { mutableStateOf("ALL") }
    var selectedCategory by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading customer CRM...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(Icons.Outlined.Groups, dashboardState.title, dashboardState.message)
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val businessId = data.activeBusiness?.id.orEmpty()
                val canManage = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_CUSTOMERS)
                val semantic = LocalVyaparColors.current
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                val allMetrics = remember(
                    businessId,
                    data.snapshot.parties,
                    data.snapshot.invoices,
                    data.snapshot.paymentTransactions,
                    data.snapshot.invoiceAuditLogs,
                    data.snapshot.customerNotes
                ) {
                    if (businessId.isBlank()) {
                        emptyList()
                    } else {
                        CustomerCrmEngine.computeAllCustomerMetrics(
                            businessId = businessId,
                            parties = data.snapshot.parties,
                            invoices = data.snapshot.invoices,
                            paymentTransactions = data.snapshot.paymentTransactions,
                            auditLogs = data.snapshot.invoiceAuditLogs,
                            customerNotes = data.snapshot.customerNotes,
                            includeArchived = true
                        )
                    }
                }

                val summary = remember(businessId, allMetrics) {
                    CustomerCrmEngine.computeCrmSummary(businessId, allMetrics)
                }

                val parsedSeg = remember(selectedSegment) {
                    CustomerSegment.entries.firstOrNull { it.name == selectedSegment }
                }
                val query = searchQuery.trim().lowercase(Locale.ROOT)
                val filtered = remember(allMetrics, parsedSeg, selectedGroup, selectedCategory, showArchived, query) {
                    allMetrics
                        .filter { showArchived || !it.customer.archived }
                        .filter { parsedSeg == null || parsedSeg in it.segments }
                        .filter { selectedGroup == "ALL" || it.customer.customerGroup.equals(selectedGroup, ignoreCase = true) }
                        .filter { selectedCategory == "ALL" || it.customer.customerCategory.equals(selectedCategory, ignoreCase = true) }
                        .filter { m ->
                            val c = m.customer
                            query.isEmpty() ||
                                c.name.lowercase(Locale.ROOT).contains(query) ||
                                c.phone.orEmpty().lowercase(Locale.ROOT).contains(query) ||
                                c.email.orEmpty().lowercase(Locale.ROOT).contains(query) ||
                                c.gstin.orEmpty().lowercase(Locale.ROOT).contains(query) ||
                                c.customerGroup.orEmpty().lowercase(Locale.ROOT).contains(query) ||
                                c.customerCategory.orEmpty().lowercase(Locale.ROOT).contains(query)
                        }
                }

                val usedGroups = remember(allMetrics) {
                    allMetrics
                        .mapNotNull { it.customer.customerGroup?.trim()?.takeIf { g -> g.isNotEmpty() } }
                        .distinct()
                        .sorted()
                }
                val usedCategories = remember(allMetrics) {
                    allMetrics
                        .mapNotNull { it.customer.customerCategory?.trim()?.takeIf { c -> c.isNotEmpty() } }
                        .distinct()
                        .sorted()
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize()
                        .testTag("customers_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Customers & CRM", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${summary.totalCustomers} Active • ${summary.archivedCustomers} Archived",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canManage && data.activeBusiness != null) {
                                    Button(
                                        onClick = onAddCustomerClick,
                                        modifier = Modifier.testTag("customers_add_btn")
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Add customer", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Add Customer")
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CrmKpiTile(
                                    label = "Receivables",
                                    value = FinancialCalculator.formatInrCompact(summary.totalOutstandingPaise),
                                    valueColor = if (summary.totalOutstandingPaise > 0L) semantic.warning else semantic.profit,
                                    modifier = Modifier.weight(1f)
                                )
                                CrmKpiTile(
                                    label = "High-Value",
                                    value = "${summary.segmentCounts[CustomerSegment.HIGH_VALUE] ?: 0}",
                                    valueColor = semantic.profit,
                                    modifier = Modifier.weight(1f)
                                )
                                CrmKpiTile(
                                    label = "Inactive",
                                    value = "${summary.segmentCounts[CustomerSegment.INACTIVE] ?: 0}",
                                    valueColor = if ((summary.segmentCounts[CustomerSegment.INACTIVE] ?: 0) > 0) {
                                        semantic.loss
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search name, mobile, email, GSTIN, group") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search customers") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customers_search_input")
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = parsedSeg == null,
                                onClick = { selectedSegment = "ALL" },
                                label = { Text("All (${summary.totalCustomers})") },
                                modifier = Modifier.testTag("customers_seg_all")
                            )
                            CustomerSegment.entries.forEach { seg ->
                                val count = summary.segmentCounts[seg] ?: 0
                                FilterChip(
                                    selected = parsedSeg == seg,
                                    onClick = { selectedSegment = seg.name },
                                    label = { Text("${seg.shortLabel} ($count)") },
                                    modifier = Modifier.testTag("customers_seg_${seg.name.lowercase(Locale.ROOT)}")
                                )
                            }
                            FilterChip(
                                selected = showArchived,
                                onClick = { showArchived = !showArchived },
                                label = { Text("Archived") },
                                modifier = Modifier.testTag("customers_show_archived_chip")
                            )
                        }
                    }

                    if (usedGroups.isNotEmpty() || usedCategories.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = selectedGroup == "ALL" && selectedCategory == "ALL",
                                    onClick = {
                                        selectedGroup = "ALL"
                                        selectedCategory = "ALL"
                                    },
                                    label = { Text("All Groups") }
                                )
                                usedCategories.forEach { cat ->
                                    FilterChip(
                                        selected = selectedCategory == cat,
                                        onClick = {
                                            selectedCategory = if (selectedCategory == cat) "ALL" else cat
                                        },
                                        label = { Text(cat) }
                                    )
                                }
                                usedGroups.forEach { grp ->
                                    FilterChip(
                                        selected = selectedGroup == grp,
                                        onClick = {
                                            selectedGroup = if (selectedGroup == grp) "ALL" else grp
                                        },
                                        label = { Text(grp) }
                                    )
                                }
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.Groups,
                                title = "No matching customers",
                                message = "Add customers with category, group, GSTIN, and notes to track lifetime value, frequency, and receivables.",
                                actionLabel = if (canManage && data.activeBusiness != null) "Add Customer" else null,
                                onAction = if (canManage && data.activeBusiness != null) onAddCustomerClick else null
                            )
                        }
                    } else {
                        items(filtered, key = { it.customer.id.ifBlank { it.customer.name } }) { metric ->
                            CustomerSummaryCard(
                                metric = metric,
                                canManage = canManage && data.activeBusiness != null,
                                dateFmt = dateFmt,
                                onClick = { onCustomerClick(metric.customer.id) },
                                onEdit = { onEditCustomerClick(metric.customer) },
                                onArchiveToggle = { onToggleArchiveCustomer(metric.customer) }
                            )
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun CrmKpiTile(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun CustomerSummaryCard(
    metric: CustomerProfileMetrics,
    canManage: Boolean,
    dateFmt: SimpleDateFormat,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onArchiveToggle: () -> Unit
) {
    val c = metric.customer
    val semantic = LocalVyaparColors.current

    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_card_${c.id.ifBlank { c.name }}"),
        onClick = onClick
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val meta = listOfNotNull(
                        c.customerCategory?.takeIf { it.isNotBlank() },
                        c.customerGroup?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val contact = listOfNotNull(
                        c.phone?.takeIf { it.isNotBlank() },
                        c.gstin?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (contact.isNotEmpty()) {
                        Text(
                            text = contact,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (canManage) {
                    Row {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.testTag("customer_edit_${c.id}")
                        ) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = "Edit ${c.name}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onArchiveToggle,
                            modifier = Modifier.testTag("customer_archive_${c.id}")
                        ) {
                            Icon(
                                if (c.archived) Icons.Outlined.Restore else Icons.Outlined.Archive,
                                contentDescription = if (c.archived) "Restore ${c.name}" else "Archive ${c.name}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Segment badges
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (c.archived) {
                    StatusPill(
                        text = "ARCHIVED",
                        containerColor = semantic.warningContainer,
                        contentColor = semantic.warning
                    )
                }
                metric.segments.forEach { seg ->
                    val (bg, fg) = segmentColors(seg)
                    StatusPill(text = seg.shortLabel.uppercase(), containerColor = bg, contentColor = fg)
                }
            }

            // Metrics strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Purchases", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = FinancialCalculator.formatInrCompact(metric.netPurchasesPaise),
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium),
                        fontWeight = FontWeight.Medium
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Frequency", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = metric.purchaseFrequencyLabel,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (metric.effectiveOutstandingPaise > 0L) "Due" else "Last Order",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (metric.effectiveOutstandingPaise > 0L) {
                            FinancialCalculator.formatInrCompact(metric.effectiveOutstandingPaise)
                        } else {
                            metric.lastPurchaseDateMillis?.let { dateFmt.format(Date(it)) } ?: "—"
                        },
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium),
                        color = if (metric.effectiveOutstandingPaise > 0L) semantic.warning else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun segmentColors(segment: CustomerSegment): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val semantic = LocalVyaparColors.current
    return when (segment) {
        CustomerSegment.HIGH_VALUE -> semantic.profitContainer to semantic.profit
        CustomerSegment.OUTSTANDING -> semantic.warningContainer to semantic.warning
        CustomerSegment.INACTIVE -> semantic.lossContainer to semantic.loss
        CustomerSegment.NEW -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        CustomerSegment.REGULAR -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }
}
