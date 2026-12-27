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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.core.ui.UiState
import com.example.data.model.InputTaxCreditRecord
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.ItcRecordType
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentTransaction
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.purchase.PurchaseDomainEngine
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

private enum class PurchaseTab(val key: String, val label: String) {
    ALL("ALL", "All"),
    BILLS("BILLS", "Bills"),
    ORDERS("ORDERS", "Orders"),
    RETURNS("RETURNS", "Returns"),
    PAYMENTS("PAYMENTS", "Payments"),
    ITC_LEDGER("ITC_LEDGER", "ITC Ledger");

    companion object {
        fun fromKey(key: String): PurchaseTab =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ALL
    }
}

@Composable
fun PurchasesScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    initialTabKey: String = "ALL",
    onNewPurchaseBill: () -> Unit,
    onNewPurchaseOrder: () -> Unit,
    onOpenSuppliers: () -> Unit,
    onInspectPurchase: (Invoice) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable(initialTabKey) {
        mutableStateOf(PurchaseTab.fromKey(initialTabKey))
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading purchases & ITC ledger...")
            is UiState.Error -> VyaparErrorState(message = dashboardState.message)
            is UiState.Empty -> VyaparEmptyState(
                icon = Icons.Outlined.ShoppingCart,
                title = dashboardState.title,
                message = dashboardState.message
            )
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val canCreate = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.CREATE_PURCHASE_BILL)
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                val summary = remember(
                    data.snapshot.invoices,
                    data.snapshot.paymentTransactions,
                    data.snapshot.inputTaxRecords
                ) {
                    PurchaseDomainEngine.computeRegisterSummary(
                        invoices = data.snapshot.invoices,
                        paymentTransactions = data.snapshot.paymentTransactions,
                        inputTaxRecords = data.snapshot.inputTaxRecords
                    )
                }

                val queryNorm = searchQuery.trim().lowercase()
                val purchaseDocs = remember(data.snapshot.invoices, selectedTab, queryNorm) {
                    data.snapshot.invoices
                        .filter { inv ->
                            when (selectedTab) {
                                PurchaseTab.BILLS -> inv.parsedType == InvoiceType.PURCHASE_BILL
                                PurchaseTab.ORDERS -> inv.parsedType == InvoiceType.PURCHASE_ORDER
                                PurchaseTab.RETURNS -> inv.parsedType == InvoiceType.DEBIT_NOTE
                                PurchaseTab.ALL -> inv.parsedType == InvoiceType.PURCHASE_BILL ||
                                    inv.parsedType == InvoiceType.PURCHASE_ORDER ||
                                    inv.parsedType == InvoiceType.DEBIT_NOTE
                                else -> false
                            }
                        }
                        .filter { inv ->
                            queryNorm.isEmpty() ||
                                inv.partyName.lowercase().contains(queryNorm) ||
                                inv.invoiceNumber.lowercase().contains(queryNorm) ||
                                inv.supplierInvoiceNumber.orEmpty().lowercase().contains(queryNorm) ||
                                inv.purchaseOrderNumber.orEmpty().lowercase().contains(queryNorm)
                        }
                        .sortedByDescending { it.effectiveDateMillis }
                }

                val supplierPayments = remember(data.snapshot.paymentTransactions, queryNorm) {
                    data.snapshot.paymentTransactions
                        .filter { pay ->
                            val t = InvoiceType.fromRaw(pay.invoiceType)
                            t == InvoiceType.PURCHASE_BILL || t == InvoiceType.DEBIT_NOTE
                        }
                        .filter { pay ->
                            queryNorm.isEmpty() ||
                                pay.partyName.lowercase().contains(queryNorm) ||
                                pay.invoiceNumber.lowercase().contains(queryNorm) ||
                                pay.referenceNumber.orEmpty().lowercase().contains(queryNorm)
                        }
                        .sortedByDescending { it.effectiveDateMillis }
                }

                val itcEntries = remember(data.snapshot.inputTaxRecords, queryNorm) {
                    data.snapshot.inputTaxRecords
                        .filter { rec ->
                            queryNorm.isEmpty() ||
                                rec.supplierName.lowercase().contains(queryNorm) ||
                                rec.invoiceNumber.lowercase().contains(queryNorm) ||
                                rec.supplierInvoiceNumber.orEmpty().lowercase().contains(queryNorm) ||
                                rec.supplierGstin.orEmpty().lowercase().contains(queryNorm)
                        }
                        .sortedByDescending { it.effectiveDateMillis }
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize()
                        .testTag("purchases_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    // Summary KPI Grid
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PurchaseKpiCard(
                                    title = "Net Purchases",
                                    value = FinancialCalculator.formatInrPaise(summary.netPurchasesPaise),
                                    subtitle = "${summary.billsCount} bill(s) • ${summary.returnsCount} return(s)",
                                    modifier = Modifier.weight(1f)
                                )
                                PurchaseKpiCard(
                                    title = "Supplier Payables",
                                    value = FinancialCalculator.formatInrPaise(summary.supplierPayablesPaise),
                                    subtitle = "Paid: ${FinancialCalculator.formatInrCompact(summary.totalPaidOutflowPaise)}",
                                    valueColor = semantic.warning,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PurchaseKpiCard(
                                    title = "Net ITC Available",
                                    value = FinancialCalculator.formatInrPaise(summary.netItcTotalPaise),
                                    subtitle = "C:${FinancialCalculator.formatInrCompact(summary.itcCgstPaise)} S:${FinancialCalculator.formatInrCompact(summary.itcSgstPaise)} I:${FinancialCalculator.formatInrCompact(summary.itcIgstPaise)}",
                                    valueColor = semantic.profit,
                                    modifier = Modifier.weight(1f)
                                )
                                PurchaseKpiCard(
                                    title = "Open Purchase Orders",
                                    value = "${summary.openOrdersCount}",
                                    subtitle = FinancialCalculator.formatInrCompact(summary.openOrdersValuePaise),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Action bar
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (canCreate && data.activeBusiness != null) {
                                Button(
                                    onClick = onNewPurchaseBill,
                                    modifier = Modifier.testTag("purchases_new_bill_btn")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Purchase Bill")
                                }
                                OutlinedButton(
                                    onClick = onNewPurchaseOrder,
                                    modifier = Modifier.testTag("purchases_new_po_btn")
                                ) {
                                    Icon(Icons.Outlined.Assignment, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("New PO")
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenSuppliers,
                                modifier = Modifier.testTag("purchases_suppliers_btn")
                            ) {
                                Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Suppliers")
                            }
                        }
                    }

                    // Search
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search supplier, invoice #, PO #, or GSTIN") },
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
                                .testTag("purchases_search_input")
                        )
                    }

                    // Filter tabs
                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PurchaseTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("purchases_tab_${tab.key.lowercase()}")
                                )
                            }
                        }
                    }

                    when (selectedTab) {
                        PurchaseTab.PAYMENTS -> {
                            if (supplierPayments.isEmpty()) {
                                item {
                                    VyaparEmptyState(
                                        icon = Icons.Outlined.Payments,
                                        title = "No supplier payments yet",
                                        message = "Full, partial, and multi-entry payouts against purchase bills appear here."
                                    )
                                }
                            } else {
                                items(supplierPayments, key = { it.id.ifBlank { "${it.invoiceId}_${it.paymentDateMillis}" } }) { pay ->
                                    SupplierPaymentCard(pay = pay, dateFmt = dateFmt)
                                }
                            }
                        }
                        PurchaseTab.ITC_LEDGER -> {
                            item {
                                Text(
                                    text = "Separate local Input Tax Credit ledger (reconcile against GSTR-2B before statutory filing).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (itcEntries.isEmpty()) {
                                item {
                                    VyaparEmptyState(
                                        icon = Icons.Outlined.ReceiptLong,
                                        title = "No ITC entries recorded",
                                        message = "Finalizing purchase bills and debit notes automatically records separate input tax entries."
                                    )
                                }
                            } else {
                                items(itcEntries, key = { it.id.ifBlank { "${it.invoiceId}_${it.recordType}" } }) { rec ->
                                    ItcLedgerCard(rec = rec, dateFmt = dateFmt)
                                }
                            }
                        }
                        else -> {
                            if (purchaseDocs.isEmpty()) {
                                item {
                                    VyaparEmptyState(
                                        icon = Icons.Outlined.ShoppingCart,
                                        title = "No purchase records found",
                                        message = "Create a purchase order or finalize a supplier invoice to update inventory and ITC automatically.",
                                        actionLabel = if (canCreate && data.activeBusiness != null) "Record Purchase Bill" else null,
                                        onAction = if (canCreate && data.activeBusiness != null) onNewPurchaseBill else null
                                    )
                                }
                            } else {
                                items(purchaseDocs, key = { it.id.ifBlank { it.invoiceNumber } }) { inv ->
                                    PurchaseDocumentCard(
                                        invoice = inv,
                                        dateFmt = dateFmt,
                                        onClick = { onInspectPurchase(inv) }
                                    )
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
private fun PurchaseKpiCard(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    VyaparCard(modifier = modifier) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
            color = valueColor
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun PurchaseDocumentCard(
    invoice: Invoice,
    dateFmt: SimpleDateFormat,
    onClick: () -> Unit
) {
    val semantic = LocalVyaparColors.current
    val icon = when (invoice.parsedType) {
        InvoiceType.PURCHASE_ORDER -> Icons.Outlined.Assignment
        InvoiceType.DEBIT_NOTE -> Icons.Outlined.Undo
        else -> Icons.Outlined.ShoppingCart
    }
    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("purchase_doc_${invoice.invoiceNumber}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = invoice.parsedType.label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(invoice.partyName, style = MaterialTheme.typography.titleSmall)
                val refs = buildList {
                    add(invoice.invoiceNumber)
                    invoice.supplierInvoiceNumber?.takeIf { it.isNotBlank() }?.let { add("Sup: $it") }
                    add(dateFmt.format(Date(invoice.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())))
                }.joinToString(" • ")
                Text(refs, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (invoice.parsedType == InvoiceType.PURCHASE_BILL && invoice.outstandingPaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                    Text(
                        text = "Balance due: ${FinancialCalculator.formatInrPaise(invoice.outstandingPaise)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.warning
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = FinancialCalculator.formatInrPaise(invoice.grandTotalPaise),
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                )
                StatusPill(
                    text = if (invoice.parsedType == InvoiceType.PURCHASE_ORDER && invoice.parsedStatus == InvoiceStatus.PAID) {
                        "CONVERTED"
                    } else {
                        invoice.parsedStatus.label.uppercase()
                    },
                    containerColor = when (invoice.parsedStatus) {
                        InvoiceStatus.PAID -> semantic.profitContainer
                        InvoiceStatus.CANCELLED -> semantic.lossContainer
                        InvoiceStatus.PARTIALLY_PAID -> semantic.warningContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = when (invoice.parsedStatus) {
                        InvoiceStatus.PAID -> semantic.profit
                        InvoiceStatus.CANCELLED -> semantic.loss
                        InvoiceStatus.PARTIALLY_PAID -> semantic.warning
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    }
                )
            }
        }
    }
}

@Composable
private fun SupplierPaymentCard(
    pay: PaymentTransaction,
    dateFmt: SimpleDateFormat
) {
    val semantic = LocalVyaparColors.current
    val isOutflow = pay.parsedDirection == PaymentDirection.OUTFLOW
    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Outlined.Payments, contentDescription = "Payment", tint = semantic.profit, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(pay.partyName, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${pay.invoiceNumber} • ${pay.parsedPaymentMode.label}" +
                        (pay.referenceNumber?.let { " • $it" }.orEmpty()) +
                        " • ${dateFmt.format(Date(pay.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = (if (isOutflow) "-" else "+") + FinancialCalculator.formatInrPaise(pay.amountPaise),
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                color = if (isOutflow) semantic.warning else semantic.profit
            )
        }
    }
}

@Composable
private fun ItcLedgerCard(
    rec: InputTaxCreditRecord,
    dateFmt: SimpleDateFormat
) {
    val semantic = LocalVyaparColors.current
    val isReversal = rec.parsedRecordType == ItcRecordType.DEBIT_NOTE_REVERSAL
    val isIneligible = !rec.itcEligible || rec.parsedRecordType == ItcRecordType.INELIGIBLE
    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(rec.supplierName, style = MaterialTheme.typography.titleSmall)
                    val meta = buildList {
                        add(rec.invoiceNumber)
                        rec.supplierInvoiceNumber?.takeIf { it.isNotBlank() }?.let { add("Sup: $it") }
                        add(dateFmt.format(Date(rec.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())))
                    }.joinToString(" • ")
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = (if (isReversal) "-" else "") + FinancialCalculator.formatInrPaise(rec.totalItcPaise),
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                    color = when {
                        isIneligible -> semantic.warning
                        isReversal -> semantic.loss
                        else -> semantic.profit
                    }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Taxable ${FinancialCalculator.formatInrCompact(rec.taxableValuePaise)} • C:${FinancialCalculator.formatInrCompact(rec.cgstPaise)} S:${FinancialCalculator.formatInrCompact(rec.sgstPaise)} I:${FinancialCalculator.formatInrCompact(rec.igstPaise)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusPill(
                    text = when {
                        isIneligible -> "INELIGIBLE"
                        isReversal -> "REVERSAL"
                        else -> "ELIGIBLE ITC"
                    },
                    containerColor = when {
                        isIneligible -> semantic.warningContainer
                        isReversal -> semantic.lossContainer
                        else -> semantic.profitContainer
                    },
                    contentColor = when {
                        isIneligible -> semantic.warning
                        isReversal -> semantic.loss
                        else -> semantic.profit
                    }
                )
            }
        }
    }
}
