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
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.core.util.InvoicePdfUtility
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.PaymentMode
import com.example.data.model.UserRole
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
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

enum class SalesTabFilter(val label: String) {
    ALL("All"),
    SALES("Sales"),
    DRAFTS("Drafts"),
    CREDIT_NOTES("Returns / CN"),
    PURCHASES("Purchases"),
    RECEIVABLES("Receivables"),
    PAYABLES("Payables"),
    CANCELLED("Cancelled")
}

@Composable
fun SalesScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    initialFilterKey: String,
    onCreateBillClick: () -> Unit,
    onResumeDraftClick: (Invoice) -> Unit,
    onRecordPurchaseClick: () -> Unit,
    onOpenGstEngine: () -> Unit,
    onRecordPayment: (Invoice, Long, PaymentMode, String?) -> Unit,
    onIssueCreditNoteReturn: (Invoice, List<InvoiceLineRecord>, Long, PaymentMode, String?) -> Unit,
    onCancelInvoice: (Invoice) -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedFilter by rememberSaveable(initialFilterKey) {
        mutableStateOf(
            SalesTabFilter.entries.firstOrNull { it.name == initialFilterKey } ?: SalesTabFilter.ALL
        )
    }
    LaunchedEffect(initialFilterKey) {
        val matched = SalesTabFilter.entries.firstOrNull { it.name == initialFilterKey }
        if (matched != null) selectedFilter = matched
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var inspectedInvoice by remember { mutableStateOf<Invoice?>(null) }
    var cancelTarget by remember { mutableStateOf<Invoice?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading sales & purchase register...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val canSell = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.CREATE_SALES_INVOICE)
                val canPurchase = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.CREATE_PURCHASE_BILL)
                val canRestoreReturnStock = data.activeRole != UserRole.SALESPERSON && data.activeRole != UserRole.ACCOUNTANT
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                val filteredInvoices = remember(data.snapshot.invoices, selectedFilter, searchQuery) {
                    val q = searchQuery.trim()
                    data.snapshot.invoices.filter { inv ->
                        val matchesTab = when (selectedFilter) {
                            SalesTabFilter.ALL -> true
                            SalesTabFilter.SALES -> inv.parsedStatus != InvoiceStatus.CANCELLED &&
                                inv.parsedStatus != InvoiceStatus.DRAFT &&
                                (inv.parsedType == InvoiceType.TAX_INVOICE ||
                                    inv.parsedType == InvoiceType.BILL_OF_SUPPLY ||
                                    inv.parsedType == InvoiceType.POS_RECEIPT)
                            SalesTabFilter.DRAFTS -> inv.parsedStatus == InvoiceStatus.DRAFT
                            SalesTabFilter.CREDIT_NOTES -> inv.parsedStatus != InvoiceStatus.CANCELLED &&
                                inv.parsedType == InvoiceType.CREDIT_NOTE
                            SalesTabFilter.PURCHASES -> inv.parsedStatus != InvoiceStatus.CANCELLED &&
                                inv.parsedStatus != InvoiceStatus.DRAFT &&
                                (inv.parsedType == InvoiceType.PURCHASE_BILL || inv.parsedType == InvoiceType.DEBIT_NOTE)
                            SalesTabFilter.RECEIVABLES -> inv.isFinalized &&
                                (inv.parsedType == InvoiceType.TAX_INVOICE ||
                                    inv.parsedType == InvoiceType.BILL_OF_SUPPLY ||
                                    inv.parsedType == InvoiceType.POS_RECEIPT) &&
                                inv.outstandingPaise > 0L
                            SalesTabFilter.PAYABLES -> inv.isFinalized &&
                                inv.parsedType == InvoiceType.PURCHASE_BILL &&
                                inv.outstandingPaise > 0L
                            SalesTabFilter.CANCELLED -> inv.parsedStatus == InvoiceStatus.CANCELLED
                        }
                        val matchesQuery = q.isEmpty() ||
                            inv.invoiceNumber.contains(q, ignoreCase = true) ||
                            inv.partyName.contains(q, ignoreCase = true) ||
                            (inv.customerGstin?.contains(q, ignoreCase = true) == true) ||
                            (inv.originalInvoiceNumber?.contains(q, ignoreCase = true) == true)
                        matchesTab && matchesQuery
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
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Receivables Due", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = FinancialCalculator.formatInrPaise(data.analytics.outstandingCustomerPaymentsPaise),
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                                        color = semantic.warning
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Supplier Payables", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = FinancialCalculator.formatInrPaise(data.analytics.supplierPayablesPaise),
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                                        color = semantic.loss
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onCreateBillClick,
                                    enabled = canSell && data.activeBusiness != null,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .testTag("sales_create_bill_btn")
                                ) {
                                    Icon(Icons.Outlined.PointOfSale, contentDescription = "Open POS Billing", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Open POS Billing")
                                }
                                OutlinedButton(
                                    onClick = onRecordPurchaseClick,
                                    enabled = canPurchase && data.activeBusiness != null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("sales_record_purchase_btn")
                                ) {
                                    Icon(Icons.Outlined.AddShoppingCart, contentDescription = "Record purchase", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Purchase")
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onOpenGstEngine,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sales_open_gst_sandbox_btn")
                            ) {
                                Icon(Icons.Outlined.Calculate, contentDescription = "Open GST calculator", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Open GST Tax & Invoice Calculator")
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search by invoice #, customer name, or GSTIN...") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search invoices") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sales_search_input")
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SalesTabFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = selectedFilter == filter,
                                    onClick = { selectedFilter = filter },
                                    label = { Text(filter.label) },
                                    modifier = Modifier.testTag("sales_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (filteredInvoices.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                title = "No ${selectedFilter.label.lowercase()} records",
                                message = "Drafts, GST invoices, credit notes, and purchase bills will appear here.",
                                actionLabel = if (canSell && data.activeBusiness != null) "Open POS Billing" else null,
                                onAction = if (canSell && data.activeBusiness != null) onCreateBillClick else null
                            )
                        }
                    } else {
                        items(filteredInvoices, key = { it.id.ifBlank { it.invoiceNumber } }) { inv ->
                            val statusColor = when (inv.parsedStatus) {
                                InvoiceStatus.PAID -> semantic.profit to semantic.profitContainer
                                InvoiceStatus.PARTIALLY_PAID, InvoiceStatus.ISSUED -> semantic.warning to semantic.warningContainer
                                InvoiceStatus.CANCELLED -> semantic.loss to semantic.lossContainer
                                InvoiceStatus.DRAFT -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
                            }
                            VyaparCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { inspectedInvoice = inv }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${inv.invoiceNumber} • ${inv.parsedType.label}",
                                            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                                        )
                                        Text(
                                            text = "${inv.partyName} • ${dateFmt.format(Date(inv.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    StatusPill(
                                        text = inv.parsedStatus.label.uppercase(),
                                        containerColor = statusColor.second,
                                        contentColor = statusColor.first
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Taxable ${FinancialCalculator.formatInrCompact(inv.taxableTotalPaise)} + GST ${FinancialCalculator.formatInrCompact(inv.totalGstPaise)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = FinancialCalculator.formatInrPaise(inv.grandTotalPaise),
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                                    )
                                }
                                if (inv.outstandingPaise > 0L && inv.isFinalized) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Outstanding: ${FinancialCalculator.formatInrPaise(inv.outstandingPaise)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = semantic.warning
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        data.activeBusiness?.let { biz ->
                                            val party = data.snapshot.parties.firstOrNull { it.id == inv.partyId }
                                            IconButton(
                                                onClick = {
                                                    if (!InvoicePdfUtility.printInvoice(context, biz, inv, party)) {
                                                        onNotify("Print service unavailable.", true)
                                                    }
                                                }
                                            ) {
                                                Icon(Icons.Outlined.Print, contentDescription = "Print ${inv.invoiceNumber}", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    InvoicePdfUtility.shareInvoicePdf(context, biz, inv, party).onFailure {
                                                        onNotify(it.localizedMessage ?: "Share PDF failed.", true)
                                                    }
                                                }
                                            ) {
                                                Icon(Icons.Outlined.Share, contentDescription = "Share ${inv.invoiceNumber} PDF", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!data.isDemoMode && inv.parsedStatus == InvoiceStatus.DRAFT && canSell) {
                                            OutlinedButton(onClick = { onResumeDraftClick(inv) }) {
                                                Text("Resume Draft")
                                            }
                                        } else if (!data.isDemoMode && inv.isFinalized && inv.outstandingPaise > 0L) {
                                            OutlinedButton(onClick = { inspectedInvoice = inv }) {
                                                Text("Collect / Details")
                                            }
                                        } else {
                                            TextButton(onClick = { inspectedInvoice = inv }) {
                                                Text("View Details")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }

                inspectedInvoice?.let { currentInv ->
                    val latestInv = data.snapshot.invoices.firstOrNull { it.id == currentInv.id } ?: currentInv
                    val party = data.snapshot.parties.firstOrNull { it.id == latestInv.partyId }
                    data.activeBusiness?.let { biz ->
                        InvoiceDetailDialog(
                            business = biz,
                            invoice = latestInv,
                            party = party,
                            payments = data.snapshot.paymentTransactions,
                            auditLogs = data.snapshot.invoiceAuditLogs,
                            isDemoMode = data.isDemoMode,
                            canEditSales = canSell,
                            canIssueCreditNoteReturn = canRestoreReturnStock,
                            onDismiss = { inspectedInvoice = null },
                            onResumeDraft = onResumeDraftClick,
                            onRecordPayment = onRecordPayment,
                            onIssueCreditNoteReturn = onIssueCreditNoteReturn,
                            onCancelInvoice = { cancelTarget = it },
                            onNotify = onNotify
                        )
                    }
                }
            }
        }
    }

    cancelTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Cancel ${target.invoiceNumber}?") },
            text = {
                Text("Cancelling marks this document CANCELLED and excludes it from all sales, profit, GST, and receivables calculations.")
            },
            confirmButton = {
                Button(onClick = {
                    onCancelInvoice(target)
                    cancelTarget = null
                }) { Text("Confirm Cancel") }
            },
            dismissButton = {
                TextButton(onClick = { cancelTarget = null }) { Text("Keep Document") }
            }
        )
    }
}
