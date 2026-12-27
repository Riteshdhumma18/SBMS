package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import com.example.data.model.BusinessProfile
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.IndianStates
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentMode
import com.example.data.model.Product
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstLineInput
import com.example.ui.components.VyaparCard
import com.example.ui.theme.VyaparMonoStyle
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

enum class QuickActionType {
    NONE,
    CREATE_BILL,
    ADD_PRODUCT,
    RECORD_PURCHASE,
    ADD_EXPENSE,
    ADD_CUSTOMER,
    ADD_SUPPLIER
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateBillDialog(
    business: BusinessProfile,
    parties: List<Party>,
    products: List<Product>,
    existingInvoiceCount: Int,
    onDismiss: () -> Unit,
    onSubmit: (Invoice, Map<String, Long>) -> Unit
) {
    val customers = remember(parties) {
        parties.filter { it.parsedPartyType == PartyType.CUSTOMER || it.parsedPartyType == PartyType.BOTH }
    }
    var selectedType by rememberSaveable { mutableStateOf(InvoiceType.TAX_INVOICE) }
    var selectedPartyId by rememberSaveable { mutableStateOf(customers.firstOrNull()?.id.orEmpty()) }
    var partyName by rememberSaveable { mutableStateOf(customers.firstOrNull()?.name ?: "Walk-in Customer") }
    var placeOfSupply by rememberSaveable { mutableStateOf(customers.firstOrNull()?.stateCode ?: business.stateCode) }
    var selectedProductId by rememberSaveable { mutableStateOf(products.firstOrNull()?.id.orEmpty()) }
    var itemName by rememberSaveable { mutableStateOf(products.firstOrNull()?.name ?: "Retail Item") }
    var unitPriceText by rememberSaveable {
        mutableStateOf(
            products.firstOrNull()?.let { paiseToDecimalText(it.sellingPricePaise) } ?: "500"
        )
    }
    var quantityText by rememberSaveable { mutableStateOf("1") }
    var gstSlab by rememberSaveable { mutableIntStateOf(products.firstOrNull()?.gstRatePercent?.toInt() ?: 18) }
    var taxInclusive by rememberSaveable { mutableStateOf(products.firstOrNull()?.taxInclusive ?: false) }
    var paidAmountText by rememberSaveable { mutableStateOf("") }
    var markPaidInFull by rememberSaveable { mutableStateOf(true) }
    var partyExpanded by remember { mutableStateOf(false) }
    var productExpanded by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val qtyDecimal = quantityText.toBigDecimalOrNull() ?: BigDecimal.ONE
    val priceDecimal = unitPriceText.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val effectiveGstSlab = if (!business.gstRegistered || selectedType == InvoiceType.BILL_OF_SUPPLY) 0 else gstSlab

    val gstBreakdown = remember(itemName, qtyDecimal, priceDecimal, effectiveGstSlab, taxInclusive, placeOfSupply, business) {
        GstCalculator.calculateLineItem(
            input = GstLineInput(
                description = itemName.ifBlank { "Item" },
                quantity = qtyDecimal.max(BigDecimal.ZERO),
                unitPriceRupees = priceDecimal.max(BigDecimal.ZERO),
                gstRatePercent = effectiveGstSlab,
                taxInclusive = taxInclusive
            ),
            supplierStateCode = business.stateCode,
            placeOfSupplyStateCode = placeOfSupply,
            isCompositionScheme = business.compositionScheme
        )
    }

    val computedPaidPaise = if (markPaidInFull) {
        gstBreakdown.lineTotalPaise
    } else {
        rupeesTextToPaise(paidAmountText).coerceIn(0L, gstBreakdown.lineTotalPaise)
    }
    val computedStatus = when {
        computedPaidPaise >= gstBreakdown.lineTotalPaise && gstBreakdown.lineTotalPaise > 0L -> InvoiceStatus.PAID
        computedPaidPaise > 0L -> InvoiceStatus.PARTIALLY_PAID
        else -> InvoiceStatus.ISSUED
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New Bill") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        InvoiceType.TAX_INVOICE,
                        InvoiceType.POS_RECEIPT,
                        InvoiceType.BILL_OF_SUPPLY,
                        InvoiceType.CREDIT_NOTE
                    ).forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.label) }
                        )
                    }
                }

                if (customers.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = partyExpanded,
                        onExpandedChange = { partyExpanded = !partyExpanded }
                    ) {
                        OutlinedTextField(
                            value = partyName,
                            onValueChange = {
                                partyName = it
                                selectedPartyId = ""
                            },
                            label = { Text("Customer") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = partyExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryEditable)
                                .fillMaxWidth(),
                            singleLine = true
                        )
                        ExposedDropdownMenu(
                            expanded = partyExpanded,
                            onDismissRequest = { partyExpanded = false }
                        ) {
                            customers.forEach { customer ->
                                DropdownMenuItem(
                                    text = { Text("${customer.name} (${customer.stateName})") },
                                    onClick = {
                                        selectedPartyId = customer.id
                                        partyName = customer.name
                                        placeOfSupply = customer.stateCode
                                        partyExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = partyName,
                        onValueChange = { partyName = it },
                        label = { Text("Customer Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (products.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ExposedDropdownMenuBox(
                            expanded = productExpanded,
                            onExpandedChange = { productExpanded = !productExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = itemName,
                                onValueChange = {
                                    itemName = it
                                    selectedProductId = ""
                                },
                                label = { Text("Product / Service") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productExpanded) },
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryEditable)
                                    .fillMaxWidth(),
                                singleLine = true
                            )
                            ExposedDropdownMenu(
                                expanded = productExpanded,
                                onDismissRequest = { productExpanded = false }
                            ) {
                                products.filter { it.isVisibleActive }.forEach { prod ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("${prod.name} (${FinancialCalculator.formatInrPaise(prod.effectiveSellingPricePaise)})")
                                        },
                                        onClick = {
                                            selectedProductId = prod.id
                                            itemName = prod.name
                                            unitPriceText = paiseToDecimalText(prod.effectiveSellingPricePaise)
                                            gstSlab = prod.gstRatePercent.toInt()
                                            taxInclusive = prod.taxInclusive
                                            productExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { showBarcodeScanner = true },
                            modifier = Modifier.testTag("bill_scan_barcode_btn")
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode for bill item")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = itemName,
                        onValueChange = { itemName = it },
                        label = { Text("Item / Service Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text("Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.4f)
                    )
                    OutlinedTextField(
                        value = unitPriceText,
                        onValueChange = { unitPriceText = it },
                        label = { Text("Rate (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }

                if (business.gstRegistered && selectedType != InvoiceType.BILL_OF_SUPPLY) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GstCalculator.SUPPORTED_GST_SLABS.forEach { slab ->
                            FilterChip(
                                selected = gstSlab == slab,
                                onClick = { gstSlab = slab },
                                label = { Text("$slab%") }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Received full payment", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = markPaidInFull, onCheckedChange = { markPaidInFull = it })
                }

                if (!markPaidInFull) {
                    OutlinedTextField(
                        value = paidAmountText,
                        onValueChange = { paidAmountText = it },
                        label = { Text("Paid Amount (₹) — 0 for Credit") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Taxable", style = MaterialTheme.typography.bodySmall)
                        Text(
                            FinancialCalculator.formatInrPaise(gstBreakdown.taxableAmountPaise),
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(gstBreakdown.supplyType.label, style = MaterialTheme.typography.bodySmall)
                        Text(
                            FinancialCalculator.formatInrPaise(gstBreakdown.totalGstPaise),
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Grand Total", style = MaterialTheme.typography.titleSmall)
                        Text(
                            FinancialCalculator.formatInrPaise(gstBreakdown.lineTotalPaise),
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                validationError?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedParty = partyName.trim()
                    val qtyMillis = (qtyDecimal.toDouble() * 1000.0).roundToLong()
                    if (trimmedParty.isEmpty()) {
                        validationError = "Enter a customer name."
                        return@Button
                    }
                    if (qtyMillis <= 0L || gstBreakdown.lineTotalPaise <= 0L) {
                        validationError = "Quantity and rate must be greater than zero."
                        return@Button
                    }
                    val prefix = if (selectedType == InvoiceType.CREDIT_NOTE) "CN" else business.invoicePrefix.ifBlank { "INV" }
                    val seq = (existingInvoiceCount + 1).toString().padStart(3, '0')
                    val now = System.currentTimeMillis()
                    val invoice = Invoice(
                        invoiceNumber = "$prefix-$seq",
                        invoiceType = selectedType.name,
                        partyId = selectedPartyId,
                        partyName = trimmedParty,
                        placeOfSupplyStateCode = placeOfSupply,
                        supplyType = gstBreakdown.supplyType.name,
                        status = computedStatus.name,
                        taxableTotalPaise = gstBreakdown.taxableAmountPaise,
                        cgstTotalPaise = gstBreakdown.cgstPaise,
                        sgstTotalPaise = gstBreakdown.sgstPaise,
                        igstTotalPaise = gstBreakdown.igstPaise,
                        cessTotalPaise = gstBreakdown.cessPaise,
                        grandTotalPaise = gstBreakdown.lineTotalPaise,
                        paidAmountPaise = computedPaidPaise,
                        itemCount = 1L,
                        invoiceDateMillis = now,
                        lineItems = listOf(
                            InvoiceLineRecord(
                                productId = selectedProductId,
                                productName = itemName.trim().ifBlank { "Item" },
                                quantityMillis = qtyMillis,
                                taxablePaise = gstBreakdown.taxableAmountPaise,
                                gstPaise = gstBreakdown.totalGstPaise
                            )
                        )
                    )
                    val stockDelta = if (selectedProductId.isNotBlank()) {
                        val sign = if (selectedType == InvoiceType.CREDIT_NOTE) 1L else -1L
                        mapOf(selectedProductId to sign * qtyMillis)
                    } else {
                        emptyMap()
                    }
                    onSubmit(invoice, stockDelta)
                },
                modifier = Modifier.testTag("dialog_create_bill_submit")
            ) {
                Text("Save Bill")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showBarcodeScanner) {
        CameraBarcodeScannerDialog(
            title = "Scan Item for Bill",
            onDismiss = { showBarcodeScanner = false },
            onBarcodeDetected = { code ->
                showBarcodeScanner = false
                val matched = products.firstOrNull {
                    it.isVisibleActive && (it.barcode.equals(code, ignoreCase = true) || it.sku.equals(code, ignoreCase = true))
                }
                if (matched != null) {
                    selectedProductId = matched.id
                    itemName = matched.name
                    unitPriceText = paiseToDecimalText(matched.effectiveSellingPricePaise)
                    gstSlab = matched.gstRatePercent.toInt()
                    taxInclusive = matched.taxInclusive
                    validationError = null
                } else {
                    validationError = "No active product matches barcode '$code'."
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordPurchaseDialog(
    business: BusinessProfile,
    parties: List<Party>,
    products: List<Product>,
    existingCount: Int,
    onDismiss: () -> Unit,
    onSubmit: (Invoice, Map<String, Long>) -> Unit
) {
    val suppliers = remember(parties) {
        parties.filter { it.parsedPartyType == PartyType.SUPPLIER || it.parsedPartyType == PartyType.BOTH }
    }
    var docType by rememberSaveable { mutableStateOf(InvoiceType.PURCHASE_BILL) }
    var selectedSupplierId by rememberSaveable { mutableStateOf(suppliers.firstOrNull()?.id.orEmpty()) }
    var supplierName by rememberSaveable { mutableStateOf(suppliers.firstOrNull()?.name ?: "Wholesale Vendor") }
    var supplierStateCode by rememberSaveable { mutableStateOf(suppliers.firstOrNull()?.stateCode ?: business.stateCode) }
    var selectedProductId by rememberSaveable { mutableStateOf(products.firstOrNull()?.id.orEmpty()) }
    var itemName by rememberSaveable { mutableStateOf(products.firstOrNull()?.name ?: "Stock Purchase") }
    var qtyText by rememberSaveable { mutableStateOf("10") }
    var costText by rememberSaveable {
        mutableStateOf(products.firstOrNull()?.let { paiseToDecimalText(it.purchasePricePaise) } ?: "250")
    }
    var gstSlab by rememberSaveable { mutableIntStateOf(products.firstOrNull()?.gstRatePercent?.toInt() ?: 18) }
    var billNumber by rememberSaveable { mutableStateOf("PUR-${(existingCount + 1).toString().padStart(3, '0')}") }
    var paidInFull by rememberSaveable { mutableStateOf(false) }
    var paidText by rememberSaveable { mutableStateOf("0") }
    var supplierExpanded by remember { mutableStateOf(false) }
    var productExpanded by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val breakdown = remember(itemName, qtyText, costText, gstSlab, supplierStateCode, business) {
        GstCalculator.calculateLineItem(
            input = GstLineInput(
                description = itemName.ifBlank { "Purchase" },
                quantity = (qtyText.toBigDecimalOrNull() ?: BigDecimal.ONE).max(BigDecimal.ZERO),
                unitPriceRupees = (costText.toBigDecimalOrNull() ?: BigDecimal.ZERO).max(BigDecimal.ZERO),
                gstRatePercent = if (business.gstRegistered) gstSlab else 0,
                taxInclusive = false
            ),
            supplierStateCode = supplierStateCode,
            placeOfSupplyStateCode = business.stateCode,
            isCompositionScheme = false
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (docType == InvoiceType.DEBIT_NOTE) "Purchase Return (Debit Note)" else "Record Purchase Bill") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = docType == InvoiceType.PURCHASE_BILL,
                        onClick = { docType = InvoiceType.PURCHASE_BILL },
                        label = { Text("Purchase Inward (+)") }
                    )
                    FilterChip(
                        selected = docType == InvoiceType.DEBIT_NOTE,
                        onClick = { docType = InvoiceType.DEBIT_NOTE },
                        label = { Text("Purchase Return (-)") }
                    )
                }
                OutlinedTextField(
                    value = billNumber,
                    onValueChange = { billNumber = it },
                    label = { Text("Vendor Bill No.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (suppliers.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = supplierExpanded,
                        onExpandedChange = { supplierExpanded = !supplierExpanded }
                    ) {
                        OutlinedTextField(
                            value = supplierName,
                            onValueChange = {
                                supplierName = it
                                selectedSupplierId = ""
                            },
                            label = { Text("Supplier") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supplierExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryEditable)
                                .fillMaxWidth(),
                            singleLine = true
                        )
                        ExposedDropdownMenu(
                            expanded = supplierExpanded,
                            onDismissRequest = { supplierExpanded = false }
                        ) {
                            suppliers.forEach { sup ->
                                DropdownMenuItem(
                                    text = { Text("${sup.name} (${sup.stateName})") },
                                    onClick = {
                                        selectedSupplierId = sup.id
                                        supplierName = sup.name
                                        supplierStateCode = sup.stateCode
                                        supplierExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = supplierName,
                        onValueChange = { supplierName = it },
                        label = { Text("Supplier Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (products.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ExposedDropdownMenuBox(
                            expanded = productExpanded,
                            onExpandedChange = { productExpanded = !productExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = itemName,
                                onValueChange = {
                                    itemName = it
                                    selectedProductId = ""
                                },
                                label = { Text("Product") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productExpanded) },
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryEditable)
                                    .fillMaxWidth(),
                                singleLine = true
                            )
                            ExposedDropdownMenu(
                                expanded = productExpanded,
                                onDismissRequest = { productExpanded = false }
                            ) {
                                products.filter { it.isVisibleActive }.forEach { prod ->
                                    DropdownMenuItem(
                                        text = { Text("${prod.name} (Stock: ${prod.stockQuantityMillis / 1000L})") },
                                        onClick = {
                                            selectedProductId = prod.id
                                            itemName = prod.name
                                            costText = paiseToDecimalText(prod.purchasePricePaise)
                                            gstSlab = prod.gstRatePercent.toInt()
                                            productExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { showBarcodeScanner = true },
                            modifier = Modifier.testTag("purchase_scan_barcode_btn")
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode for purchase")
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.4f)
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("Unit Cost (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GstCalculator.SUPPORTED_GST_SLABS.forEach { slab ->
                        FilterChip(
                            selected = gstSlab == slab,
                            onClick = { gstSlab = slab },
                            label = { Text("$slab% ITC") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Paid supplier in full", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = paidInFull, onCheckedChange = { paidInFull = it })
                }
                if (!paidInFull) {
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = it },
                        label = { Text("Advance Paid (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Bill Total: ${FinancialCalculator.formatInrPaise(breakdown.lineTotalPaise)} (ITC ${FinancialCalculator.formatInrPaise(breakdown.totalGstPaise)})",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                    )
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qtyMillis = ((qtyText.toDoubleOrNull() ?: 0.0) * 1000.0).roundToLong()
                    if (supplierName.trim().isEmpty() || qtyMillis <= 0L || breakdown.lineTotalPaise <= 0L) {
                        errorMsg = "Enter valid supplier, quantity, and cost."
                        return@Button
                    }
                    val paidPaise = if (paidInFull) {
                        breakdown.lineTotalPaise
                    } else {
                        rupeesTextToPaise(paidText).coerceIn(0L, breakdown.lineTotalPaise)
                    }
                    val status = when {
                        paidPaise >= breakdown.lineTotalPaise -> InvoiceStatus.PAID
                        paidPaise > 0L -> InvoiceStatus.PARTIALLY_PAID
                        else -> InvoiceStatus.ISSUED
                    }
                    val invoice = Invoice(
                        invoiceNumber = billNumber.trim().ifBlank {
                            if (docType == InvoiceType.DEBIT_NOTE) "DN-${existingCount + 1}" else "PUR-${existingCount + 1}"
                        },
                        invoiceType = docType.name,
                        partyId = selectedSupplierId,
                        partyName = supplierName.trim(),
                        placeOfSupplyStateCode = business.stateCode,
                        supplyType = breakdown.supplyType.name,
                        status = status.name,
                        taxableTotalPaise = breakdown.taxableAmountPaise,
                        cgstTotalPaise = breakdown.cgstPaise,
                        sgstTotalPaise = breakdown.sgstPaise,
                        igstTotalPaise = breakdown.igstPaise,
                        cessTotalPaise = breakdown.cessPaise,
                        grandTotalPaise = breakdown.lineTotalPaise,
                        paidAmountPaise = paidPaise,
                        itemCount = 1L,
                        invoiceDateMillis = System.currentTimeMillis(),
                        lineItems = listOf(
                            InvoiceLineRecord(
                                productId = selectedProductId,
                                productName = itemName.trim().ifBlank { "Stock" },
                                quantityMillis = qtyMillis,
                                taxablePaise = breakdown.taxableAmountPaise,
                                gstPaise = breakdown.totalGstPaise
                            )
                        )
                    )
                    val sign = if (docType == InvoiceType.DEBIT_NOTE) -1L else 1L
                    val delta = if (selectedProductId.isNotBlank()) mapOf(selectedProductId to sign * qtyMillis) else emptyMap()
                    onSubmit(invoice, delta)
                },
                modifier = Modifier.testTag("dialog_record_purchase_submit")
            ) {
                Text(if (docType == InvoiceType.DEBIT_NOTE) "Save Return" else "Save Purchase")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showBarcodeScanner) {
        CameraBarcodeScannerDialog(
            title = "Scan Product for Purchase",
            onDismiss = { showBarcodeScanner = false },
            onBarcodeDetected = { code ->
                showBarcodeScanner = false
                val matched = products.firstOrNull {
                    it.isVisibleActive && (it.barcode.equals(code, ignoreCase = true) || it.sku.equals(code, ignoreCase = true))
                }
                if (matched != null) {
                    selectedProductId = matched.id
                    itemName = matched.name
                    costText = paiseToDecimalText(matched.purchasePricePaise)
                    gstSlab = matched.gstRatePercent.toInt()
                    errorMsg = null
                } else {
                    errorMsg = "No active product matches barcode '$code'."
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddExpenseDialog(
    onDismiss: () -> Unit,
    onSubmit: (Expense) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var itcText by rememberSaveable { mutableStateOf("0") }
    var vendorName by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(ExpenseCategory.UTILITIES) }
    var paymentMode by rememberSaveable { mutableStateOf(PaymentMode.UPI) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Operating Expense") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Expense Title (e.g. Shop Rent)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = itcText,
                        onValueChange = { itcText = it },
                        label = { Text("GST ITC (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = vendorName,
                    onValueChange = { vendorName = it },
                    label = { Text("Payee / Vendor (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Category", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExpenseCategory.primarySelectable.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                Text("Payment Mode", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaymentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = paymentMode == mode,
                            onClick = { paymentMode = mode },
                            label = { Text(mode.label) }
                        )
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
                    val amountPaise = rupeesTextToPaise(amountText)
                    if (title.trim().isEmpty() || amountPaise <= 0L) {
                        errorMsg = "Enter expense title and amount greater than 0."
                        return@Button
                    }
                    onSubmit(
                        Expense(
                            title = title.trim(),
                            category = category.name,
                            amountPaise = amountPaise,
                            gstInputCreditPaise = rupeesTextToPaise(itcText),
                            paymentMode = paymentMode.name,
                            vendorName = vendorName.trim().ifBlank { null },
                            expenseDateMillis = System.currentTimeMillis()
                        )
                    )
                },
                modifier = Modifier.testTag("dialog_add_expense_submit")
            ) {
                Text("Save Expense")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddPartyDialog(
    defaultType: PartyType = PartyType.CUSTOMER,
    defaultStateCode: String,
    onDismiss: () -> Unit,
    onSubmit: (Party) -> Unit
) {
    var partyType by rememberSaveable { mutableStateOf(defaultType) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var gstin by rememberSaveable { mutableStateOf("") }
    var stateCode by rememberSaveable { mutableStateOf(defaultStateCode) }
    var stateExpanded by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val selectedState = IndianStates.findByCode(stateCode) ?: IndianStates.all.first()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (partyType == PartyType.SUPPLIER) "Add Supplier" else "Add Customer / Party") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PartyType.entries.forEach { type ->
                        FilterChip(
                            selected = partyType == type,
                            onClick = { partyType = type },
                            label = { Text(type.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Business / Party Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number (optional)") },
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
                    label = { Text("GSTIN (15-char, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = stateExpanded,
                    onExpandedChange = { stateExpanded = !stateExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedState.name} (${selectedState.code})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("State") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = stateExpanded,
                        onDismissRequest = { stateExpanded = false }
                    ) {
                        IndianStates.all.forEach { state ->
                            DropdownMenuItem(
                                text = { Text("${state.name} (${state.code})") },
                                onClick = {
                                    stateCode = state.code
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
                        errorMsg = "Party name is required."
                        return@Button
                    }
                    val gstinCheck = GstCalculator.validateGstin(gstin)
                    if (!gstinCheck.isValid) {
                        errorMsg = gstinCheck.errorMessage
                        return@Button
                    }
                    onSubmit(
                        Party(
                            name = trimmed,
                            partyType = partyType.name,
                            gstin = gstinCheck.normalizedGstin.ifBlank { null },
                            stateCode = selectedState.code,
                            stateName = selectedState.name,
                            phone = phone.trim().ifBlank { null }
                        )
                    )
                },
                modifier = Modifier.testTag("dialog_add_party_submit")
            ) {
                Text("Save Party")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun rupeesTextToPaise(text: String): Long {
    val dec = text.trim().toBigDecimalOrNull() ?: return 0L
    return dec.max(BigDecimal.ZERO)
        .multiply(BigDecimal(100))
        .setScale(0, RoundingMode.HALF_UP)
        .min(BigDecimal.valueOf(Long.MAX_VALUE))
        .toLong()
}

private fun paiseToDecimalText(paise: Long): String {
    if (paise <= 0L) return ""
    val bd = BigDecimal(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP).stripTrailingZeros()
    return bd.toPlainString()
}
