package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.FirebaseReceiptOcrService
import com.example.ai.ReceiptOcrService
import com.example.ai.ReceiptOcrState
import com.example.data.model.AccountType
import com.example.data.model.CustomExpenseCategory
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseStatus
import com.example.data.model.PaymentMode
import com.example.data.model.StandardChartOfAccounts
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.GstCalculator
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private val EXPENSE_GST_RATES = listOf(0L, 5L, 12L, 18L, 28L)

private fun decodeIsoDateMillis(iso: String): Long? {
    val clean = iso.trim()
    if (clean.isEmpty()) return null
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(clean)?.time
    }.getOrNull()
}

private fun decodeBase64Bitmap(base64: String?): Bitmap? {
    if (base64.isNullOrBlank()) return null
    return runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

private fun decimalRupeesToPaise(raw: String): Long {
    val clean = raw.trim().replace(",", "")
    if (clean.isEmpty()) return 0L
    return runCatching {
        BigDecimal(clean)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
            .coerceAtLeast(0L)
    }.getOrDefault(0L)
}

private fun paiseToPlainRupees(paise: Long): String {
    if (paise <= 0L) return ""
    return BigDecimal(paise)
        .divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
}

/**
 * Full-featured Expense Entry dialog with:
 * - Zero-permission Android Photo Picker receipt upload & Camera capture
 * - Firebase AI Logic structured JSON receipt OCR
 * - Mandatory user review & confirmation banner (AI NEVER auto-saves or creates journal entries directly)
 * - Built-in + Custom categories
 * - Separated GST Input Tax Credit (CGST/SGST vs IGST)
 * - Live balanced Double-Entry Journal preview (Dr == Cr)
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEntryDialog(
    customCategories: List<CustomExpenseCategory>,
    receiptOcrService: ReceiptOcrService?,
    onDismiss: () -> Unit,
    onSubmit: (Expense) -> Unit,
    onRequireSignInForOcr: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalVyaparColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    var title by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(ExpenseCategory.RENT) }
    var selectedCustomCategoryName by rememberSaveable { mutableStateOf("") }
    var taxableAmountText by rememberSaveable { mutableStateOf("") }
    var gstRatePercent by rememberSaveable { mutableLongStateOf(0L) }
    var isInterStateIgst by rememberSaveable { mutableStateOf(false) }
    var paymentMode by rememberSaveable { mutableStateOf(PaymentMode.UPI) }
    var vendorName by rememberSaveable { mutableStateOf("") }
    var vendorGstin by rememberSaveable { mutableStateOf("") }
    var vendorInvoiceNumber by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var expenseDateMillis by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var expenseDateText by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Receipt image & OCR confirmation state
    var receiptBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var receiptThumbnailBase64 by rememberSaveable { mutableStateOf<String?>(null) }
    var ocrState by remember { mutableStateOf<ReceiptOcrState>(ReceiptOcrState.Idle) }
    var ocrExtractedFlag by rememberSaveable { mutableStateOf(false) }
    var ocrConfirmedByUser by rememberSaveable { mutableStateOf(true) }

    val attachBitmap: (Bitmap) -> Unit = { bmp ->
        receiptBitmap = bmp
        receiptThumbnailBase64 = FirebaseReceiptOcrService.encodeReceiptThumbnailBase64(bmp)
        ocrState = ReceiptOcrState.Idle
        errorMsg = null
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                        decoder.isMutableRequired = false
                    }
                } else {
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
            }.onSuccess(attachBitmap).onFailure {
                errorMsg = "Could not load selected image."
            }
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) attachBitmap(bmp)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPreviewLauncher.launch(null)
        } else {
            errorMsg = "Camera permission is needed to photograph receipts. You can also upload from gallery."
        }
    }

    // Deterministic GST math (net expense vs separated Input Tax Credit)
    val taxablePaise = decimalRupeesToPaise(taxableAmountText)
    val totalItcPaise = if (gstRatePercent > 0L && taxablePaise > 0L) {
        BigDecimal(taxablePaise)
            .multiply(BigDecimal(gstRatePercent))
            .divide(BigDecimal(100), 0, RoundingMode.HALF_UP)
            .toLong()
    } else 0L
    val igstPaise = if (isInterStateIgst) totalItcPaise else 0L
    val cgstPaise = if (!isInterStateIgst) totalItcPaise / 2L else 0L
    val sgstPaise = if (!isInterStateIgst) totalItcPaise - cgstPaise else 0L
    val totalOutflowPaise = taxablePaise + totalItcPaise

    val expenseAccount = remember(selectedCategory) {
        StandardChartOfAccounts.expenseAccountForCategory(selectedCategory)
    }
    val creditAccount = remember(paymentMode) {
        StandardChartOfAccounts.accountForPaymentMode(paymentMode, isIncoming = false)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Record Operating Expense")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Receipt Attachment & AI OCR Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Receipt Attachment & Smart Scan",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("expense_upload_receipt_btn")
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = "Upload receipt", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Upload")
                            }
                            OutlinedButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        cameraPreviewLauncher.launch(null)
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("expense_camera_receipt_btn")
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = "Capture receipt", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Photo")
                            }
                        }

                        receiptBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Attached receipt preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(128.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Button(
                                onClick = {
                                    if (receiptOcrService == null) {
                                        onRequireSignInForOcr?.invoke()
                                        ocrState = ReceiptOcrState.Error("Sign in with Google to use AI receipt extraction.")
                                        return@Button
                                    }
                                    ocrState = ReceiptOcrState.Extracting
                                    scope.launch {
                                        receiptOcrService.extractReceipt(bmp).fold(
                                            onSuccess = { extracted ->
                                                ocrState = ReceiptOcrState.Extracted(extracted)
                                                ocrExtractedFlag = true
                                                ocrConfirmedByUser = false
                                                if (extracted.merchantName.isNotBlank()) {
                                                    vendorName = extracted.merchantName
                                                    if (title.isBlank()) title = extracted.merchantName
                                                }
                                                if (extracted.invoiceNumber.isNotBlank()) {
                                                    vendorInvoiceNumber = extracted.invoiceNumber
                                                }
                                                if (extracted.gstin.isNotBlank()) {
                                                    vendorGstin = extracted.gstin
                                                }
                                                if (extracted.invoiceDateIso.isNotBlank()) {
                                                    expenseDateText = extracted.invoiceDateIso
                                                    decodeIsoDateMillis(extracted.invoiceDateIso)?.let {
                                                        expenseDateMillis = it
                                                    }
                                                }
                                                if (extracted.totalAmountPaise > 0L) {
                                                    val tax = extracted.taxAmountPaise.coerceIn(0L, extracted.totalAmountPaise)
                                                    val net = (extracted.totalAmountPaise - tax).coerceAtLeast(0L)
                                                    taxableAmountText = paiseToPlainRupees(net)
                                                    if (tax > 0L && net > 0L) {
                                                        val approxRate = ((tax * 100.0) / net).let { pct ->
                                                            EXPENSE_GST_RATES.minByOrNull { kotlin.math.abs(it - pct) } ?: 18L
                                                        }
                                                        gstRatePercent = approxRate
                                                    } else {
                                                        gstRatePercent = 0L
                                                    }
                                                }
                                                selectedCategory = extracted.suggestedCategory
                                                selectedCustomCategoryName = ""
                                                if (extracted.notes.isNotBlank()) notes = extracted.notes
                                            },
                                            onFailure = { err ->
                                                ocrState = ReceiptOcrState.Error(
                                                    err.localizedMessage ?: "Failed to read receipt. Please enter fields manually."
                                                )
                                            }
                                        )
                                    }
                                },
                                enabled = ocrState !is ReceiptOcrState.Extracting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("expense_ocr_extract_btn")
                            ) {
                                if (ocrState is ReceiptOcrState.Extracting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Extracting receipt...")
                                } else {
                                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Extract Details with AI")
                                }
                            }
                        }

                        when (val s = ocrState) {
                            is ReceiptOcrState.Extracted -> {
                                Surface(
                                    color = semantic.warningContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Outlined.Warning, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = "Review & Confirm Extracted Details",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = semantic.warning
                                            )
                                        }
                                        Text(
                                            text = "AI suggestions never auto-post to accounting. Verify merchant, taxable amount, GST, and date below before saving.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        FilterChip(
                                            selected = ocrConfirmedByUser,
                                            onClick = { ocrConfirmedByUser = !ocrConfirmedByUser },
                                            label = { Text(if (ocrConfirmedByUser) "Confirmed by me" else "Tap to confirm extracted fields") },
                                            leadingIcon = if (ocrConfirmedByUser) {
                                                { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                            } else null,
                                            modifier = Modifier.testTag("expense_ocr_confirm_chip")
                                        )
                                    }
                                }
                            }
                            is ReceiptOcrState.Error -> {
                                Text(
                                    text = s.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            else -> Unit
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title / Description *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_title_input")
                )

                Text("Category", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ExpenseCategory.primarySelectable.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat && selectedCustomCategoryName.isBlank(),
                            onClick = {
                                selectedCategory = cat
                                selectedCustomCategoryName = ""
                            },
                            label = { Text(cat.label) }
                        )
                    }
                    customCategories.forEach { custom ->
                        FilterChip(
                            selected = selectedCategory == ExpenseCategory.CUSTOM && selectedCustomCategoryName == custom.name,
                            onClick = {
                                selectedCategory = ExpenseCategory.CUSTOM
                                selectedCustomCategoryName = custom.name
                            },
                            label = { Text(custom.name) }
                        )
                    }
                    FilterChip(
                        selected = selectedCategory == ExpenseCategory.CUSTOM && selectedCustomCategoryName.isBlank(),
                        onClick = { selectedCategory = ExpenseCategory.CUSTOM },
                        label = { Text("Custom…") }
                    )
                }

                if (selectedCategory == ExpenseCategory.CUSTOM) {
                    OutlinedTextField(
                        value = selectedCustomCategoryName,
                        onValueChange = { selectedCustomCategoryName = it },
                        label = { Text("Custom Category Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = taxableAmountText,
                    onValueChange = { taxableAmountText = it },
                    label = { Text("Taxable / Net Expense Amount (₹) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_amount_input")
                )

                Text("GST Input Tax Credit (kept separate from expense)", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EXPENSE_GST_RATES.forEach { rate ->
                        FilterChip(
                            selected = gstRatePercent == rate,
                            onClick = { gstRatePercent = rate },
                            label = { Text("$rate%") }
                        )
                    }
                }
                if (gstRatePercent > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Inter-state supply (IGST)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Switch(
                            checked = isInterStateIgst,
                            onCheckedChange = { isInterStateIgst = it }
                        )
                    }
                    Text(
                        text = if (isInterStateIgst) {
                            "IGST ITC: ${FinancialCalculator.formatInrPaise(igstPaise)}"
                        } else {
                            "CGST ITC: ${FinancialCalculator.formatInrPaise(cgstPaise)}  •  SGST ITC: ${FinancialCalculator.formatInrPaise(sgstPaise)}"
                        },
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                        color = semantic.profit
                    )
                }

                Text("Payment Method", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaymentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = paymentMode == mode,
                            onClick = { paymentMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = vendorName,
                    onValueChange = { vendorName = it },
                    label = { Text("Vendor / Payee") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vendorInvoiceNumber,
                        onValueChange = { vendorInvoiceNumber = it },
                        label = { Text("Bill / Inv #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = expenseDateText,
                        onValueChange = { raw ->
                            expenseDateText = raw
                            decodeIsoDateMillis(raw)?.let { expenseDateMillis = it }
                        },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = vendorGstin,
                    onValueChange = { vendorGstin = it.uppercase().take(15) },
                    label = { Text("Vendor GSTIN (optional, 15 chars)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                // Live Deterministic Double-Entry Preview
                if (totalOutflowPaise > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Double-Entry Posting Preview (${dateFmt.format(Date(expenseDateMillis))})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Dr ${expenseAccount.code} ${expenseAccount.name}: ${FinancialCalculator.formatInrPaise(taxablePaise)}",
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (cgstPaise > 0L) {
                                Text(
                                    text = "Dr 1300 GST ITC (CGST): ${FinancialCalculator.formatInrPaise(cgstPaise)}",
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                    color = semantic.profit
                                )
                            }
                            if (sgstPaise > 0L) {
                                Text(
                                    text = "Dr 1310 GST ITC (SGST): ${FinancialCalculator.formatInrPaise(sgstPaise)}",
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                    color = semantic.profit
                                )
                            }
                            if (igstPaise > 0L) {
                                Text(
                                    text = "Dr 1320 GST ITC (IGST): ${FinancialCalculator.formatInrPaise(igstPaise)}",
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                    color = semantic.profit
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            Text(
                                text = "Cr ${creditAccount.code} ${creditAccount.name}: ${FinancialCalculator.formatInrPaise(totalOutflowPaise)}",
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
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
                    if (title.trim().isEmpty()) {
                        errorMsg = "Please enter an expense title or description."
                        return@Button
                    }
                    if (selectedCategory == ExpenseCategory.CUSTOM && selectedCustomCategoryName.trim().isEmpty()) {
                        errorMsg = "Please enter a name for the custom category."
                        return@Button
                    }
                    if (totalOutflowPaise <= 0L) {
                        errorMsg = "Enter a net expense amount greater than 0."
                        return@Button
                    }
                    if (ocrExtractedFlag && !ocrConfirmedByUser) {
                        errorMsg = "Please review and confirm the AI-extracted receipt fields first."
                        return@Button
                    }
                    if (vendorGstin.isNotBlank()) {
                        val check = GstCalculator.validateGstin(vendorGstin)
                        if (!check.isValid) {
                            errorMsg = check.errorMessage ?: "Invalid vendor GSTIN format."
                            return@Button
                        }
                    }
                    onSubmit(
                        Expense(
                            title = title.trim(),
                            category = selectedCategory.name,
                            customCategoryName = selectedCustomCategoryName.trim().ifBlank { null },
                            amountPaise = taxablePaise,
                            gstInputCreditPaise = totalItcPaise,
                            gstRatePercent = gstRatePercent,
                            cgstPaise = cgstPaise,
                            sgstPaise = sgstPaise,
                            igstPaise = igstPaise,
                            paymentMode = paymentMode.name,
                            vendorName = vendorName.trim().ifBlank { null },
                            vendorGstin = vendorGstin.trim().ifBlank { null },
                            vendorInvoiceNumber = vendorInvoiceNumber.trim().ifBlank { null },
                            notes = notes.trim().ifBlank { null },
                            receiptImageBase64 = receiptThumbnailBase64,
                            receiptExtractedByOcr = ocrExtractedFlag,
                            status = ExpenseStatus.POSTED.name,
                            expenseDateMillis = expenseDateMillis
                        )
                    )
                },
                modifier = Modifier.testTag("dialog_expense_submit")
            ) {
                Text("Post Expense")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomCategoryDialog(
    onDismiss: () -> Unit,
    onSubmit: (CustomExpenseCategory) -> Unit
) {
    val expenseAccounts = remember {
        StandardChartOfAccounts.all.filter { it.type == AccountType.EXPENSE && it.code != StandardChartOfAccounts.PURCHASES.code }
    }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var selectedAccountCode by rememberSaveable { mutableStateOf(StandardChartOfAccounts.EXP_MISC.code) }
    var expanded by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val selectedAccount = expenseAccounts.firstOrNull { it.code == selectedAccountCode } ?: StandardChartOfAccounts.EXP_MISC

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Custom Expense Category") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Category Name (e.g. Pantry & Tea) *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_cat_name_input")
                )
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedAccount.code} · ${selectedAccount.name}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Linked Ledger Account") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        expenseAccounts.forEach { acct ->
                            DropdownMenuItem(
                                text = { Text("${acct.code} · ${acct.name}") },
                                onClick = {
                                    selectedAccountCode = acct.code
                                    expanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().length < 2) {
                        errorMsg = "Enter at least 2 characters for category name."
                        return@Button
                    }
                    onSubmit(
                        CustomExpenseCategory(
                            name = name.trim(),
                            accountCode = selectedAccountCode,
                            description = description.trim().ifBlank { null }
                        )
                    )
                },
                modifier = Modifier.testTag("custom_cat_submit_btn")
            ) {
                Text("Save Category")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ExpenseDetailDialog(
    expense: Expense,
    canReverse: Boolean,
    onDismiss: () -> Unit,
    onReverse: (String) -> Unit
) {
    val semantic = LocalVyaparColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
    val receiptBitmap = remember(expense.receiptImageBase64) { decodeBase64Bitmap(expense.receiptImageBase64) }
    var showReverseInput by remember { mutableStateOf(false) }
    var reverseReason by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(expense.expenseNumber?.ifBlank { "Expense" } ?: "Expense", style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    text = expense.parsedStatus.label.uppercase(),
                    containerColor = if (expense.isReversed) semantic.lossContainer else semantic.profitContainer,
                    contentColor = if (expense.isReversed) semantic.loss else semantic.profit
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(expense.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${expense.displayCategoryLabel} • ${expense.parsedPaymentMode.label} • ${dateFmt.format(Date(expense.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (expense.receiptExtractedByOcr) {
                    StatusPill(
                        text = "AI OCR CONFIRMED",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                HorizontalDivider()

                DetailMetricRow("Net / Taxable Expense", FinancialCalculator.formatInrPaise(expense.amountPaise))
                if (expense.cgstPaise > 0L) DetailMetricRow("CGST Input Credit (1300)", FinancialCalculator.formatInrPaise(expense.cgstPaise), semantic.profit)
                if (expense.sgstPaise > 0L) DetailMetricRow("SGST Input Credit (1310)", FinancialCalculator.formatInrPaise(expense.sgstPaise), semantic.profit)
                if (expense.igstPaise > 0L) DetailMetricRow("IGST Input Credit (1320)", FinancialCalculator.formatInrPaise(expense.igstPaise), semantic.profit)
                if (expense.cgstPaise == 0L && expense.sgstPaise == 0L && expense.igstPaise == 0L && expense.gstInputCreditPaise > 0L) {
                    DetailMetricRow("GST Input Tax Credit", FinancialCalculator.formatInrPaise(expense.gstInputCreditPaise), semantic.profit)
                }
                DetailMetricRow("Total Cash/Bank Outflow", FinancialCalculator.formatInrPaise(expense.totalOutflowPaise))

                if (!expense.vendorName.isNullOrBlank()) DetailMetricRow("Vendor", expense.vendorName)
                if (!expense.vendorInvoiceNumber.isNullOrBlank()) DetailMetricRow("Bill #", expense.vendorInvoiceNumber)
                if (!expense.vendorGstin.isNullOrBlank()) DetailMetricRow("Vendor GSTIN", expense.vendorGstin)
                if (!expense.journalEntryId.isNullOrBlank()) DetailMetricRow("Journal Ref", expense.journalEntryId)
                if (!expense.notes.isNullOrBlank()) {
                    Text(
                        text = "Notes: ${expense.notes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                receiptBitmap?.let { bmp ->
                    Text("Attached Receipt", style = MaterialTheme.typography.labelMedium)
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Receipt thumbnail",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    )
                }

                if (expense.isReversed && !expense.reversalReason.isNullOrBlank()) {
                    Surface(
                        color = semantic.lossContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Reversed Reason: ${expense.reversalReason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.loss,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (showReverseInput && !expense.isReversed) {
                    OutlinedTextField(
                        value = reverseReason,
                        onValueChange = { reverseReason = it },
                        label = { Text("Reason for reversal *") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("expense_reverse_reason_input")
                    )
                    errorMsg?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (!expense.isReversed && canReverse) {
                if (showReverseInput) {
                    Button(
                        onClick = {
                            if (reverseReason.trim().length < 3) {
                                errorMsg = "Enter a reason (min 3 characters)."
                                return@Button
                            }
                            onReverse(reverseReason.trim())
                        },
                        modifier = Modifier.testTag("expense_confirm_reverse_btn")
                    ) {
                        Text("Confirm Reversal")
                    }
                } else {
                    OutlinedButton(
                        onClick = { showReverseInput = true },
                        modifier = Modifier.testTag("expense_reverse_btn")
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reverse")
                    }
                }
            } else {
                Button(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun DetailMetricRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium),
            color = valueColor
        )
    }
}
