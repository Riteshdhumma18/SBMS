package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.example.data.model.Invoice
import com.example.data.model.Party
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.purchase.PurchaseDomainEngine
import com.example.domain.purchase.SupplierTransactionItem
import com.example.domain.purchase.SupplierTxKind
import com.example.ui.components.SectionHeader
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
fun SupplierDetailScreen(
    supplierId: String,
    dashboardState: UiState<WorkspaceDashboardData>,
    onEditSupplier: (Party) -> Unit,
    onToggleArchive: (Party) -> Unit,
    onNewPurchaseBill: (String) -> Unit,
    onNewPurchaseOrder: (String) -> Unit,
    onInspectInvoice: (Invoice) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading supplier ledger...")
            is UiState.Error -> VyaparErrorState(message = dashboardState.message)
            is UiState.Empty -> VyaparEmptyState(
                icon = Icons.Outlined.History,
                title = dashboardState.title,
                message = dashboardState.message
            )
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val supplier = data.snapshot.parties.firstOrNull { it.id == supplierId }
                if (supplier == null) {
                    VyaparEmptyState(
                        icon = Icons.Outlined.History,
                        title = "Supplier not found",
                        message = "This party record may have been removed."
                    )
                    return@Box
                }

                val ledger = remember(
                    supplier,
                    data.snapshot.invoices,
                    data.snapshot.paymentTransactions,
                    data.snapshot.inputTaxRecords,
                    data.snapshot.invoiceAuditLogs
                ) {
                    PurchaseDomainEngine.buildSupplierLedger(
                        supplier = supplier,
                        invoices = data.snapshot.invoices,
                        paymentTransactions = data.snapshot.paymentTransactions,
                        inputTaxRecords = data.snapshot.inputTaxRecords,
                        auditLogs = data.snapshot.invoiceAuditLogs
                    )
                }

                val canManage = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_SUPPLIERS)
                val canPurchase = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.CREATE_PURCHASE_BILL)
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = supplier.name,
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                        if (!supplier.contactPerson.isNullOrBlank()) {
                                            Text(
                                                text = "Contact: ${supplier.contactPerson}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    StatusPill(
                                        text = if (supplier.archived) "ARCHIVED" else supplier.parsedPartyType.label.uppercase(),
                                        containerColor = if (supplier.archived) {
                                            semantic.warningContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        contentColor = if (supplier.archived) {
                                            semantic.warning
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    )
                                }

                                HorizontalDivider()

                                supplier.phone?.takeIf { it.isNotBlank() }?.let {
                                    DetailMetaRow("Mobile", it)
                                }
                                supplier.email?.takeIf { it.isNotBlank() }?.let {
                                    DetailMetaRow("Email", it)
                                }
                                DetailMetaRow("State", "${supplier.stateName} (${supplier.stateCode})")
                                supplier.gstin?.takeIf { it.isNotBlank() }?.let {
                                    DetailMetaRow("GSTIN", it, mono = true)
                                }
                                supplier.paymentTerms?.takeIf { it.isNotBlank() }?.let {
                                    DetailMetaRow("Payment Terms", it)
                                }
                                supplier.billingAddress?.takeIf { it.isNotBlank() }?.let {
                                    DetailMetaRow("Address", it)
                                }

                                if (canManage || canPurchase) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (canPurchase && !supplier.archived) {
                                            Button(
                                                onClick = { onNewPurchaseBill(supplier.id) },
                                                modifier = Modifier.testTag("supplier_new_bill_btn")
                                            ) {
                                                Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.size(6.dp))
                                                Text("New Bill")
                                            }
                                            OutlinedButton(
                                                onClick = { onNewPurchaseOrder(supplier.id) },
                                                modifier = Modifier.testTag("supplier_new_po_btn")
                                            ) {
                                                Icon(Icons.Outlined.Assignment, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.size(6.dp))
                                                Text("New PO")
                                            }
                                        }
                                        if (canManage) {
                                            OutlinedButton(
                                                onClick = { onEditSupplier(supplier) },
                                                modifier = Modifier.testTag("supplier_edit_btn")
                                            ) {
                                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.size(6.dp))
                                                Text("Edit")
                                            }
                                            OutlinedButton(
                                                onClick = { onToggleArchive(supplier) },
                                                modifier = Modifier.testTag("supplier_archive_toggle_btn")
                                            ) {
                                                Icon(
                                                    imageVector = if (supplier.archived) Icons.Outlined.Restore else Icons.Outlined.Archive,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.size(6.dp))
                                                Text(if (supplier.archived) "Restore" else "Archive")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SupplierKpiTile(
                                    label = "Total Billed",
                                    value = FinancialCalculator.formatInrPaise(ledger.totalBilledPaise),
                                    modifier = Modifier.weight(1f)
                                )
                                SupplierKpiTile(
                                    label = "Paid Outflow",
                                    value = FinancialCalculator.formatInrPaise(ledger.totalPaidPaise),
                                    valueColor = semantic.profit,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SupplierKpiTile(
                                    label = "Payable Balance",
                                    value = FinancialCalculator.formatInrPaise(
                                        maxOf(supplier.currentBalancePaise, ledger.computedOutstandingPaise)
                                    ),
                                    valueColor = semantic.warning,
                                    subtitle = "${ledger.openBillsCount} open bill(s)",
                                    modifier = Modifier.weight(1f)
                                )
                                SupplierKpiTile(
                                    label = "Returns / Net ITC",
                                    value = FinancialCalculator.formatInrCompact(ledger.totalReturnsPaise),
                                    subtitle = "ITC: ${FinancialCalculator.formatInrCompact(ledger.totalItcPaise)}",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    item {
                        SectionHeader(
                            title = "Transaction History (${ledger.transactions.size})"
                        )
                    }

                    if (ledger.transactions.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.History,
                                title = "No transactions yet",
                                message = "Purchase orders, supplier bills, debit notes, and payments will appear here chronologically."
                            )
                        }
                    } else {
                        items(ledger.transactions, key = { it.id }) { item ->
                            val linkedInv = item.linkedInvoiceId?.let { id ->
                                data.snapshot.invoices.firstOrNull { it.id == id }
                            }
                            SupplierTransactionRow(
                                item = item,
                                formattedDate = dateFmt.format(Date(item.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis())),
                                onClick = linkedInv?.let { inv -> { onInspectInvoice(inv) } }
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
private fun DetailMetaRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (mono) VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall) else MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SupplierKpiTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    subtitle: String? = null
) {
    VyaparCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
            color = valueColor
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SupplierTransactionRow(
    item: SupplierTransactionItem,
    formattedDate: String,
    onClick: (() -> Unit)?
) {
    val semantic = LocalVyaparColors.current
    val icon = when (item.kind) {
        SupplierTxKind.PURCHASE_ORDER -> Icons.Outlined.Assignment
        SupplierTxKind.PURCHASE_BILL -> Icons.Outlined.ReceiptLong
        SupplierTxKind.DEBIT_NOTE -> Icons.Outlined.Undo
        SupplierTxKind.PAYMENT -> Icons.Outlined.Payments
        SupplierTxKind.AUDIT -> Icons.Outlined.History
    }
    val tint = when (item.kind) {
        SupplierTxKind.PAYMENT -> semantic.profit
        SupplierTxKind.DEBIT_NOTE -> MaterialTheme.colorScheme.secondary
        SupplierTxKind.PURCHASE_BILL -> semantic.warning
        else -> MaterialTheme.colorScheme.primary
    }

    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("supplier_tx_${item.id}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(imageVector = icon, contentDescription = item.kind.label, tint = tint, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${item.kind.label} • ${item.referenceNumber}",
                    style = MaterialTheme.typography.titleSmall
                )
                val meta = listOfNotNull(item.secondaryRef, item.statusLabel, formattedDate).joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!item.notes.isNullOrBlank()) {
                    Text(
                        text = item.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (item.amountPaise > 0L) {
                Text(
                    text = FinancialCalculator.formatInrCompact(item.amountPaise),
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                    color = tint
                )
            }
        }
    }
}
