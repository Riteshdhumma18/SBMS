package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.CustomerNote
import com.example.data.model.CustomerNoteType
import com.example.data.model.Invoice
import com.example.data.model.Party
import com.example.data.model.PaymentMode
import com.example.domain.accounting.FinancialCalculator
import java.math.BigDecimal
import java.math.RoundingMode

private fun parseRupeesToPaiseSafe(raw: String): Long {
    val clean = raw.trim().replace(",", "")
    if (clean.isEmpty()) return 0L
    val parsed = clean.toBigDecimalOrNull() ?: return 0L
    return parsed.coerceAtLeast(BigDecimal.ZERO)
        .movePointRight(2)
        .setScale(0, RoundingMode.HALF_UP)
        .toLong()
}

private fun formatPaiseInput(paise: Long): String {
    if (paise <= 0L) return ""
    return BigDecimal(paise).movePointLeft(2).stripTrailingZeros().toPlainString()
}

@Composable
fun AddCustomerNoteDialog(
    customer: Party,
    onDismiss: () -> Unit,
    onSubmit: (CustomerNote) -> Unit
) {
    var noteType by remember { mutableStateOf(CustomerNoteType.FOLLOW_UP) }
    var content by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Customer Note") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = customer.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CustomerNoteType.entries.forEach { option ->
                        FilterChip(
                            selected = noteType == option,
                            onClick = { noteType = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("note_type_${option.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it.take(1000)
                        errorMessage = null
                    },
                    label = { Text("Note Details *") },
                    placeholder = { Text("Call outcome, payment promise, delivery preference...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_note_content_input")
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = content.trim()
                    if (trimmed.isEmpty()) {
                        errorMessage = "Enter note details before saving."
                        return@TextButton
                    }
                    onSubmit(
                        CustomerNote(
                            customerId = customer.id,
                            customerName = customer.name,
                            noteType = noteType.name,
                            content = trimmed,
                            noteDateMillis = System.currentTimeMillis()
                        )
                    )
                },
                modifier = Modifier.testTag("save_customer_note_btn")
            ) {
                Text("Save Note")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectCustomerPaymentDialog(
    customerName: String,
    openInvoices: List<Invoice>,
    preselectedInvoice: Invoice? = null,
    onDismiss: () -> Unit,
    onSubmit: (Invoice, Long, PaymentMode, String?, String?) -> Unit
) {
    val initialInvoice = preselectedInvoice
        ?.takeIf { it.outstandingPaise > 0L }
        ?: openInvoices.firstOrNull()
    var selectedInvoiceId by remember(initialInvoice?.id) {
        mutableStateOf(initialInvoice?.id.orEmpty())
    }
    val selectedInvoice = openInvoices.firstOrNull { it.id == selectedInvoiceId } ?: initialInvoice

    var amountInput by remember(selectedInvoice?.id) {
        mutableStateOf(formatPaiseInput(selectedInvoice?.outstandingPaise ?: 0L))
    }
    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }
    var reference by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var invoiceDropdownExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Collect Payment") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = customerName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                if (selectedInvoice == null) {
                    Text(
                        text = "No open sales invoices pending payment for this customer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (openInvoices.size > 1) {
                        ExposedDropdownMenuBox(
                            expanded = invoiceDropdownExpanded,
                            onExpandedChange = { invoiceDropdownExpanded = !invoiceDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = "${selectedInvoice.invoiceNumber} • Due ${
                                    FinancialCalculator.formatInrPaise(selectedInvoice.outstandingPaise)
                                }",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Invoice") },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = invoiceDropdownExpanded)
                                },
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                                    .testTag("collect_payment_invoice_dropdown")
                            )
                            ExposedDropdownMenu(
                                expanded = invoiceDropdownExpanded,
                                onDismissRequest = { invoiceDropdownExpanded = false }
                            ) {
                                openInvoices.forEach { inv ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${inv.invoiceNumber} • Due ${
                                                    FinancialCalculator.formatInrPaise(inv.outstandingPaise)
                                                }"
                                            )
                                        },
                                        onClick = {
                                            selectedInvoiceId = inv.id
                                            amountInput = formatPaiseInput(inv.outstandingPaise)
                                            invoiceDropdownExpanded = false
                                            errorMessage = null
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "${selectedInvoice.invoiceNumber} • Outstanding ${
                                FinancialCalculator.formatInrPaise(selectedInvoice.outstandingPaise)
                            }",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = {
                            amountInput = it
                            errorMessage = null
                        },
                        label = { Text("Amount Received (₹) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("collect_payment_amount_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            PaymentMode.UPI,
                            PaymentMode.CASH,
                            PaymentMode.BANK_TRANSFER,
                            PaymentMode.CARD
                        ).forEach { mode ->
                            FilterChip(
                                selected = paymentMode == mode,
                                onClick = { paymentMode = mode },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("collect_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = reference,
                        onValueChange = { reference = it.take(64) },
                        label = { Text("Reference / UTR # (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("collect_payment_ref_input")
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it.take(240) },
                        label = { Text("Receipt Notes (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (selectedInvoice != null) {
                TextButton(
                    onClick = {
                        val amountPaise = parseRupeesToPaiseSafe(amountInput)
                        if (amountPaise <= 0L) {
                            errorMessage = "Enter a valid positive amount."
                            return@TextButton
                        }
                        if (amountPaise > selectedInvoice.outstandingPaise) {
                            errorMessage = "Amount exceeds open due (${
                                FinancialCalculator.formatInrPaise(selectedInvoice.outstandingPaise)
                            })."
                            return@TextButton
                        }
                        onSubmit(
                            selectedInvoice,
                            amountPaise,
                            paymentMode,
                            reference.trim().takeIf { it.isNotEmpty() },
                            notes.trim().takeIf { it.isNotEmpty() }
                        )
                    },
                    modifier = Modifier.testTag("collect_payment_confirm_btn")
                ) {
                    Text("Record Payment")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
