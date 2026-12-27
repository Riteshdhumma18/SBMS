package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Payments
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
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.OutlinedButton
import com.example.core.ui.UiState
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.ExpenseDonutChart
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpensesScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    onAddExpenseClick: () -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier,
    onAddCategoryClick: () -> Unit = {},
    onOpenAccounting: () -> Unit = {},
    onExpenseClick: (Expense) -> Unit = {}
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showReversed by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading expenses...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) { VyaparErrorState(message = dashboardState.message) }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(Icons.Outlined.Payments, dashboardState.title, dashboardState.message)
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val canAdd = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_EXPENSES)
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                val postedCount = remember(data.snapshot.expenses) { data.snapshot.expenses.count { !it.isReversed } }
                val reversedCount = remember(data.snapshot.expenses) { data.snapshot.expenses.count { it.isReversed } }
                val q = searchQuery.trim().lowercase()
                val filteredExpenses = remember(data.snapshot.expenses, selectedCategoryKey, showReversed, q) {
                    data.snapshot.expenses
                        .filter { showReversed || !it.isReversed }
                        .filter { exp ->
                            val key = selectedCategoryKey ?: return@filter true
                            if (key.startsWith("CUSTOM:")) {
                                exp.parsedCategory == ExpenseCategory.CUSTOM &&
                                    exp.customCategoryName.equals(key.removePrefix("CUSTOM:"), ignoreCase = true)
                            } else {
                                exp.category == key
                            }
                        }
                        .filter { exp ->
                            q.isEmpty() ||
                                exp.title.lowercase().contains(q) ||
                                exp.vendorName.orEmpty().lowercase().contains(q) ||
                                exp.displayCategoryLabel.lowercase().contains(q) ||
                                exp.vendorInvoiceNumber.orEmpty().lowercase().contains(q)
                        }
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize()
                        .testTag("expenses_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Operating Expenses (Net of GST)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = FinancialCalculator.formatInrPaise(data.summary.totalExpensesPaise),
                                            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleLarge),
                                            color = semantic.warning
                                        )
                                        Text(
                                            text = "Separate GST ITC: ${FinancialCalculator.formatInrCompact(data.summary.expenseItcPaise)}  •  $postedCount posted  •  $reversedCount reversed",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.profit
                                        )
                                    }
                                    if (canAdd && data.activeBusiness != null) {
                                        Button(
                                            onClick = onAddExpenseClick,
                                            modifier = Modifier.testTag("expenses_add_btn")
                                        ) {
                                            Icon(Icons.Outlined.Add, contentDescription = "Add expense", modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.size(4.dp))
                                            Text("Add")
                                        }
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = onOpenAccounting,
                                        modifier = Modifier.testTag("expenses_open_accounting_btn")
                                    ) {
                                        Icon(Icons.Outlined.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("Open Accounting")
                                    }
                                    if (canAdd && data.activeBusiness != null) {
                                        OutlinedButton(
                                            onClick = onAddCategoryClick,
                                            modifier = Modifier.testTag("expenses_add_category_btn")
                                        ) {
                                            Icon(Icons.Outlined.Category, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.size(6.dp))
                                            Text("Add Category")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        ExpenseDonutChart(
                            slices = data.analytics.expenseBreakdown
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search expenses, vendors, bill #...") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                    }
                                }
                            } else null,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("expenses_search_input")
                        )
                    }

                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedCategoryKey == null,
                                    onClick = { selectedCategoryKey = null },
                                    label = { Text("All") }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = showReversed,
                                    onClick = { showReversed = !showReversed },
                                    label = { Text("Show Reversed ($reversedCount)") }
                                )
                            }
                            items(ExpenseCategory.primarySelectable) { cat ->
                                FilterChip(
                                    selected = selectedCategoryKey == cat.name,
                                    onClick = {
                                        selectedCategoryKey = if (selectedCategoryKey == cat.name) null else cat.name
                                    },
                                    label = { Text(cat.label) }
                                )
                            }
                            items(data.snapshot.customExpenseCategories, key = { "cc_${it.id}_${it.name}" }) { custom ->
                                val key = "CUSTOM:${custom.name}"
                                FilterChip(
                                    selected = selectedCategoryKey == key,
                                    onClick = {
                                        selectedCategoryKey = if (selectedCategoryKey == key) null else key
                                    },
                                    label = { Text(custom.name) }
                                )
                            }
                        }
                    }

                    if (filteredExpenses.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.Payments,
                                title = "No matching operating expenses",
                                message = "Log rent, electricity, salaries, freight, packaging, or scan a receipt with AI OCR.",
                                actionLabel = if (canAdd && data.activeBusiness != null) "Add Expense" else null,
                                onAction = if (canAdd && data.activeBusiness != null) onAddExpenseClick else null
                            )
                        }
                    } else {
                        items(filteredExpenses, key = { it.id.ifBlank { "${it.title}_${it.effectiveDateMillis}" } }) { exp ->
                            VyaparCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onExpenseClick(exp) }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(exp.title, style = MaterialTheme.typography.titleSmall)
                                            if (exp.isReversed) {
                                                StatusPill(
                                                    text = "REVERSED",
                                                    containerColor = semantic.lossContainer,
                                                    contentColor = semantic.loss
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${exp.displayCategoryLabel} • ${exp.parsedPaymentMode.label} • ${dateFmt.format(Date(exp.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (!exp.vendorName.isNullOrBlank()) {
                                            Text(
                                                text = buildString {
                                                    append("Vendor: ${exp.vendorName}")
                                                    if (!exp.vendorInvoiceNumber.isNullOrBlank()) append(" • #${exp.vendorInvoiceNumber}")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (exp.receiptExtractedByOcr || !exp.receiptImageBase64.isNullOrBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (!exp.receiptImageBase64.isNullOrBlank()) {
                                                    Icon(
                                                        Icons.Outlined.ReceiptLong,
                                                        contentDescription = "Receipt attached",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                if (exp.receiptExtractedByOcr) {
                                                    Icon(
                                                        Icons.Outlined.AutoAwesome,
                                                        contentDescription = "AI OCR verified",
                                                        tint = MaterialTheme.colorScheme.secondary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Text(
                                                        text = "OCR Verified",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.secondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = FinancialCalculator.formatInrPaise(exp.amountPaise),
                                            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                            color = if (exp.isReversed) MaterialTheme.colorScheme.onSurfaceVariant else semantic.warning
                                        )
                                        if (exp.gstInputCreditPaise > 0L) {
                                            Text(
                                                text = "ITC ${FinancialCalculator.formatInrCompact(exp.gstInputCreditPaise)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.profit
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
fun PartiesScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    onAddPartyClick: (PartyType) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier,
    onPartyClick: (Party) -> Unit = {},
    onEditPartyClick: (Party) -> Unit = {},
    onToggleArchiveParty: (Party) -> Unit = {}
) {
    var selectedType by rememberSaveable { mutableStateOf<PartyType?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading customers & suppliers...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) { VyaparErrorState(message = dashboardState.message) }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(Icons.Outlined.Groups, dashboardState.title, dashboardState.message)
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val canManage = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_CUSTOMERS) ||
                    RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_SUPPLIERS)

                val query = searchQuery.trim().lowercase()
                val filtered = remember(data.snapshot.parties, selectedType, showArchived, query) {
                    data.snapshot.parties
                        .filter { showArchived || !it.archived }
                        .filter { p ->
                            val t = selectedType ?: return@filter true
                            p.parsedPartyType == t || p.parsedPartyType == PartyType.BOTH
                        }
                        .filter { p ->
                            query.isEmpty() ||
                                p.name.lowercase().contains(query) ||
                                p.contactPerson.orEmpty().lowercase().contains(query) ||
                                p.phone.orEmpty().lowercase().contains(query) ||
                                p.gstin.orEmpty().lowercase().contains(query)
                        }
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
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
                                    Text("Customers & Suppliers", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${data.summary.customersCount} Customers • ${data.summary.suppliersCount} Suppliers",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canManage && data.activeBusiness != null) {
                                    Button(
                                        onClick = { onAddPartyClick(selectedType ?: PartyType.CUSTOMER) },
                                        modifier = Modifier.testTag("parties_add_btn")
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Add party", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Add Party")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search name, contact person, phone, or GSTIN") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search") },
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
                                .testTag("parties_search_input")
                        )
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedType == null,
                                onClick = { selectedType = null },
                                label = { Text("All") }
                            )
                            FilterChip(
                                selected = selectedType == PartyType.CUSTOMER,
                                onClick = { selectedType = PartyType.CUSTOMER },
                                label = { Text("Customers") }
                            )
                            FilterChip(
                                selected = selectedType == PartyType.SUPPLIER,
                                onClick = { selectedType = PartyType.SUPPLIER },
                                label = { Text("Suppliers") }
                            )
                            FilterChip(
                                selected = showArchived,
                                onClick = { showArchived = !showArchived },
                                label = { Text("Archived") },
                                modifier = Modifier.testTag("parties_show_archived_chip")
                            )
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.Groups,
                                title = "No matching parties",
                                message = "Add B2B/B2C customers and wholesale suppliers with GSTIN, contact person, and payment terms.",
                                actionLabel = if (canManage && data.activeBusiness != null) "Add Supplier" else null,
                                onAction = if (canManage && data.activeBusiness != null) {
                                    { onAddPartyClick(PartyType.SUPPLIER) }
                                } else null
                            )
                        }
                    } else {
                        items(filtered, key = { it.id.ifBlank { it.name } }) { party ->
                            VyaparCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("party_card_${party.id.ifBlank { party.name }}"),
                                onClick = { onPartyClick(party) }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(party.name, style = MaterialTheme.typography.titleSmall)
                                        val crmTag = listOfNotNull(
                                            party.customerCategory?.takeIf { it.isNotBlank() },
                                            party.customerGroup?.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (crmTag.isNotEmpty() && party.isCustomerAccount) {
                                            Text(
                                                text = crmTag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (!party.contactPerson.isNullOrBlank()) {
                                            Text(
                                                text = "Contact: ${party.contactPerson}" +
                                                    (party.paymentTerms?.let { " • $it" }.orEmpty()),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "${party.stateName} (${party.stateCode})${party.phone?.let { " • $it" }.orEmpty()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (!party.gstin.isNullOrBlank()) {
                                            Text(
                                                text = "GSTIN: ${party.gstin}",
                                                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (party.currentBalancePaise > 0L) {
                                            Text(
                                                text = (if (party.isSupplierAccount) "Payable: " else "Receivable: ") +
                                                    FinancialCalculator.formatInrPaise(party.currentBalancePaise),
                                                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                                                color = semantic.warning
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        StatusPill(
                                            text = if (party.archived) "ARCHIVED" else party.parsedPartyType.label.uppercase(),
                                            containerColor = if (party.archived) semantic.warningContainer else MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = if (party.archived) semantic.warning else MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        if (canManage && data.activeBusiness != null) {
                                            Row {
                                                IconButton(
                                                    onClick = { onEditPartyClick(party) },
                                                    modifier = Modifier.testTag("party_edit_${party.id}")
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Edit,
                                                        contentDescription = "Edit ${party.name}",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onToggleArchiveParty(party) },
                                                    modifier = Modifier.testTag("party_archive_${party.id}")
                                                ) {
                                                    Icon(
                                                        if (party.archived) Icons.Outlined.Restore else Icons.Outlined.Archive,
                                                        contentDescription = if (party.archived) "Restore ${party.name}" else "Archive ${party.name}",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}
