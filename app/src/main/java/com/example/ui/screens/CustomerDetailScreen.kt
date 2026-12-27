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
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.data.model.CustomerNote
import com.example.data.model.Invoice
import com.example.data.model.Party
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.crm.CustomerCrmEngine
import com.example.domain.crm.CustomerTxKind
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
fun CustomerDetailScreen(
    customerId: String,
    dashboardState: UiState<WorkspaceDashboardData>,
    onEditCustomer: (Party) -> Unit,
    onAddNote: (Party) -> Unit,
    onDeleteNote: (CustomerNote) -> Unit,
    onCollectPayment: (Party, List<Invoice>) -> Unit,
    onNewBill: () -> Unit,
    onToggleArchive: (Party) -> Unit,
    onOpenInvoice: (Invoice) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading customer profile...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(Icons.Outlined.Person, dashboardState.title, dashboardState.message)
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val businessId = data.activeBusiness?.id.orEmpty()
                val customer = data.snapshot.parties.firstOrNull { it.id == customerId }
                if (customer == null || businessId.isBlank()) {
                    Box(Modifier.padding(16.dp)) {
                        VyaparEmptyState(
                            icon = Icons.Outlined.Person,
                            title = "Customer not found",
                            message = "This customer may belong to another business or has been removed."
                        )
                    }
                    return@Box
                }

                val metrics = remember(
                    businessId,
                    customer,
                    data.snapshot.invoices,
                    data.snapshot.paymentTransactions,
                    data.snapshot.invoiceAuditLogs,
                    data.snapshot.customerNotes
                ) {
                    CustomerCrmEngine.computeCustomerMetrics(
                        businessId = businessId,
                        customer = customer,
                        invoices = data.snapshot.invoices,
                        paymentTransactions = data.snapshot.paymentTransactions,
                        auditLogs = data.snapshot.invoiceAuditLogs,
                        customerNotes = data.snapshot.customerNotes
                    )
                }

                val semantic = LocalVyaparColors.current
                val canManage = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_CUSTOMERS)
                val canBill = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.CREATE_SALES_INVOICE)
                val canDeleteAnyNote = data.activeRole.name in setOf("OWNER", "ADMIN", "MANAGER")
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize()
                        .testTag("customer_detail_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    // Profile Card
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(customer.name, style = MaterialTheme.typography.titleLarge)
                                        val catGroup = listOfNotNull(
                                            customer.customerCategory?.takeIf { it.isNotBlank() },
                                            customer.customerGroup?.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (catGroup.isNotEmpty()) {
                                            Text(
                                                text = catGroup,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (customer.archived) {
                                        StatusPill(
                                            text = "ARCHIVED",
                                            containerColor = semantic.warningContainer,
                                            contentColor = semantic.warning
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    metrics.segments.forEach { seg ->
                                        val (bg, fg) = segmentColors(seg)
                                        StatusPill(
                                            text = seg.shortLabel.uppercase(),
                                            containerColor = bg,
                                            contentColor = fg
                                        )
                                    }
                                }

                                HorizontalDivider()

                                ProfileDetailLine("Contact Person", customer.contactPerson)
                                ProfileDetailLine("Mobile", customer.phone)
                                ProfileDetailLine("Email", customer.email)
                                ProfileDetailLine("Address", customer.billingAddress)
                                ProfileDetailLine("State", "${customer.stateName} (${customer.stateCode})")
                                ProfileDetailLine("GSTIN", customer.gstin)
                                ProfileDetailLine("Payment Terms", customer.paymentTerms)
                                val regMillis = customer.effectiveRegistrationDateMillis
                                if (regMillis > 0L) {
                                    ProfileDetailLine("Registered On", dateFmt.format(Date(regMillis)))
                                }
                                if (customer.creditLimitPaise > 0L) {
                                    ProfileDetailLine(
                                        "Credit Limit",
                                        FinancialCalculator.formatInrPaise(customer.creditLimitPaise)
                                    )
                                }
                                if (!customer.notes.isNullOrBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Pinned Note: ${customer.notes}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // Actions Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (canBill && metrics.openInvoices.isNotEmpty() && !data.isDemoMode) {
                                        Button(
                                            onClick = { onCollectPayment(customer, metrics.openInvoices) },
                                            modifier = Modifier.testTag("customer_collect_payment_btn")
                                        ) {
                                            Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.size(6.dp))
                                            Text("Collect Payment")
                                        }
                                    }
                                    if (canManage) {
                                        OutlinedButton(
                                            onClick = { onAddNote(customer) },
                                            modifier = Modifier.testTag("customer_add_note_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.size(6.dp))
                                            Text("Add Note")
                                        }
                                        OutlinedButton(
                                            onClick = { onEditCustomer(customer) },
                                            modifier = Modifier.testTag("customer_detail_edit_btn")
                                        ) {
                                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.size(6.dp))
                                            Text("Edit")
                                        }
                                    }
                                    if (canBill) {
                                        OutlinedButton(
                                            onClick = onNewBill,
                                            modifier = Modifier.testTag("customer_new_bill_btn")
                                        ) {
                                            Icon(Icons.Outlined.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.size(6.dp))
                                            Text("New Bill")
                                        }
                                    }
                                    if (canManage) {
                                        OutlinedButton(
                                            onClick = { onToggleArchive(customer) },
                                            modifier = Modifier.testTag("customer_detail_archive_btn")
                                        ) {
                                            Icon(
                                                if (customer.archived) Icons.Outlined.Restore else Icons.Outlined.Archive,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.size(6.dp))
                                            Text(if (customer.archived) "Restore" else "Archive")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // History KPIs
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Purchase History & Metrics", style = MaterialTheme.typography.titleMedium)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    DetailKpi(
                                        label = "Total Purchases",
                                        value = FinancialCalculator.formatInrPaise(metrics.netPurchasesPaise),
                                        valueColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DetailKpi(
                                        label = "Total Payments",
                                        value = FinancialCalculator.formatInrPaise(metrics.totalPaymentsPaise),
                                        valueColor = semantic.profit,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    DetailKpi(
                                        label = "Outstanding Due",
                                        value = FinancialCalculator.formatInrPaise(metrics.effectiveOutstandingPaise),
                                        valueColor = if (metrics.effectiveOutstandingPaise > 0L) semantic.warning else semantic.profit,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DetailKpi(
                                        label = "Avg Order Value",
                                        value = FinancialCalculator.formatInrPaise(metrics.averageOrderValuePaise),
                                        valueColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    DetailKpi(
                                        label = "Last Purchase",
                                        value = metrics.lastPurchaseDateMillis?.let { dateFmt.format(Date(it)) } ?: "Never",
                                        valueColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DetailKpi(
                                        label = "Purchase Frequency",
                                        value = "${metrics.purchaseFrequencyLabel} (${metrics.finalizedOrdersCount})",
                                        valueColor = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Frequently Purchased Products
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Frequently Purchased Products", style = MaterialTheme.typography.titleMedium)
                                if (metrics.frequentProducts.isEmpty()) {
                                    Text(
                                        text = "No finalized product purchases yet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    metrics.frequentProducts.take(6).forEachIndexed { idx, item ->
                                        if (idx > 0) HorizontalDivider()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.productName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                val qtyStr = (item.totalQuantityMillis / 1000.0).let { q ->
                                                    if (q % 1.0 == 0.0) q.toLong().toString() else String.format(Locale.US, "%.2f", q)
                                                }
                                                Text(
                                                    text = "${item.orderCount} order(s) • $qtyStr ${item.unit}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = FinancialCalculator.formatInrCompact(item.totalSpendPaise),
                                                style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Customer Notes Log
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Customer Notes (${metrics.notes.size})", style = MaterialTheme.typography.titleMedium)
                                    if (canManage) {
                                        OutlinedButton(
                                            onClick = { onAddNote(customer) },
                                            modifier = Modifier.testTag("notes_section_add_btn")
                                        ) {
                                            Text("Add")
                                        }
                                    }
                                }
                                if (metrics.notes.isEmpty()) {
                                    Text(
                                        text = "No interaction notes yet. Log calls, follow-ups, or preferences.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    metrics.notes.forEachIndexed { idx, note ->
                                        if (idx > 0) HorizontalDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("customer_note_${note.id}"),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    StatusPill(
                                                        text = note.parsedNoteType.label.uppercase(),
                                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                    Text(
                                                        text = "${note.actorName.ifBlank { "Member" }} • ${
                                                            dateFmt.format(Date(note.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))
                                                        }",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(note.content, style = MaterialTheme.typography.bodyMedium)
                                            }
                                            if (canManage && !data.isDemoMode && canDeleteAnyNote) {
                                                IconButton(
                                                    onClick = { onDeleteNote(note) },
                                                    modifier = Modifier.testTag("delete_note_${note.id}")
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.DeleteOutline,
                                                        contentDescription = "Delete note",
                                                        tint = semantic.loss,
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

                    // Transaction History
                    item {
                        Text(
                            text = "Transaction History (${metrics.transactions.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    if (metrics.transactions.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                title = "No transactions yet",
                                message = "Create a GST bill or record a payment to build this customer's history."
                            )
                        }
                    } else {
                        items(metrics.transactions, key = { it.id }) { tx ->
                            val (amtColor, prefix) = when (tx.kind) {
                                CustomerTxKind.SALE_INVOICE -> MaterialTheme.colorScheme.onSurface to ""
                                CustomerTxKind.PAYMENT -> semantic.profit to "+"
                                CustomerTxKind.CREDIT_NOTE -> semantic.loss to "-"
                                CustomerTxKind.DRAFT_QUOTE -> MaterialTheme.colorScheme.onSurfaceVariant to ""
                                CustomerTxKind.AUDIT -> MaterialTheme.colorScheme.onSurfaceVariant to ""
                            }
                            VyaparCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("customer_tx_${tx.id}"),
                                onClick = tx.invoiceRef?.let { inv -> { onOpenInvoice(inv) } }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tx.title, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = tx.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${dateFmt.format(Date(tx.dateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))} • ${tx.statusLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (tx.amountPaise > 0L) {
                                        Text(
                                            text = "$prefix${FinancialCalculator.formatInrPaise(tx.amountPaise)}",
                                            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                            color = amtColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ProfileDetailLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun DetailKpi(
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
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}
