package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentMode
import com.example.data.model.Product
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.purchase.PurchaseDomainEngine
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstLineInput
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private data class PurchaseDraftLine(
    val id: String = UUID.randomUUID().toString(),
    val productId: String,
    val productName: String,
    val sku: String,
    val hsnSacCode: String,
    val unit: String,
    val quantityText: String = "1",
    val unitPriceText: String,
    val discountPctText: String = "0",
    val gstRatePercent: Int = 18
)

private enum class PurchasePayMode(val label: String) {
    FULL("Full Paid"),
    PARTIAL("Partial"),
    CREDIT("Credit")
}

private fun parseDecSafe(raw: String): BigDecimal =
    raw.trim().replace(",", "").toBigDecimalOrNull()?.coerceAtLeast(BigDecimal.ZERO) ?: BigDecimal.ZERO

private fun paiseToRupeesStr(paise: Long): String =
    BigDecimal(paise.coerceAtLeast(0L)).movePointLeft(2).stripTrailingZeros().toPlainString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseEntryScreen(
    mode: String,
    convertFromPoId: String?,
    preselectedSupplierId: String?,
    dashboardState: UiState<WorkspaceDashboardData>,
    mutationState: MutationState,
    onSaveOrFinalize: (
        invoice: Invoice,
        idempotencyKey: String,
        convertFromPoId: String?,
        onSuccess: (String, String) -> Unit
    ) -> Unit,
    onQuickAddSupplier: () -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onExitBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOrder = mode.equals(InvoiceType.PURCHASE_ORDER.name, ignoreCase = true)
    val sessionIdempotencyKey = remember(mode, convertFromPoId) { UUID.randomUUID().toString() }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Preparing purchase form...")
            is UiState.Error -> VyaparErrorState(message = dashboardState.message)
            is UiState.Empty -> VyaparEmptyState(
                icon = Icons.Outlined.Add,
                title = dashboardState.title,
                message = dashboardState.message
            )
            is UiState.Success -> {
                val data = dashboardState.data
                val business = data.activeBusiness
                if (business == null) {
                    VyaparEmptyState(
                        icon = Icons.Outlined.Add,
                        title = "No business workspace",
                        message = "Create or select a business before recording purchases."
                    )
                    return@Box
                }

                val semantic = LocalVyaparColors.current
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
                val activeSuppliers = remember(data.snapshot.parties) {
                    data.snapshot.parties.filter { it.isSupplierAccount && !it.archived }
                }
                val activeProducts = remember(data.snapshot.products) {
                    data.snapshot.products.filter { it.isVisibleActive }
                }
                val sourcePo = remember(convertFromPoId, data.snapshot.invoices) {
                    convertFromPoId?.let { id -> data.snapshot.invoices.firstOrNull { it.id == id } }
                }

                var initialized by remember(convertFromPoId, preselectedSupplierId) { mutableStateOf(false) }
                var selectedSupplierId by remember { mutableStateOf("") }
                var supplierInvoiceNumber by remember { mutableStateOf("") }
                var invoiceDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
                var paymentTerms by remember { mutableStateOf("Net 30 Days") }
                var invoiceDiscountInput by remember { mutableStateOf("") }
                var itcEligible by remember { mutableStateOf(true) }
                var payMode by remember { mutableStateOf(PurchasePayMode.CREDIT) }
                var paidAmountInput by remember { mutableStateOf("") }
                var paymentMethod by remember { mutableStateOf(PaymentMode.BANK_TRANSFER) }
                var notes by remember { mutableStateOf("") }
                val lines = remember { mutableStateListOf<PurchaseDraftLine>() }

                var supplierExpanded by remember { mutableStateOf(false) }
                var termsExpanded by remember { mutableStateOf(false) }
                var showDatePicker by remember { mutableStateOf(false) }
                var showProductPicker by remember { mutableStateOf(false) }
                var productSearch by remember { mutableStateOf("") }

                LaunchedEffect(sourcePo?.id, preselectedSupplierId, activeSuppliers.size) {
                    if (!initialized) {
                        if (sourcePo != null) {
                            selectedSupplierId = sourcePo.partyId
                            paymentTerms = sourcePo.paymentTerms ?: "Net 30 Days"
                            itcEligible = sourcePo.itcEligible
                            notes = sourcePo.notes.orEmpty()
                            lines.clear()
                            sourcePo.lineItems.forEach { l ->
                                lines.add(
                                    PurchaseDraftLine(
                                        productId = l.productId,
                                        productName = l.productName,
                                        sku = l.sku,
                                        hsnSacCode = l.hsnSacCode,
                                        unit = l.unit,
                                        quantityText = BigDecimal(l.quantityMillis).movePointLeft(3).stripTrailingZeros().toPlainString(),
                                        unitPriceText = paiseToRupeesStr(l.unitPricePaise),
                                        discountPctText = if (l.discountPercent > 0.0) l.discountPercent.toString() else "0",
                                        gstRatePercent = l.gstRatePercent
                                    )
                                )
                            }
                            initialized = true
                        } else if (!preselectedSupplierId.isNullOrBlank()) {
                            selectedSupplierId = preselectedSupplierId
                            activeSuppliers.firstOrNull { it.id == preselectedSupplierId }?.paymentTerms?.let {
                                paymentTerms = it
                            }
                            initialized = true
                        } else if (activeSuppliers.isNotEmpty() && selectedSupplierId.isEmpty()) {
                            selectedSupplierId = activeSuppliers.first().id
                            activeSuppliers.first().paymentTerms?.let { paymentTerms = it }
                            initialized = true
                        }
                    }
                }

                val selectedSupplier = activeSuppliers.firstOrNull { it.id == selectedSupplierId }
                val duplicateBill = remember(selectedSupplierId, supplierInvoiceNumber, data.snapshot.invoices, isOrder) {
                    if (isOrder || selectedSupplierId.isBlank() || supplierInvoiceNumber.isBlank()) {
                        null
                    } else {
                        PurchaseDomainEngine.findDuplicateSupplierInvoice(
                            supplierId = selectedSupplierId,
                            supplierInvoiceNumber = supplierInvoiceNumber,
                            existingInvoices = data.snapshot.invoices
                        )
                    }
                }

                val supplierStateCode = selectedSupplier?.stateCode ?: business.stateCode
                val computation = remember(lines.toList(), supplierStateCode, business.stateCode, invoiceDiscountInput) {
                    val inputs = lines.map { line ->
                        GstLineInput(
                            description = line.productName,
                            hsnSacCode = line.hsnSacCode,
                            quantity = parseDecSafe(line.quantityText),
                            unitPriceRupees = parseDecSafe(line.unitPriceText),
                            discountPercent = parseDecSafe(line.discountPctText).coerceAtMost(BigDecimal("100")),
                            gstRatePercent = line.gstRatePercent,
                            productId = line.productId,
                            sku = line.sku,
                            unit = line.unit
                        )
                    }
                    GstCalculator.summarizeInvoice(
                        lines = inputs,
                        supplierStateCode = supplierStateCode,
                        placeOfSupplyStateCode = business.stateCode,
                        invoiceDiscountRupees = parseDecSafe(invoiceDiscountInput)
                    )
                }

                val isSubmitting = mutationState is MutationState.InProgress

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (sourcePo != null) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Converting Purchase Order ${sourcePo.invoiceNumber} into a finalized Purchase Bill.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    // Supplier & Document header
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isOrder) "Purchase Order Details" else "Purchase Invoice Details",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    TextButton(
                                        onClick = onQuickAddSupplier,
                                        modifier = Modifier.testTag("purchase_entry_add_supplier_btn")
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text("Supplier")
                                    }
                                }

                                ExposedDropdownMenuBox(
                                    expanded = supplierExpanded,
                                    onExpandedChange = { supplierExpanded = !supplierExpanded }
                                ) {
                                    OutlinedTextField(
                                        value = selectedSupplier?.let { "${it.name} (${it.stateCode})" } ?: "Select supplier",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Supplier *") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(supplierExpanded) },
                                        modifier = Modifier
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                            .testTag("purchase_entry_supplier_dropdown")
                                    )
                                    ExposedDropdownMenu(
                                        expanded = supplierExpanded,
                                        onDismissRequest = { supplierExpanded = false }
                                    ) {
                                        activeSuppliers.forEach { sup ->
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(sup.name)
                                                        Text(
                                                            "${sup.stateName} (${sup.stateCode})${sup.gstin?.let { " • $it" }.orEmpty()}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    selectedSupplierId = sup.id
                                                    sup.paymentTerms?.let { paymentTerms = it }
                                                    supplierExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                if (!isOrder) {
                                    OutlinedTextField(
                                        value = supplierInvoiceNumber,
                                        onValueChange = { supplierInvoiceNumber = it.take(40) },
                                        label = { Text("Supplier Invoice Number *") },
                                        singleLine = true,
                                        isError = duplicateBill != null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("purchase_entry_supplier_inv_input")
                                    )
                                    if (duplicateBill != null) {
                                        Surface(
                                            color = semantic.lossContainer,
                                            shape = MaterialTheme.shapes.small,
                                            border = BorderStroke(1.dp, semantic.loss.copy(alpha = 0.4f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Outlined.WarningAmber, contentDescription = "Duplicate", tint = semantic.loss, modifier = Modifier.size(18.dp))
                                                Text(
                                                    text = "Duplicate blocked: invoice '${duplicateBill.supplierInvoiceNumber ?: supplierInvoiceNumber}' already recorded as ${duplicateBill.invoiceNumber}.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = semantic.loss
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showDatePicker = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("purchase_entry_date_btn")
                                    ) {
                                        Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text(dateFmt.format(Date(invoiceDateMillis)))
                                    }
                                    ExposedDropdownMenuBox(
                                        expanded = termsExpanded,
                                        onExpandedChange = { termsExpanded = !termsExpanded },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        OutlinedTextField(
                                            value = paymentTerms,
                                            onValueChange = {},
                                            readOnly = true,
                                            singleLine = true,
                                            label = { Text("Terms") },
                                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(termsExpanded) },
                                            modifier = Modifier
                                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                                .fillMaxWidth()
                                        )
                                        ExposedDropdownMenu(
                                            expanded = termsExpanded,
                                            onDismissRequest = { termsExpanded = false }
                                        ) {
                                            Party.PAYMENT_TERMS_OPTIONS.forEach { t ->
                                                DropdownMenuItem(
                                                    text = { Text(t) },
                                                    onClick = {
                                                        paymentTerms = t
                                                        termsExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Line items header
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Products (${lines.size})", style = MaterialTheme.typography.titleMedium)
                            Button(
                                onClick = { showProductPicker = true },
                                modifier = Modifier.testTag("purchase_entry_add_product_btn")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Add Product")
                            }
                        }
                    }

                    if (lines.isEmpty()) {
                        item {
                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "No products added yet. Tap 'Add Product' to add quantities, purchase rates, discounts, and GST.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        itemsIndexed(lines, key = { _, line -> line.id }) { idx, line ->
                            val lineBreak = computation.lines.getOrNull(idx)
                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(line.productName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "GST ${line.gstRatePercent}% • ${line.unit}" +
                                                    (line.hsnSacCode.takeIf { it.isNotBlank() }?.let { " • HSN $it" }.orEmpty()),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { lines.removeAt(idx) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove line")
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = line.quantityText,
                                            onValueChange = { lines[idx] = line.copy(quantityText = it) },
                                            label = { Text("Qty") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(0.8f)
                                        )
                                        OutlinedTextField(
                                            value = line.unitPriceText,
                                            onValueChange = { lines[idx] = line.copy(unitPriceText = it) },
                                            label = { Text("Rate (₹)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1.1f)
                                        )
                                        OutlinedTextField(
                                            value = line.discountPctText,
                                            onValueChange = { lines[idx] = line.copy(discountPctText = it) },
                                            label = { Text("Disc %") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(0.8f)
                                        )
                                    }
                                    if (lineBreak != null) {
                                        Text(
                                            text = "Taxable: ${FinancialCalculator.formatInrPaise(lineBreak.taxableAmountPaise)} • Tax: ${FinancialCalculator.formatInrPaise(lineBreak.totalGstPaise)} • Total: ${FinancialCalculator.formatInrPaise(lineBreak.lineTotalPaise)}",
                                            style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Tax, ITC & Payment panel
                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = invoiceDiscountInput,
                                    onValueChange = { invoiceDiscountInput = it },
                                    label = { Text("Invoice-Level Discount (₹)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Eligible for Input Tax Credit (ITC)", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Records separate entry in ITC ledger on finalization",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = itcEligible,
                                        onCheckedChange = { itcEligible = it },
                                        modifier = Modifier.testTag("purchase_entry_itc_switch")
                                    )
                                }

                                HorizontalDivider()
                                TaxSummaryRow("Supply Type", computation.supplyType.label)
                                TaxSummaryRow("Taxable Value", FinancialCalculator.formatInrPaise(computation.taxableTotalPaise))
                                if (computation.cgstTotalPaise > 0L) TaxSummaryRow("CGST", FinancialCalculator.formatInrPaise(computation.cgstTotalPaise))
                                if (computation.sgstTotalPaise > 0L) TaxSummaryRow("SGST", FinancialCalculator.formatInrPaise(computation.sgstTotalPaise))
                                if (computation.utgstTotalPaise > 0L) TaxSummaryRow("UTGST", FinancialCalculator.formatInrPaise(computation.utgstTotalPaise))
                                if (computation.igstTotalPaise > 0L) TaxSummaryRow("IGST", FinancialCalculator.formatInrPaise(computation.igstTotalPaise))
                                TaxSummaryRow("Grand Total", FinancialCalculator.formatInrPaise(computation.grandTotalPaise), bold = true)

                                if (!isOrder) {
                                    HorizontalDivider()
                                    Text("Payment Status", style = MaterialTheme.typography.titleSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PurchasePayMode.entries.forEach { pm ->
                                            FilterChip(
                                                selected = payMode == pm,
                                                onClick = { payMode = pm },
                                                label = { Text(pm.label) },
                                                modifier = Modifier.testTag("purchase_paymode_${pm.name.lowercase()}")
                                            )
                                        }
                                    }
                                    if (payMode == PurchasePayMode.PARTIAL) {
                                        OutlinedTextField(
                                            value = paidAmountInput,
                                            onValueChange = { paidAmountInput = it },
                                            label = { Text("Amount Paid Now (₹)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (payMode != PurchasePayMode.CREDIT) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf(PaymentMode.BANK_TRANSFER, PaymentMode.UPI, PaymentMode.CASH, PaymentMode.CARD).forEach { m ->
                                                FilterChip(
                                                    selected = paymentMethod == m,
                                                    onClick = { paymentMethod = m },
                                                    label = { Text(if (m == PaymentMode.BANK_TRANSFER) "Bank" else m.label) }
                                                )
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = notes,
                                    onValueChange = { notes = it },
                                    label = { Text("Notes / Remarks") },
                                    minLines = 2,
                                    maxLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    // Submit button
                    item {
                        Button(
                            onClick = {
                                val supplier = selectedSupplier
                                if (supplier == null) {
                                    onNotify("Select or add a supplier first.", true)
                                    return@Button
                                }
                                if (lines.isEmpty()) {
                                    onNotify("Add at least one product line item.", true)
                                    return@Button
                                }
                                if (!isOrder && supplierInvoiceNumber.trim().isEmpty()) {
                                    onNotify("Enter the supplier invoice number.", true)
                                    return@Button
                                }
                                if (duplicateBill != null) {
                                    onNotify("Duplicate supplier invoice number blocked.", true)
                                    return@Button
                                }
                                val lineRecords = computation.lines.map { b ->
                                    InvoiceLineRecord(
                                        productId = b.productId,
                                        productName = b.description,
                                        quantityMillis = b.quantity.movePointRight(3).setScale(0, RoundingMode.HALF_UP).toLong(),
                                        taxablePaise = b.taxableAmountPaise,
                                        gstPaise = b.totalGstPaise,
                                        sku = b.sku,
                                        hsnSacCode = b.hsnSacCode,
                                        unit = b.unit,
                                        unitPricePaise = b.unitPricePaise,
                                        discountPercent = b.discountPercent,
                                        discountPaise = b.discountPaise,
                                        gstRatePercent = b.gstRatePercent,
                                        cgstPaise = b.cgstPaise,
                                        sgstPaise = b.sgstPaise,
                                        utgstPaise = b.utgstPaise,
                                        igstPaise = b.igstPaise,
                                        cessPaise = b.cessPaise,
                                        lineTotalPaise = b.lineTotalPaise,
                                        taxInclusive = b.taxInclusive,
                                        supplyCategory = b.supplyCategory.name
                                    )
                                }
                                val paidPaise = when {
                                    isOrder || payMode == PurchasePayMode.CREDIT -> 0L
                                    payMode == PurchasePayMode.FULL -> computation.grandTotalPaise
                                    else -> parseDecSafe(paidAmountInput).movePointRight(2)
                                        .setScale(0, RoundingMode.HALF_UP).toLong()
                                        .coerceIn(0L, computation.grandTotalPaise)
                                }
                                val status = when {
                                    isOrder -> InvoiceStatus.ISSUED
                                    paidPaise >= computation.grandTotalPaise && computation.grandTotalPaise > 0L -> InvoiceStatus.PAID
                                    paidPaise > 0L -> InvoiceStatus.PARTIALLY_PAID
                                    else -> InvoiceStatus.ISSUED
                                }
                                val dueDays = Party.dueDaysForTerms(paymentTerms)
                                val dueMillis = if (dueDays > 0) invoiceDateMillis + dueDays * 86_400_000L else invoiceDateMillis
                                val doc = Invoice(
                                    invoiceType = if (isOrder) InvoiceType.PURCHASE_ORDER.name else InvoiceType.PURCHASE_BILL.name,
                                    partyId = supplier.id,
                                    partyName = supplier.name,
                                    placeOfSupplyStateCode = business.stateCode,
                                    supplyType = computation.supplyType.name,
                                    status = status.name,
                                    taxableTotalPaise = computation.taxableTotalPaise,
                                    cgstTotalPaise = computation.cgstTotalPaise,
                                    sgstTotalPaise = computation.sgstTotalPaise,
                                    utgstTotalPaise = computation.utgstTotalPaise,
                                    igstTotalPaise = computation.igstTotalPaise,
                                    cessTotalPaise = computation.cessTotalPaise,
                                    discountTotalPaise = computation.discountTotalPaise,
                                    invoiceDiscountPaise = computation.invoiceDiscountPaise,
                                    roundOffPaise = computation.roundOffPaise,
                                    grandTotalPaise = computation.grandTotalPaise,
                                    paidAmountPaise = paidPaise,
                                    itemCount = lineRecords.size.toLong(),
                                    invoiceDateMillis = invoiceDateMillis,
                                    lineItems = lineRecords,
                                    notes = notes.trim().takeIf { it.isNotEmpty() },
                                    businessName = business.name,
                                    businessAddress = business.address,
                                    businessGstin = business.gstin,
                                    customerGstin = supplier.gstin,
                                    paymentMethod = if (isOrder || payMode == PurchasePayMode.CREDIT) PaymentMode.CREDIT.name else paymentMethod.name,
                                    supplierInvoiceNumber = supplierInvoiceNumber.trim().takeIf { it.isNotEmpty() },
                                    purchaseOrderId = sourcePo?.id,
                                    purchaseOrderNumber = sourcePo?.invoiceNumber,
                                    paymentTerms = paymentTerms,
                                    dueDateMillis = dueMillis,
                                    itcEligible = itcEligible,
                                    itcCgstPaise = if (itcEligible) computation.cgstTotalPaise else 0L,
                                    itcSgstPaise = if (itcEligible) computation.sgstTotalPaise else 0L,
                                    itcUtgstPaise = if (itcEligible) computation.utgstTotalPaise else 0L,
                                    itcIgstPaise = if (itcEligible) computation.igstTotalPaise else 0L,
                                    itcCessPaise = if (itcEligible) computation.cessTotalPaise else 0L,
                                    idempotencyKey = sessionIdempotencyKey
                                )
                                onSaveOrFinalize(doc, sessionIdempotencyKey, sourcePo?.id) { _, _ ->
                                    onExitBack()
                                }
                            },
                            enabled = !isSubmitting && duplicateBill == null && lines.isNotEmpty() && selectedSupplier != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("purchase_entry_submit_btn")
                        ) {
                            Text(
                                text = when {
                                    isSubmitting -> "Saving..."
                                    isOrder -> "Create Purchase Order"
                                    else -> "Finalize Purchase Bill & Update Stock"
                                }
                            )
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }

                if (showDatePicker) {
                    val pickerState = rememberDatePickerState(initialSelectedDateMillis = invoiceDateMillis)
                    DatePickerDialog(
                        onDismissRequest = { showDatePicker = false },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    pickerState.selectedDateMillis?.let { invoiceDateMillis = it }
                                    showDatePicker = false
                                }
                            ) { Text("Select") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
                        }
                    ) {
                        DatePicker(state = pickerState)
                    }
                }

                if (showProductPicker) {
                    val matches = remember(activeProducts, productSearch) {
                        val q = productSearch.trim().lowercase()
                        if (q.isEmpty()) activeProducts else activeProducts.filter {
                            it.name.lowercase().contains(q) ||
                                it.sku.lowercase().contains(q) ||
                                it.barcode.lowercase().contains(q)
                        }
                    }
                    AlertDialog(
                        onDismissRequest = { showProductPicker = false },
                        title = { Text("Select Product") },
                        text = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 380.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = productSearch,
                                    onValueChange = { productSearch = it },
                                    placeholder = { Text("Search name, SKU, or barcode") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    matches.forEach { prod ->
                                        PurchasePickerProductRow(prod) {
                                            lines.add(
                                                PurchaseDraftLine(
                                                    productId = prod.id,
                                                    productName = prod.name,
                                                    sku = prod.sku,
                                                    hsnSacCode = prod.hsnSacCode,
                                                    unit = prod.unit,
                                                    unitPriceText = paiseToRupeesStr(prod.purchasePricePaise.takeIf { it > 0L } ?: prod.sellingPricePaise),
                                                    gstRatePercent = prod.gstRatePercent.toInt()
                                                )
                                            )
                                            showProductPicker = false
                                            productSearch = ""
                                        }
                                        HorizontalDivider()
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showProductPicker = false }) { Text("Close") }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PurchasePickerProductRow(product: Product, onPick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick)
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(product.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = "SKU: ${product.sku.ifBlank { "-" }} • GST ${product.gstRatePercent}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = FinancialCalculator.formatInrPaise(product.purchasePricePaise.takeIf { it > 0L } ?: product.sellingPricePaise),
            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
        )
    }
}

@Composable
private fun TaxSummaryRow(label: String, value: String, bold: Boolean = false) {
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
            style = VyaparMonoStyle.merge(if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall)
        )
    }
}
