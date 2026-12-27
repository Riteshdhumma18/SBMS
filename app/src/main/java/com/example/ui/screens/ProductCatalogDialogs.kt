package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.util.BarcodeLabelUtility
import com.example.core.util.LogoImageHelper
import com.example.data.model.Product
import com.example.data.model.StockCostingMethod
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.inventory.InventoryCostingEngine
import com.example.domain.tax.GstCalculator
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

private val DEFAULT_PRODUCT_CATEGORIES = listOf("Groceries", "Electricals", "Hardware", "Apparel", "FMCG", "Services")
private val DEFAULT_UNITS = listOf("PCS", "KG", "BOX", "PKT", "LTR", "SET", "MTR")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProductEditorDialog(
    existingProduct: Product? = null,
    existingProducts: List<Product> = emptyList(),
    onDismiss: () -> Unit,
    onSubmit: (Product) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEdit = existingProduct != null

    var name by rememberSaveable { mutableStateOf(existingProduct?.name.orEmpty()) }
    var sku by rememberSaveable { mutableStateOf(existingProduct?.sku.orEmpty()) }
    var barcode by rememberSaveable { mutableStateOf(existingProduct?.barcode.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(existingProduct?.category.orEmpty()) }
    var brand by rememberSaveable { mutableStateOf(existingProduct?.brand.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(existingProduct?.description.orEmpty()) }
    var hsn by rememberSaveable { mutableStateOf(existingProduct?.hsnSacCode.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(existingProduct?.unit ?: "PCS") }
    var gstSlab by rememberSaveable { mutableIntStateOf(existingProduct?.gstRatePercent?.toInt() ?: 18) }
    var purchasePrice by rememberSaveable {
        mutableStateOf(existingProduct?.let { productPaiseToText(it.purchasePricePaise) }.orEmpty())
    }
    var sellingPrice by rememberSaveable {
        mutableStateOf(existingProduct?.let { productPaiseToText(it.sellingPricePaise) }.orEmpty())
    }
    var discountPercentText by rememberSaveable {
        mutableStateOf(
            existingProduct?.discountPercent?.takeIf { it > 0.0 }?.toString().orEmpty()
        )
    }
    var mrpPrice by rememberSaveable {
        mutableStateOf(existingProduct?.let { productPaiseToText(it.mrpPaise) }.orEmpty())
    }
    var openingStock by rememberSaveable {
        mutableStateOf(existingProduct?.let { millisToQtyText(it.openingStockMillis) } ?: "10")
    }
    var stockQty by rememberSaveable {
        mutableStateOf(existingProduct?.let { millisToQtyText(it.stockQuantityMillis) } ?: "10")
    }
    var reorderLevel by rememberSaveable {
        mutableStateOf(existingProduct?.let { millisToQtyText(it.reorderLevelMillis) } ?: "5")
    }
    var expiryDateMillis by rememberSaveable {
        mutableStateOf(existingProduct?.expiryDateMillis?.takeIf { it > 0L })
    }
    var imageBase64 by rememberSaveable { mutableStateOf(existingProduct?.imageBase64) }
    var costingMethod by rememberSaveable {
        mutableStateOf(existingProduct?.parsedCostingMethod ?: StockCostingMethod.WEIGHTED_AVERAGE)
    }
    var taxInclusive by rememberSaveable { mutableStateOf(existingProduct?.taxInclusive ?: false) }

    var showScanner by remember { mutableStateOf(false) }
    var showExpiryPicker by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val encoded = LogoImageHelper.encodeUriToBase64(context, uri)
                if (encoded != null) {
                    imageBase64 = encoded
                    errorMsg = null
                } else {
                    errorMsg = "Could not compress selected image."
                }
            }
        }
    }

    val decodedBitmap = remember(imageBase64) { LogoImageHelper.decodeBase64ToImageBitmap(imageBase64) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    val sellPreviewPaise = productRupeesToPaise(sellingPrice)
    val discPct = (discountPercentText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val effectiveSellPaise = (sellPreviewPaise * (1.0 - discPct / 100.0)).roundToLong()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (isEdit) "Edit Product" else "Add Product")
                if (isEdit && existingProduct != null && existingProduct.id.isNotBlank()) {
                    Text(
                        text = "ID: ${existingProduct.id}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (decodedBitmap != null) {
                            Image(
                                bitmap = decodedBitmap,
                                contentDescription = "Product photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(58.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = "No photo",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        ) {
                            Text(if (imageBase64.isNullOrBlank()) "Add Photo" else "Change")
                        }
                        if (!imageBase64.isNullOrBlank()) {
                            TextButton(onClick = { imageBase64 = null }) {
                                Text("Remove")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it.uppercase() },
                        label = { Text("SKU *") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_sku_input")
                    )
                    OutlinedTextField(
                        value = hsn,
                        onValueChange = { hsn = it },
                        label = { Text("HSN / SAC") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it.uppercase() },
                        label = { Text("Barcode (EAN/UPC/Code128)") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_barcode_input")
                    )
                    IconButton(
                        onClick = { showScanner = true },
                        modifier = Modifier.testTag("product_scan_barcode_btn")
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode")
                    }
                    IconButton(
                        onClick = {
                            barcode = BarcodeLabelUtility.generateDeterministicBarcodeValue(sku.ifBlank { name })
                        }
                    ) {
                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = "Auto-generate barcode")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("Brand") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DEFAULT_PRODUCT_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = category.equals(cat, ignoreCase = true),
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = purchasePrice,
                        onValueChange = { purchasePrice = it },
                        label = { Text("Purchase Cost (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellingPrice,
                        onValueChange = { sellingPrice = it },
                        label = { Text("Selling Price (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = discountPercentText,
                        onValueChange = { discountPercentText = it },
                        label = { Text("Discount %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mrpPrice,
                        onValueChange = { mrpPrice = it },
                        label = { Text("MRP (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (discPct > 0.0 && sellPreviewPaise > 0L) {
                    Text(
                        text = "Net selling rate after ${discPct}% discount: ${FinancialCalculator.formatInrPaise(effectiveSellPaise)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it.uppercase() },
                    label = { Text("Unit of Measurement") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DEFAULT_UNITS.forEach { u ->
                        FilterChip(
                            selected = unit.equals(u, ignoreCase = true),
                            onClick = { unit = u },
                            label = { Text(u) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = if (isEdit) openingStock else stockQty,
                        onValueChange = { raw ->
                            if (isEdit) {
                                openingStock = raw
                            } else {
                                stockQty = raw
                                openingStock = raw
                            }
                        },
                        label = { Text("Opening Stock") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = stockQty,
                        onValueChange = { stockQty = it },
                        enabled = !isEdit,
                        label = { Text(if (isEdit) "Current (Use Stock +/-)" else "Current Stock") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = reorderLevel,
                        onValueChange = { reorderLevel = it },
                        label = { Text("Min Stock") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = expiryDateMillis?.let { "Expiry: ${dateFmt.format(Date(it))}" } ?: "No expiry date set",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { showExpiryPicker = true }) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = "Pick expiry", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(if (expiryDateMillis == null) "Set Expiry" else "Change")
                        }
                        if (expiryDateMillis != null) {
                            IconButton(onClick = { expiryDateMillis = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear expiry")
                            }
                        }
                    }
                }

                Text("GST Rate & Costing Method", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GstCalculator.SUPPORTED_GST_SLABS.forEach { slab ->
                        FilterChip(
                            selected = gstSlab == slab,
                            onClick = { gstSlab = slab },
                            label = { Text("$slab%") }
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StockCostingMethod.entries.forEach { method ->
                        FilterChip(
                            selected = costingMethod == method,
                            onClick = { costingMethod = method },
                            label = { Text(method.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Selling price is GST inclusive", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = taxInclusive, onCheckedChange = { taxInclusive = it })
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedSku = sku.trim().ifBlank {
                        trimmedName.uppercase().replace(Regex("[^A-Z0-9]"), "").take(8).ifBlank { "SKU01" }
                    }
                    val trimmedBarcode = barcode.trim().uppercase()
                    if (trimmedName.isEmpty()) {
                        errorMsg = "Product name is required."
                        return@Button
                    }
                    val barcodeConflict = InventoryCostingEngine.validateUniqueBarcode(
                        candidateBarcode = trimmedBarcode,
                        existingProducts = existingProducts,
                        ignoreProductId = existingProduct?.id.orEmpty()
                    )
                    if (barcodeConflict != null) {
                        errorMsg = barcodeConflict
                        return@Button
                    }

                    val costPaise = productRupeesToPaise(purchasePrice)
                    val sellPaise = productRupeesToPaise(sellingPrice)
                    val mrpPaise = productRupeesToPaise(mrpPrice).coerceAtLeast(sellPaise)
                    val stockMillis = ((stockQty.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * 1000.0).roundToLong()
                    val openingMillis = ((openingStock.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * 1000.0).roundToLong()

                    val reorderMillis = ((reorderLevel.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * 1000.0).roundToLong()

                    val model = (existingProduct ?: Product()).copy(
                        name = trimmedName,
                        sku = trimmedSku,
                        barcode = trimmedBarcode,
                        category = category.trim(),
                        brand = brand.trim(),
                        description = description.trim(),
                        hsnSacCode = hsn.trim(),
                        unit = unit.trim().uppercase().ifBlank { "PCS" },
                        gstRatePercent = gstSlab.toLong(),
                        purchasePricePaise = costPaise,
                        sellingPricePaise = sellPaise,
                        discountPercent = discPct,
                        mrpPaise = mrpPaise,
                        openingStockMillis = if (isEdit) openingMillis else stockMillis,
                        stockQuantityMillis = if (isEdit) existingProduct!!.stockQuantityMillis else stockMillis,
                        reorderLevelMillis = reorderMillis,
                        imageBase64 = imageBase64,
                        expiryDateMillis = expiryDateMillis,
                        costingMethod = costingMethod.name,
                        taxInclusive = taxInclusive,
                        active = true,
                        archived = false
                    )
                    onSubmit(model)
                },
                modifier = Modifier.testTag("dialog_product_submit")
            ) {
                Text(if (isEdit) "Update" else "Add Product")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showScanner) {
        CameraBarcodeScannerDialog(
            title = "Scan Product Barcode",
            onDismiss = { showScanner = false },
            onBarcodeDetected = { detected ->
                barcode = detected
                showScanner = false
                errorMsg = InventoryCostingEngine.validateUniqueBarcode(
                    candidateBarcode = detected,
                    existingProducts = existingProducts,
                    ignoreProductId = existingProduct?.id.orEmpty()
                )
            }
        )
    }

    if (showExpiryPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = expiryDateMillis ?: (System.currentTimeMillis() + 30L * 86_400_000L)
        )
        DatePickerDialog(
            onDismissRequest = { showExpiryPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        expiryDateMillis = pickerState.selectedDateMillis
                        showExpiryPicker = false
                    }
                ) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { showExpiryPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

private fun productRupeesToPaise(text: String): Long {
    val dec = text.trim().toBigDecimalOrNull() ?: return 0L
    return dec.max(BigDecimal.ZERO)
        .multiply(BigDecimal(100))
        .setScale(0, RoundingMode.HALF_UP)
        .min(BigDecimal.valueOf(Long.MAX_VALUE))
        .toLong()
}

private fun productPaiseToText(paise: Long): String {
    if (paise <= 0L) return ""
    return BigDecimal(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
}

private fun millisToQtyText(millis: Long): String {
    val d = millis / 1000.0
    return if (d % 1.0 == 0.0) d.toLong().toString() else String.format(Locale.US, "%.2f", d)
}
