package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.IndianStates
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TaxSupplyCategory
import com.example.domain.tax.GstCalculator
import com.example.ui.theme.LocalVyaparColors
import java.math.BigDecimal
import java.math.RoundingMode

data class PosCartItem(
    val lineKey: String,
    val productId: String,
    val productName: String,
    val sku: String,
    val hsnSacCode: String,
    val unit: String,
    val availableStockMillis: Long,
    val quantityMillis: Long,
    val unitPricePaise: Long,
    val gstRatePercent: Int,
    val taxInclusive: Boolean,
    val discountPercent: Double = 0.0,
    val discountPaise: Long = 0L,
    val supplyCategory: TaxSupplyCategory = TaxSupplyCategory.TAXABLE
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosQuickCustomerDialog(
    defaultStateCode: String,
    onDismiss: () -> Unit,
    onSubmit: (Party) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var gstin by rememberSaveable { mutableStateOf("") }
    var stateCode by rememberSaveable { mutableStateOf(defaultStateCode) }
    var stateExpanded by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val selectedState = IndianStates.findByCode(stateCode) ?: IndianStates.all.first()
    val gstinValidation = remember(gstin) { GstCalculator.validateGstin(gstin) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Customer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Customer / Business Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_new_customer_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Mobile Number (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gstin,
                    onValueChange = { raw ->
                        gstin = raw.uppercase()
                        val check = GstCalculator.validateGstin(gstin)
                        if (check.isValid && check.stateCode != null) {
                            stateCode = check.stateCode
                        }
                    },
                    label = { Text("Customer GSTIN (15-char, optional)") },
                    singleLine = true,
                    isError = gstin.isNotBlank() && !gstinValidation.isValid,
                    supportingText = {
                        when {
                            gstin.isNotBlank() && !gstinValidation.isValid -> Text(gstinValidation.errorMessage.orEmpty())
                            gstin.isNotBlank() && !gstinValidation.isChecksumValid -> Text(gstinValidation.checksumWarning.orEmpty())
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_new_customer_gstin_input")
                )
                ExposedDropdownMenuBox(
                    expanded = stateExpanded,
                    onExpandedChange = { stateExpanded = !stateExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedState.name} (${selectedState.code})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Place of Supply State") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = stateExpanded,
                        onDismissRequest = { stateExpanded = false }
                    ) {
                        IndianStates.all.forEach { st ->
                            DropdownMenuItem(
                                text = { Text("${st.name} (${st.code})") },
                                onClick = {
                                    stateCode = st.code
                                    stateExpanded = false
                                }
                            )
                        }
                    }
                }
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        errorMsg = "Enter customer name."
                        return@Button
                    }
                    if (!gstinValidation.isValid) {
                        errorMsg = gstinValidation.errorMessage
                        return@Button
                    }
                    onSubmit(
                        Party(
                            name = trimmed,
                            partyType = PartyType.CUSTOMER.name,
                            gstin = gstinValidation.normalizedGstin.ifBlank { null },
                            stateCode = selectedState.code,
                            stateName = selectedState.name,
                            phone = phone.trim().ifBlank { null }
                        )
                    )
                },
                modifier = Modifier.testTag("pos_new_customer_submit")
            ) {
                Text("Add & Select")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosCartLineConfigDialog(
    item: PosCartItem,
    gstRegistered: Boolean,
    isBillOfSupply: Boolean,
    onDismiss: () -> Unit,
    onSave: (PosCartItem) -> Unit,
    onRemove: () -> Unit
) {
    var qtyText by remember(item.lineKey) {
        mutableStateOf(
            BigDecimal(item.quantityMillis).divide(BigDecimal(1000), 3, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString()
        )
    }
    var rateText by remember(item.lineKey) {
        mutableStateOf(
            BigDecimal(item.unitPricePaise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString()
        )
    }
    var discPctText by remember(item.lineKey) {
        mutableStateOf(if (item.discountPercent > 0.0) item.discountPercent.toString() else "")
    }
    var discFlatText by remember(item.lineKey) {
        mutableStateOf(
            if (item.discountPaise > 0L) {
                BigDecimal(item.discountPaise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
            } else ""
        )
    }
    var hsnText by remember(item.lineKey) { mutableStateOf(item.hsnSacCode) }
    var gstRate by remember(item.lineKey) { mutableIntStateOf(item.gstRatePercent) }
    var taxInclusive by remember(item.lineKey) { mutableStateOf(item.taxInclusive) }
    var supplyCategory by remember(item.lineKey) { mutableStateOf(item.supplyCategory) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Line • ${item.productName}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Qty (${item.unit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.45f)
                    )
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { rateText = it },
                        label = { Text("Unit Rate (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.55f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = discPctText,
                        onValueChange = { discPctText = it },
                        label = { Text("Discount %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = discFlatText,
                        onValueChange = { discFlatText = it },
                        label = { Text("Flat Disc (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = hsnText,
                    onValueChange = { hsnText = it.take(12) },
                    label = { Text("HSN / SAC Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Tax Treatment", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaxSupplyCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = supplyCategory == cat,
                            onClick = { supplyCategory = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }

                if (gstRegistered && !isBillOfSupply && supplyCategory == TaxSupplyCategory.TAXABLE) {
                    Text("GST Slab", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GstCalculator.SUPPORTED_GST_SLABS.forEach { slab ->
                            FilterChip(
                                selected = gstRate == slab,
                                onClick = { gstRate = slab },
                                label = { Text("$slab%") }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Price includes GST", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = taxInclusive, onCheckedChange = { taxInclusive = it })
                    }
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qtyMillis = (qtyText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO)
                        .multiply(BigDecimal(1000))
                        .setScale(0, RoundingMode.HALF_UP)
                        .toLong()
                    val ratePaise = (rateText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO)
                        .multiply(BigDecimal(100))
                        .setScale(0, RoundingMode.HALF_UP)
                        .toLong()
                    if (qtyMillis <= 0L || ratePaise < 0L) {
                        errorMsg = "Quantity must be greater than zero."
                        return@Button
                    }
                    val pct = (discPctText.trim().toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                    val flatPaise = (discFlatText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO)
                        .max(BigDecimal.ZERO)
                        .multiply(BigDecimal(100))
                        .setScale(0, RoundingMode.HALF_UP)
                        .toLong()
                    onSave(
                        item.copy(
                            quantityMillis = qtyMillis,
                            unitPricePaise = ratePaise,
                            discountPercent = pct,
                            discountPaise = flatPaise,
                            hsnSacCode = hsnText.trim(),
                            gstRatePercent = if (supplyCategory == TaxSupplyCategory.TAXABLE) gstRate else 0,
                            taxInclusive = taxInclusive,
                            supplyCategory = supplyCategory
                        )
                    )
                }
            ) { Text("Update Item") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRemove) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun PosFinalizedReceiptDialog(
    invoiceNumber: String,
    isDraft: Boolean,
    onPrint: () -> Unit,
    onSharePdf: () -> Unit,
    onSavePdf: () -> Unit,
    onViewDetails: () -> Unit,
    onNewBill: () -> Unit,
    onDoneToSales: () -> Unit
) {
    val semantic = LocalVyaparColors.current
    AlertDialog(
        onDismissRequest = onNewBill,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Saved",
                    tint = semantic.profit
                )
                Text(if (isDraft) "Draft Saved • $invoiceNumber" else "Invoice Finalized • $invoiceNumber")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isDraft) {
                        "Draft saved without affecting stock, cash, or GST totals. Resume anytime from Sales > Drafts."
                    } else {
                        "Invoice finalized with atomic stock deduction, payment ledger entry, and immutable audit log."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onPrint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_result_print_btn")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = "Print", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Print GST Invoice")
                }
                OutlinedButton(
                    onClick = onSharePdf,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_result_share_pdf_btn")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share PDF", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Share Invoice PDF")
                }
                OutlinedButton(
                    onClick = onSavePdf,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_result_save_pdf_btn")
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Save PDF", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Save PDF Copy")
                }
                TextButton(
                    onClick = onViewDetails,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Full Invoice Details")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onNewBill,
                modifier = Modifier.testTag("pos_result_new_bill_btn")
            ) {
                Text("New Bill")
            }
        },
        dismissButton = {
            TextButton(onClick = onDoneToSales) { Text("Go to Sales") }
        }
    )
}
