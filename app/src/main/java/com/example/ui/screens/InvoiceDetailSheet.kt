package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AssignmentReturn
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.util.InvoicePdfUtility
import com.example.data.model.BusinessProfile
import com.example.data.model.IndianStates
import com.example.data.model.Invoice
import com.example.data.model.InvoiceAuditLog
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.ManualGstComplianceGateway
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InvoiceDetailDialog(
    business: BusinessProfile,
    invoice: Invoice,
    party: Party?,
    payments: List<PaymentTransaction>,
    auditLogs: List<InvoiceAuditLog>,
    isDemoMode: Boolean,
    canEditSales: Boolean,
    canIssueCreditNoteReturn: Boolean,
    onDismiss: () -> Unit,
    onResumeDraft: (Invoice) -> Unit,
    onRecordPayment: (Invoice, Long, PaymentMode, String?) -> Unit,
    onIssueCreditNoteReturn: (Invoice, List<InvoiceLineRecord>, Long, PaymentMode, String?) -> Unit,
    onCancelInvoice: (Invoice) -> Unit,
    onNotify: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalVyaparColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }
    val invoicePayments = remember(payments, invoice.id) {
        payments.filter { it.invoiceId == invoice.id }
    }
    val invoiceAudit = remember(auditLogs, invoice.id) {
        auditLogs.filter { it.invoiceId == invoice.id }
    }
    val compliance = remember(business, invoice) {
        ManualGstComplianceGateway.buildEinvoiceDraft(business, invoice)
    }

    var showRecordPayment by remember { mutableStateOf(false) }
    var showReturnDialog by remember { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            InvoicePdfUtility.writePdfToUri(context, uri, business, invoice, party).fold(
                onSuccess = { onNotify("Saved ${InvoicePdfUtility.suggestedPdfFilename(invoice)}.", false) },
                onFailure = { onNotify(it.localizedMessage ?: "Failed to write PDF.", true) }
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("${invoice.parsedType.label} • ${invoice.invoiceNumber}", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${invoice.partyName} • ${dateFmt.format(Date(invoice.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val statusColors = when (invoice.parsedStatus) {
                        InvoiceStatus.PAID -> semantic.profit to semantic.profitContainer
                        InvoiceStatus.PARTIALLY_PAID, InvoiceStatus.ISSUED -> semantic.warning to semantic.warningContainer
                        InvoiceStatus.CANCELLED -> semantic.loss to semantic.lossContainer
                        InvoiceStatus.DRAFT -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
                    }
                    StatusPill(invoice.parsedStatus.label.uppercase(), statusColors.second, statusColors.first)
                    StatusPill(invoice.parsedSupplyType.label, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }

                // Party & GSTIN Metadata
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    val posName = IndianStates.findByCode(invoice.placeOfSupplyStateCode)?.name ?: invoice.placeOfSupplyStateCode
                    Text("Place of Supply: $posName (${invoice.placeOfSupplyStateCode})", style = MaterialTheme.typography.bodySmall)
                    if (!invoice.businessGstin.isNullOrBlank()) {
                        Text("Seller GSTIN: ${invoice.businessGstin}", style = MaterialTheme.typography.bodySmall)
                    }
                    val custGstin = invoice.customerGstin?.takeIf { it.isNotBlank() } ?: party?.gstin
                    if (!custGstin.isNullOrBlank()) {
                        Text("Buyer GSTIN: $custGstin", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!invoice.originalInvoiceNumber.isNullOrBlank()) {
                        Text("Original Invoice Ref: ${invoice.originalInvoiceNumber}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }

                // Line Items & Totals
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Line Items (${invoice.lineItems.size})", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    invoice.lineItems.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(line.productName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "Qty ${line.quantityMillis / 1000.0} ${line.unit} • HSN ${line.hsnSacCode.ifBlank { "-" }} • GST ${line.gstRatePercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = FinancialCalculator.formatInrPaise(line.effectiveLineTotalPaise),
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    DetailRow("Taxable Value", FinancialCalculator.formatInrPaise(invoice.taxableTotalPaise))
                    if (invoice.cgstTotalPaise > 0L) DetailRow("CGST", FinancialCalculator.formatInrPaise(invoice.cgstTotalPaise))
                    if (invoice.sgstTotalPaise > 0L) DetailRow("SGST", FinancialCalculator.formatInrPaise(invoice.sgstTotalPaise))
                    if (invoice.utgstTotalPaise > 0L) DetailRow("UTGST", FinancialCalculator.formatInrPaise(invoice.utgstTotalPaise))
                    if (invoice.igstTotalPaise > 0L) DetailRow("IGST", FinancialCalculator.formatInrPaise(invoice.igstTotalPaise))
                    if (invoice.cessTotalPaise > 0L) DetailRow("Cess", FinancialCalculator.formatInrPaise(invoice.cessTotalPaise))
                    if (invoice.roundOffPaise != 0L) DetailRow("Round-Off", FinancialCalculator.formatInrPaise(invoice.roundOffPaise))
                    DetailRow("Grand Total", FinancialCalculator.formatInrPaise(invoice.grandTotalPaise), bold = true)
                    DetailRow("Paid (${invoice.parsedPaymentMethod.label})", FinancialCalculator.formatInrPaise(invoice.paidAmountPaise))
                    DetailRow("Balance Due", FinancialCalculator.formatInrPaise(invoice.outstandingPaise), bold = invoice.outstandingPaise > 0L)
                }

                // Payment History
                if (invoicePayments.isNotEmpty()) {
                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Payment Transactions (${invoicePayments.size})", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        invoicePayments.forEach { p ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "${p.parsedPaymentMode.label}${p.referenceNumber?.let { " ($it)" }.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = FinancialCalculator.formatInrPaise(p.amountPaise),
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                                )
                            }
                        }
                    }
                }

                // Audit Logs
                if (invoiceAudit.isNotEmpty()) {
                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Lifecycle Audit Trail", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        invoiceAudit.forEach { log ->
                            Text(
                                text = "• ${log.parsedAction.label}: ${log.summary} (${log.actorName})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Compliance Note
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "GST Compliance (${compliance.taxEngineVersion})",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = compliance.readinessNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Print / Share / Action Buttons
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!InvoicePdfUtility.printInvoice(context, business, invoice, party)) {
                                onNotify("Print service unavailable.", true)
                            }
                        },
                        modifier = Modifier.testTag("detail_print_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = "Print", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Print")
                    }
                    OutlinedButton(
                        onClick = {
                            InvoicePdfUtility.shareInvoicePdf(context, business, invoice, party).onFailure {
                                onNotify(it.localizedMessage ?: "Share PDF failed.", true)
                            }
                        },
                        modifier = Modifier.testTag("detail_share_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share PDF", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Share PDF")
                    }
                    OutlinedButton(
                        onClick = { savePdfLauncher.launch(InvoicePdfUtility.suggestedPdfFilename(invoice)) },
                        modifier = Modifier.testTag("detail_save_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Save PDF", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Save PDF")
                    }
                    OutlinedButton(
                        onClick = {
                            InvoicePdfUtility.shareInvoiceTextSummary(context, business, invoice).onFailure {
                                onNotify(it.localizedMessage ?: "Share text failed.", true)
                            }
                        }
                    ) {
                        Text("Share Text")
                    }
                }

                if (!isDemoMode && canEditSales) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (invoice.parsedStatus == InvoiceStatus.DRAFT) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onResumeDraft(invoice)
                                },
                                modifier = Modifier.testTag("detail_resume_draft_btn")
                            ) {
                                Icon(Icons.Outlined.EditNote, contentDescription = "Resume draft", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Resume & Finalize")
                            }
                        }
                        if (invoice.isFinalized && invoice.outstandingPaise > 0L && invoice.parsedType != InvoiceType.CREDIT_NOTE) {
                            Button(
                                onClick = { showRecordPayment = true },
                                modifier = Modifier.testTag("detail_record_payment_btn")
                            ) {
                                Icon(Icons.Outlined.Payments, contentDescription = "Record payment", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Record Payment")
                            }
                        }
                        if (invoice.isFinalized &&
                            canIssueCreditNoteReturn &&
                            invoice.lineItems.isNotEmpty() &&
                            (invoice.parsedType == InvoiceType.TAX_INVOICE ||
                                invoice.parsedType == InvoiceType.POS_RECEIPT ||
                                invoice.parsedType == InvoiceType.BILL_OF_SUPPLY)
                        ) {
                            OutlinedButton(
                                onClick = { showReturnDialog = true },
                                modifier = Modifier.testTag("detail_credit_note_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.AssignmentReturn, contentDescription = "Sales return", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Return / Credit Note")
                            }
                        }
                        if (invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                            TextButton(onClick = { showCancelConfirm = true }) {
                                Icon(Icons.Outlined.Cancel, contentDescription = "Cancel document", modifier = Modifier.size(16.dp), tint = semantic.loss)
                                Spacer(Modifier.size(4.dp))
                                Text("Cancel Doc", color = semantic.loss)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )

    if (showRecordPayment) {
        var amountText by remember(invoice.id) {
            mutableStateOf(
                BigDecimal(invoice.outstandingPaise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
            )
        }
        var mode by remember { mutableStateOf(PaymentMode.UPI) }
        var refText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRecordPayment = false },
            title = { Text("Record Payment • ${invoice.invoiceNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Outstanding: ${FinancialCalculator.formatInrPaise(invoice.outstandingPaise)}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.CARD, PaymentMode.BANK_TRANSFER).forEach { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
                        }
                    }
                    OutlinedTextField(
                        value = refText,
                        onValueChange = { refText = it },
                        label = { Text("UTR / Reference No. (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val paise = (amountText.toBigDecimalOrNull() ?: BigDecimal.ZERO)
                        .max(BigDecimal.ZERO)
                        .multiply(BigDecimal(100))
                        .setScale(0, RoundingMode.HALF_UP)
                        .toLong()
                    if (paise > 0L) {
                        onRecordPayment(invoice, paise, mode, refText.trim().ifBlank { null })
                    }
                    showRecordPayment = false
                }) { Text("Save Payment") }
            },
            dismissButton = { TextButton(onClick = { showRecordPayment = false }) { Text("Cancel") } }
        )
    }

    if (showReturnDialog) {
        val qtyMap = remember(invoice.id) {
            mutableStateMapOf<Int, String>().apply {
                invoice.lineItems.forEachIndexed { i, line ->
                    this[i] = BigDecimal(line.quantityMillis).divide(BigDecimal(1000), 2, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString()
                }
            }
        }
        var refundMode by remember { mutableStateOf(PaymentMode.CASH) }
        var reasonText by remember { mutableStateOf("Customer return") }
        AlertDialog(
            onDismissRequest = { showReturnDialog = false },
            title = { Text("Issue Sales Return / Credit Note") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Restores returned quantities into inventory and creates a sequential Credit Note.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    invoice.lineItems.forEachIndexed { index, line ->
                        OutlinedTextField(
                            value = qtyMap[index].orEmpty(),
                            onValueChange = { qtyMap[index] = it },
                            label = { Text("${line.productName} (Max ${line.quantityMillis / 1000.0})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text("Refund Settlement", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaymentMode.entries.forEach { m ->
                            FilterChip(selected = refundMode == m, onClick = { refundMode = m }, label = { Text(m.label) })
                        }
                    }
                    OutlinedTextField(
                        value = reasonText,
                        onValueChange = { reasonText = it },
                        label = { Text("Return Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val returnedLines = invoice.lineItems.mapIndexedNotNull { idx, orig ->
                        val retQtyMillis = ((qtyMap[idx]?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
                            .multiply(BigDecimal(1000))
                            .setScale(0, RoundingMode.HALF_UP)
                            .toLong()).coerceIn(0L, orig.quantityMillis)
                        if (retQtyMillis <= 0L) null
                        else {
                            val origQty = orig.quantityMillis.coerceAtLeast(1L)
                            val ratio = BigDecimal(retQtyMillis).divide(BigDecimal(origQty), 6, RoundingMode.HALF_UP)
                            val taxable = BigDecimal(orig.taxablePaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            val cgst = BigDecimal(orig.cgstPaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            val sgst = BigDecimal(orig.sgstPaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            val utgst = BigDecimal(orig.utgstPaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            val igst = BigDecimal(orig.igstPaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            val cess = BigDecimal(orig.cessPaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            val gstTotal = cgst + sgst + utgst + igst + cess
                            val gst = if (gstTotal > 0L) gstTotal else BigDecimal(orig.gstPaise).multiply(ratio).setScale(0, RoundingMode.HALF_UP).toLong()
                            orig.copy(
                                quantityMillis = retQtyMillis,
                                taxablePaise = taxable,
                                gstPaise = gst,
                                cgstPaise = cgst,
                                sgstPaise = sgst,
                                utgstPaise = utgst,
                                igstPaise = igst,
                                cessPaise = cess,
                                lineTotalPaise = taxable + gst
                            )
                        }
                    }
                    if (returnedLines.isNotEmpty()) {
                        val totalCn = returnedLines.sumOf { it.effectiveLineTotalPaise }
                        val refundPaise = if (refundMode == PaymentMode.CREDIT) 0L else minOf(totalCn, invoice.paidAmountPaise)
                        onIssueCreditNoteReturn(invoice, returnedLines, refundPaise, refundMode, reasonText.trim().ifBlank { null })
                    }
                    showReturnDialog = false
                    onDismiss()
                }) { Text("Issue Credit Note") }
            },
            dismissButton = { TextButton(onClick = { showReturnDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("Cancel ${invoice.invoiceNumber}?") },
            text = { Text("Cancelling excludes this document from sales, profit, GST, and receivables calculations.") },
            confirmButton = {
                Button(onClick = {
                    onCancelInvoice(invoice)
                    showCancelConfirm = false
                    onDismiss()
                }) { Text("Confirm Cancel") }
            },
            dismissButton = { TextButton(onClick = { showCancelConfirm = false }) { Text("Keep") } }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall)
        )
    }
}
