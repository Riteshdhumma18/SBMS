package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.BusinessProfile
import com.example.data.model.InputTaxCreditRecord
import com.example.data.model.Invoice
import com.example.data.model.InvoiceAuditLog
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.purchase.PurchaseDomainEngine
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private fun parseRupeesToPaiseSafe(raw: String): Long {
    val clean = raw.trim().replace(",", "")
    val dec = clean.toBigDecimalOrNull() ?: return 0L
    return dec.coerceAtLeast(BigDecimal.ZERO)
        .movePointRight(2)
        .setScale(0, RoundingMode.HALF_UP)
        .toLong()
}

private fun formatQtyFromMillis(millis: Long): String =
    BigDecimal(millis).movePointLeft(3).stripTrailingZeros().toPlainString()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PurchaseDetailDialog(
    business: BusinessProfile,
    invoice: Invoice,
    payments: List<PaymentTransaction>,
    auditLogs: List<InvoiceAuditLog>,
    itcRecords: List<InputTaxCreditRecord>,
    canManagePurchases: Boolean,
    onDismiss: () -> Unit,
    onConvertPoToBill: (Invoice) -> Unit,
    onRecordSupplierPayment: (
        invoice: Invoice,
        amountPaise: Long,
        mode: PaymentMode,
        idempotencyKey: String,
        referenceNumber: String?,
        notes: String?
    ) -> Unit,
    onIssueDebitNoteReturn: (
        originalBill: Invoice,
        returnedLines: List<InvoiceLineRecord>,
        refundPaise: Long,
        refundMode: PaymentMode,
        idempotencyKey: String,
        reasonNotes: String?
    ) -> Unit,
    onCancelPurchase: (Invoice) -> Unit
) {
    val semantic = LocalVyaparColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }
    val docPayments = remember(payments, invoice.id) {
        payments.filter { it.invoiceId == invoice.id }.sortedByDescending { it.effectiveDateMillis }
    }
    val docAudits = remember(auditLogs, invoice.id) {
        auditLogs.filter { it.invoiceId == invoice.id }.sortedByDescending { it.effectiveDateMillis }
    }
    val docItc = remember(itcRecords, invoice.id) {
        itcRecords.filter { it.invoiceId == invoice.id }
    }

    var showPaymentSubDialog by remember { mutableStateOf(false) }
    var showReturnSubDialog by remember { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }

    val canConvert = canManagePurchases && PurchaseDomainEngine.canConvertPurchaseOrder(invoice)
    val canPay = canManagePurchases &&
        invoice.parsedType == InvoiceType.PURCHASE_BILL &&
        invoice.parsedStatus != InvoiceStatus.CANCELLED &&
        invoice.outstandingPaise > 0L
    val canReturn = canManagePurchases &&
        invoice.parsedType == InvoiceType.PURCHASE_BILL &&
        invoice.parsedStatus != InvoiceStatus.CANCELLED &&
        invoice.lineItems.isNotEmpty()
    val canCancel = canManagePurchases &&
        invoice.parsedStatus != InvoiceStatus.CANCELLED &&
        invoice.parsedType != InvoiceType.DEBIT_NOTE

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("${invoice.parsedType.label}: ${invoice.invoiceNumber}")
                if (!invoice.supplierInvoiceNumber.isNullOrBlank()) {
                    Text(
                        text = "Supplier Inv #: ${invoice.supplierInvoiceNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 490.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(invoice.partyName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    StatusPill(
                        text = invoice.parsedStatus.label.uppercase(),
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

                Text(
                    text = "Date: ${dateFmt.format(Date(invoice.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))}" +
                        (invoice.paymentTerms?.let { " • Terms: $it" }.orEmpty()) +
                        (invoice.dueDateMillis?.takeIf { it > 0L }?.let { " • Due: ${dateFmt.format(Date(it))}" }.orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!invoice.purchaseOrderNumber.isNullOrBlank()) {
                    Text(
                        text = "Converted from PO: ${invoice.purchaseOrderNumber}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!invoice.originalInvoiceNumber.isNullOrBlank()) {
                    Text(
                        text = "Against Purchase Bill: ${invoice.originalInvoiceNumber}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                HorizontalDivider()
                Text("Line Items (${invoice.lineItems.size})", style = MaterialTheme.typography.titleSmall)
                invoice.lineItems.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(line.productName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(
                                text = "${formatQtyFromMillis(line.quantityMillis)} ${line.unit} × ${FinancialCalculator.formatInrPaise(line.unitPricePaise)} • GST ${line.gstRatePercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = FinancialCalculator.formatInrPaise(line.effectiveLineTotalPaise),
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                        )
                    }
                }

                HorizontalDivider()
                SummaryLine("Taxable Value", FinancialCalculator.formatInrPaise(invoice.taxableTotalPaise))
                if (invoice.cgstTotalPaise > 0L) SummaryLine("CGST", FinancialCalculator.formatInrPaise(invoice.cgstTotalPaise))
                if (invoice.sgstTotalPaise > 0L) SummaryLine("SGST", FinancialCalculator.formatInrPaise(invoice.sgstTotalPaise))
                if (invoice.utgstTotalPaise > 0L) SummaryLine("UTGST", FinancialCalculator.formatInrPaise(invoice.utgstTotalPaise))
                if (invoice.igstTotalPaise > 0L) SummaryLine("IGST", FinancialCalculator.formatInrPaise(invoice.igstTotalPaise))
                if (invoice.cessTotalPaise > 0L) SummaryLine("Cess", FinancialCalculator.formatInrPaise(invoice.cessTotalPaise))
                if (invoice.discountTotalPaise > 0L) {
                    SummaryLine("Discount", "-${FinancialCalculator.formatInrPaise(invoice.discountTotalPaise)}")
                }
                SummaryLine("Grand Total", FinancialCalculator.formatInrPaise(invoice.grandTotalPaise), bold = true)
                if (invoice.parsedType == InvoiceType.PURCHASE_BILL) {
                    SummaryLine("Paid", FinancialCalculator.formatInrPaise(invoice.paidAmountPaise))
                    SummaryLine(
                        "Balance Due",
                        FinancialCalculator.formatInrPaise(invoice.outstandingPaise),
                        bold = invoice.outstandingPaise > 0L
                    )
                }

                if (invoice.parsedType != InvoiceType.PURCHASE_ORDER) {
                    HorizontalDivider()
                    Text("Input Tax Credit (Local Ledger)", style = MaterialTheme.typography.titleSmall)
                    val itcLabel = when {
                        !invoice.itcEligible -> "Marked Ineligible (₹0.00 claimable)"
                        invoice.parsedType == InvoiceType.DEBIT_NOTE -> "ITC Reversal: -${FinancialCalculator.formatInrPaise(invoice.totalItcPaise)}"
                        else -> "Eligible ITC: ${FinancialCalculator.formatInrPaise(invoice.totalItcPaise)}"
                    }
                    Text(
                        text = itcLabel,
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                        color = if (invoice.itcEligible) semantic.profit else semantic.warning
                    )
                    if (docItc.isNotEmpty()) {
                        Text(
                            text = "${docItc.size} separate ITC ledger entry(ies) recorded.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Estimate for books only — reconcile with GSTR-2B before filing.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (docPayments.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Payment Entries (${docPayments.size})", style = MaterialTheme.typography.titleSmall)
                    docPayments.forEach { pay ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${pay.parsedPaymentMode.label}${pay.referenceNumber?.let { " • $it" }.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = dateTimeFmt.format(Date(pay.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = FinancialCalculator.formatInrPaise(pay.amountPaise),
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                color = semantic.profit
                            )
                        }
                    }
                }

                if (docAudits.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Audit Trail (${docAudits.size})", style = MaterialTheme.typography.titleSmall)
                    docAudits.forEach { aud ->
                        Column {
                            Text(
                                text = "${aud.parsedAction.label} • ${aud.actorName}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = "${aud.summary} (${dateTimeFmt.format(Date(aud.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (canConvert || canPay || canReturn || canCancel) {
                    HorizontalDivider()
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canConvert) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onConvertPoToBill(invoice)
                                },
                                modifier = Modifier.testTag("purchase_convert_po_btn")
                            ) {
                                Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Convert to Bill")
                            }
                        }
                        if (canPay) {
                            Button(
                                onClick = { showPaymentSubDialog = true },
                                modifier = Modifier.testTag("purchase_record_payment_btn")
                            ) {
                                Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Record Payment")
                            }
                        }
                        if (canReturn) {
                            OutlinedButton(
                                onClick = { showReturnSubDialog = true },
                                modifier = Modifier.testTag("purchase_return_btn")
                            ) {
                                Icon(Icons.Outlined.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Purchase Return")
                            }
                        }
                        if (canCancel) {
                            OutlinedButton(
                                onClick = { showCancelConfirm = true },
                                modifier = Modifier.testTag("purchase_cancel_btn")
                            ) {
                                Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    if (showPaymentSubDialog) {
        RecordSupplierPaymentDialog(
            invoice = invoice,
            onDismiss = { showPaymentSubDialog = false },
            onSubmit = { amountPaise, mode, key, ref, notes ->
                showPaymentSubDialog = false
                onRecordSupplierPayment(invoice, amountPaise, mode, key, ref, notes)
            }
        )
    }

    if (showReturnSubDialog) {
        IssuePurchaseReturnDialog(
            originalBill = invoice,
            onDismiss = { showReturnSubDialog = false },
            onSubmit = { lines, refundPaise, mode, key, reason ->
                showReturnSubDialog = false
                onIssueDebitNoteReturn(invoice, lines, refundPaise, mode, key, reason)
            }
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("Cancel ${invoice.invoiceNumber}?") },
            text = {
                Text("This marks the document cancelled in the audit trail. For finalized goods returns, issue a Purchase Return (Debit Note) instead so stock and ITC reverse accurately.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelConfirm = false
                        onCancelPurchase(invoice)
                    },
                    modifier = Modifier.testTag("confirm_cancel_purchase_btn")
                ) {
                    Text("Mark Cancelled")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text("Keep") }
            }
        )
    }
}

@Composable
private fun SummaryLine(label: String, value: String, bold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(
                if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall
            )
        )
    }
}

@Composable
private fun RecordSupplierPaymentDialog(
    invoice: Invoice,
    onDismiss: () -> Unit,
    onSubmit: (Long, PaymentMode, String, String?, String?) -> Unit
) {
    val paymentKey = remember { UUID.randomUUID().toString() }
    val dueRupees = remember(invoice.outstandingPaise) {
        BigDecimal(invoice.outstandingPaise).movePointLeft(2).stripTrailingZeros().toPlainString()
    }
    var amountInput by remember { mutableStateOf(dueRupees) }
    var mode by remember { mutableStateOf(PaymentMode.BANK_TRANSFER) }
    var refNo by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val modes = listOf(PaymentMode.BANK_TRANSFER, PaymentMode.UPI, PaymentMode.CASH, PaymentMode.CARD)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Supplier Payment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${invoice.partyName} • Balance Due: ${FinancialCalculator.formatInrPaise(invoice.outstandingPaise)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it
                        error = null
                    },
                    label = { Text("Amount Paid (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_payment_amount_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    modes.forEach { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = { mode = option },
                            label = {
                                Text(
                                    when (option) {
                                        PaymentMode.BANK_TRANSFER -> "Bank"
                                        PaymentMode.UPI -> "UPI"
                                        PaymentMode.CASH -> "Cash"
                                        else -> "Card"
                                    }
                                )
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = refNo,
                    onValueChange = { refNo = it },
                    label = { Text("UTR / Cheque / Ref #") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!error.isNullOrBlank()) {
                    Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val paise = parseRupeesToPaiseSafe(amountInput)
                    if (paise <= 0L) {
                        error = "Enter an amount greater than ₹0."
                        return@TextButton
                    }
                    if (paise > invoice.outstandingPaise) {
                        error = "Payment exceeds remaining balance due."
                        return@TextButton
                    }
                    onSubmit(
                        paise,
                        mode,
                        paymentKey,
                        refNo.trim().takeIf { it.isNotEmpty() },
                        notes.trim().takeIf { it.isNotEmpty() }
                    )
                },
                modifier = Modifier.testTag("confirm_supplier_payment_btn")
            ) {
                Text("Save Payment")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun IssuePurchaseReturnDialog(
    originalBill: Invoice,
    onDismiss: () -> Unit,
    onSubmit: (List<InvoiceLineRecord>, Long, PaymentMode, String, String?) -> Unit
) {
    val returnKey = remember { UUID.randomUUID().toString() }
    val selectedLines = remember { mutableStateMapOf<Int, Boolean>() }
    val qtyInputs = remember {
        mutableStateMapOf<Int, String>().apply {
            originalBill.lineItems.forEachIndexed { idx, line ->
                put(idx, formatQtyFromMillis(line.quantityMillis))
            }
        }
    }
    var refundReceivedInput by remember { mutableStateOf("") }
    var refundMode by remember { mutableStateOf(PaymentMode.BANK_TRANSFER) }
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Purchase Return (Debit Note)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Select items returned to ${originalBill.partyName}. Stock, supplier balance, and ITC reversal will post atomically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                originalBill.lineItems.forEachIndexed { idx, line ->
                    val checked = selectedLines[idx] == true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                selectedLines[idx] = it
                                error = null
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(line.productName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(
                                text = "Billed: ${formatQtyFromMillis(line.quantityMillis)} ${line.unit}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (checked) {
                            OutlinedTextField(
                                value = qtyInputs[idx].orEmpty(),
                                onValueChange = { qtyInputs[idx] = it },
                                label = { Text("Qty") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.55f)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = refundReceivedInput,
                    onValueChange = { refundReceivedInput = it },
                    label = { Text("Immediate Refund Received (₹, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PaymentMode.BANK_TRANSFER, PaymentMode.UPI, PaymentMode.CASH).forEach { m ->
                        FilterChip(
                            selected = refundMode == m,
                            onClick = { refundMode = m },
                            label = { Text(if (m == PaymentMode.BANK_TRANSFER) "Bank" else m.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Return Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!error.isNullOrBlank()) {
                    Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val returned = mutableListOf<InvoiceLineRecord>()
                    originalBill.lineItems.forEachIndexed { idx, line ->
                        if (selectedLines[idx] == true) {
                            val reqQtyMillis = (qtyInputs[idx]?.trim()?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
                                .movePointRight(3)
                                .setScale(0, RoundingMode.HALF_UP)
                                .toLong()
                                .coerceIn(0L, line.quantityMillis)
                            if (reqQtyMillis > 0L && line.quantityMillis > 0L) {
                                val ratio = BigDecimal(reqQtyMillis)
                                    .divide(BigDecimal(line.quantityMillis), 6, RoundingMode.HALF_UP)
                                fun scale(v: Long) = BigDecimal(v).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                                val taxable = scale(line.taxablePaise)
                                val cgst = scale(line.cgstPaise)
                                val sgst = scale(line.sgstPaise)
                                val utgst = scale(line.utgstPaise)
                                val igst = scale(line.igstPaise)
                                val cess = scale(line.cessPaise)
                                val gst = cgst + sgst + utgst + igst + cess
                                returned.add(
                                    line.copy(
                                        quantityMillis = reqQtyMillis,
                                        taxablePaise = taxable,
                                        discountPaise = scale(line.discountPaise),
                                        cgstPaise = cgst,
                                        sgstPaise = sgst,
                                        utgstPaise = utgst,
                                        igstPaise = igst,
                                        cessPaise = cess,
                                        gstPaise = gst,
                                        lineTotalPaise = taxable + gst
                                    )
                                )
                            }
                        }
                    }
                    if (returned.isEmpty()) {
                        error = "Select at least one item and valid return quantity."
                        return@TextButton
                    }
                    val refundPaise = parseRupeesToPaiseSafe(refundReceivedInput)
                    onSubmit(
                        returned,
                        refundPaise,
                        refundMode,
                        returnKey,
                        reason.trim().takeIf { it.isNotEmpty() }
                    )
                },
                modifier = Modifier.testTag("confirm_purchase_return_btn")
            ) {
                Text("Issue Debit Note")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
