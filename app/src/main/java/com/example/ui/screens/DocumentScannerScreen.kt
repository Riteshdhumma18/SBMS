package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.ai.DocumentIntelligenceService
import com.example.ai.DocumentScanState
import com.example.ai.ExtractedDocumentData
import com.example.ai.ExtractedLineItem
import com.example.ai.FirebaseDocumentIntelligenceService
import com.example.ai.FirebaseReceiptOcrService
import com.example.ai.ScannedDocumentType
import com.example.core.ui.UiState
import com.example.data.model.BranchLocation
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.IndianStates
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PaymentMode
import com.example.data.model.Product
import com.example.data.model.SupplyType
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.tax.GstCalculator
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

/**
 * Advanced Document Intelligence & OCR Review screen.
 * Supports: Purchase Invoices, Expense Receipts, Supplier Bills, and Product Documents.
 *
 * SAFETY GUARANTEE:
 * Extracted OCR content is ALWAYS shown in a fully editable review screen and requires
 * BOTH an explicit verification checkbox AND a manual confirmation button click before
 * posting through authorized deterministic domain repositories.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentScannerScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    documentService: DocumentIntelligenceService?,
    onSaveExpenseConfirmed: (Expense) -> Unit = {},
    onPostPurchaseConfirmed: (Invoice, String) -> Unit = { _, _ -> },
    onAddProductsConfirmed: (List<Product>) -> Unit = {},
    onNotify: (String, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data = (dashboardState as? UiState.Success)?.data
    val isDemo = data?.isDemoMode == true
    val role = data?.activeRole
    val business = data?.activeBusiness

    var selectedTypeName by rememberSaveable { mutableStateOf(ScannedDocumentType.PURCHASE_INVOICE.name) }
    val selectedType = remember(selectedTypeName) {
        ScannedDocumentType.entries.firstOrNull { it.name == selectedTypeName } ?: ScannedDocumentType.PURCHASE_INVOICE
    }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingPhotoFile by remember { mutableStateOf<File?>(null) }
    var scanState by remember { mutableStateOf<DocumentScanState>(DocumentScanState.Idle) }
    var draftReview by remember { mutableStateOf<ExtractedDocumentData?>(null) }
    var userVerifiedChecked by remember { mutableStateOf(false) }

    val requiredPermission = when (selectedType) {
        ScannedDocumentType.EXPENSE_RECEIPT -> ErpPermission.MANAGE_EXPENSES
        ScannedDocumentType.PRODUCT_DOCUMENT -> ErpPermission.MANAGE_PRODUCTS
        ScannedDocumentType.PURCHASE_INVOICE,
        ScannedDocumentType.SUPPLIER_BILL -> ErpPermission.CREATE_PURCHASE_BILL
    }
    val hasPermission = role != null && RolePermissionMatrix.hasPermission(role, requiredPermission)

    val launchExtraction: (Bitmap) -> Unit = { bmp ->
        if (documentService == null || isDemo) {
            scanState = DocumentScanState.Error(
                "Sign in with Google to run AI document OCR extraction. You can also enter a draft manually below."
            )
        } else {
            scanState = DocumentScanState.Extracting
            userVerifiedChecked = false
            scope.launch {
                val res = documentService.extractDocument(bmp, selectedType)
                res.fold(
                    onSuccess = { extracted ->
                        draftReview = extracted
                        scanState = DocumentScanState.ReviewReady(extracted)
                    },
                    onFailure = { err ->
                        scanState = DocumentScanState.Error(
                            err.localizedMessage ?: "OCR extraction failed. Retry with a clearer image."
                        )
                    }
                )
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { saved ->
        if (saved) {
            val file = pendingPhotoFile
            val bmp = file?.let { FirebaseDocumentIntelligenceService.decodeFileBitmap(it) }
            if (bmp != null) {
                previewBitmap = bmp
                draftReview = null
                userVerifiedChecked = false
                scanState = DocumentScanState.Idle
            } else {
                onNotify("Could not read captured photo. Please try again.", true)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val file = FirebaseDocumentIntelligenceService.createScanTempFile(context)
            pendingPhotoFile = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            takePictureLauncher.launch(uri)
        } else {
            onNotify("Camera permission denied. Use 'Upload Image' to select a document instead.", true)
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bmp = FirebaseDocumentIntelligenceService.decodeUriToBitmap(context, uri)
            if (bmp != null) {
                previewBitmap = bmp
                draftReview = null
                userVerifiedChecked = false
                scanState = DocumentScanState.Idle
            } else {
                onNotify("Unable to decode selected image.", true)
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp)
                .testTag("document_scanner_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "doc_safety_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("doc_safety_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = "Review required before posting",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Manual Review Always Required",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "OCR results open in an editable draft. Nothing posts until you verify and confirm.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            item(key = "doc_type_selector") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Document Type",
                        style = MaterialTheme.typography.titleSmall
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("doc_type_strip")
                    ) {
                        items(ScannedDocumentType.entries) { type ->
                            FilterChip(
                                selected = type == selectedType,
                                onClick = {
                                    selectedTypeName = type.name
                                    draftReview = draftReview?.copy(documentType = type)
                                    userVerifiedChecked = false
                                },
                                label = { Text(type.shortLabel) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("doc_type_${type.name.lowercase(Locale.US)}")
                            )
                        }
                    }
                    Text(
                        text = selectedType.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "capture_card") {
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Capture or Upload Document", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))

                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Captured ${selectedType.label}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("doc_preview_image")
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(128.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DocumentScanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = "Take a sharp photo or upload from gallery",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    val file = FirebaseDocumentIntelligenceService.createScanTempFile(context)
                                    pendingPhotoFile = file
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    takePictureLauncher.launch(uri)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("doc_take_photo_btn")
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Photograph")
                        }
                        OutlinedButton(
                            onClick = {
                                pickImageLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("doc_upload_image_btn")
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { previewBitmap?.let(launchExtraction) },
                            enabled = previewBitmap != null && scanState !is DocumentScanState.Extracting,
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("doc_extract_ocr_btn")
                        ) {
                            if (scanState is DocumentScanState.Extracting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Extracting...")
                            } else {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Extract with OCR")
                            }
                        }
                        TextButton(
                            onClick = {
                                val blank = ExtractedDocumentData(
                                    documentType = selectedType,
                                    stateCode = business?.stateCode ?: "27",
                                    confidenceLabel = "Manual",
                                    lineItems = if (selectedType == ScannedDocumentType.EXPENSE_RECEIPT) emptyList()
                                    else listOf(ExtractedLineItem(name = "", quantityMillis = 1_000L, gstRatePercent = 18))
                                )
                                draftReview = blank
                                userVerifiedChecked = false
                                scanState = DocumentScanState.ReviewReady(blank)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("doc_manual_review_btn")
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Enter Draft")
                        }
                    }

                    if (scanState is DocumentScanState.Error) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = LocalVyaparColors.current.lossContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = (scanState as DocumentScanState.Error).message,
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalVyaparColors.current.loss,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            val review = draftReview
            if (review != null) {
                item(key = "editable_review_form") {
                    EditableDocumentReviewSection(
                        review = review,
                        businessStateCode = business?.stateCode ?: "27",
                        isDemoMode = isDemo,
                        hasPermission = hasPermission,
                        requiredPermissionLabel = requiredPermission.name,
                        verifiedChecked = userVerifiedChecked,
                        onVerifiedCheckedChange = { userVerifiedChecked = it },
                        onReviewChange = { updated ->
                            draftReview = updated
                            // Any edit resets confirmation? Keep it unchecked only when type changes
                        },
                        onConfirmAndPost = {
                            if (isDemo || !hasPermission) {
                                onNotify(
                                    if (isDemo) "Sign in with Google to save confirmed documents."
                                    else "Role lacks $requiredPermission permission.",
                                    true
                                )
                                return@EditableDocumentReviewSection
                            }
                            if (!userVerifiedChecked) {
                                onNotify("Please check the verification box before posting.", true)
                                return@EditableDocumentReviewSection
                            }
                            val thumbnail = previewBitmap?.let {
                                FirebaseReceiptOcrService.encodeReceiptThumbnailBase64(it)
                            }
                            when (review.documentType) {
                                ScannedDocumentType.EXPENSE_RECEIPT -> {
                                    if (review.grandTotalPaise <= 0L) {
                                        onNotify("Enter a valid total amount before saving.", true)
                                        return@EditableDocumentReviewSection
                                    }
                                    val netPaise = if (review.taxablePaise > 0L) review.taxablePaise
                                    else (review.grandTotalPaise - review.totalGstPaise).coerceAtLeast(0L)
                                    val gstPaise = review.totalGstPaise.coerceAtLeast(0L)
                                    val isInter = review.stateCode != (business?.stateCode ?: "27")
                                    val exp = Expense(
                                        title = review.partyOrMerchantName.ifBlank { "Scanned Expense" },
                                        category = review.suggestedCategory.name,
                                        amountPaise = netPaise,
                                        gstInputCreditPaise = gstPaise,
                                        cgstPaise = if (isInter) 0L else gstPaise / 2L,
                                        sgstPaise = if (isInter) 0L else gstPaise - (gstPaise / 2L),
                                        igstPaise = if (isInter) gstPaise else 0L,
                                        paymentMode = PaymentMode.UPI.name,
                                        vendorName = review.partyOrMerchantName.takeIf { it.isNotBlank() },
                                        vendorGstin = review.gstin.takeIf { it.isNotBlank() },
                                        vendorInvoiceNumber = review.invoiceNumber.takeIf { it.isNotBlank() },
                                        notes = review.notes.takeIf { it.isNotBlank() },
                                        receiptImageBase64 = thumbnail,
                                        receiptExtractedByOcr = true,
                                        expenseDateMillis = parseIsoDateMillis(review.invoiceDateIso) ?: System.currentTimeMillis()
                                    )
                                    onSaveExpenseConfirmed(exp)
                                    draftReview = null
                                    userVerifiedChecked = false
                                    scanState = DocumentScanState.Idle
                                }

                                ScannedDocumentType.PURCHASE_INVOICE,
                                ScannedDocumentType.SUPPLIER_BILL -> {
                                    if (review.partyOrMerchantName.isBlank()) {
                                        onNotify("Supplier name is required.", true)
                                        return@EditableDocumentReviewSection
                                    }
                                    if (review.lineItems.isEmpty() && review.grandTotalPaise <= 0L) {
                                        onNotify("Add at least one line item or total amount.", true)
                                        return@EditableDocumentReviewSection
                                    }
                                    val existingSupplier = data.snapshot.parties.firstOrNull {
                                        it.isSupplierAccount && it.name.equals(review.partyOrMerchantName, ignoreCase = true)
                                    }
                                    val isInter = review.stateCode != (business?.stateCode ?: "27")
                                    val lineRecords = if (review.lineItems.isNotEmpty()) {
                                        review.lineItems.map { li ->
                                            val taxable = if (li.taxablePaise > 0L) li.taxablePaise
                                            else ((li.unitPricePaise * li.quantityMillis) / 1000.0 * (1.0 - li.discountPercent / 100.0)).toLong().coerceAtLeast(0L)
                                            val gst = (taxable * li.gstRatePercent) / 100L
                                            val matchProd = data.snapshot.products.firstOrNull {
                                                (li.sku.isNotBlank() && it.sku.equals(li.sku, ignoreCase = true)) ||
                                                    it.name.equals(li.name, ignoreCase = true)
                                            }
                                            InvoiceLineRecord(
                                                productId = matchProd?.id.orEmpty(),
                                                productName = li.name.ifBlank { "Item" },
                                                sku = li.sku.ifBlank { matchProd?.sku.orEmpty() },
                                                hsnSacCode = li.hsnSacCode,
                                                unit = li.unit,
                                                quantityMillis = li.quantityMillis,
                                                unitPricePaise = li.unitPricePaise,
                                                discountPercent = li.discountPercent,
                                                gstRatePercent = li.gstRatePercent,
                                                taxablePaise = taxable,
                                                gstPaise = gst,
                                                cgstPaise = if (isInter) 0L else gst / 2L,
                                                sgstPaise = if (isInter) 0L else gst - gst / 2L,
                                                igstPaise = if (isInter) gst else 0L,
                                                lineTotalPaise = taxable + gst
                                            )
                                        }
                                    } else {
                                        val net = review.taxablePaise.coerceAtLeast(0L)
                                        val gst = review.totalGstPaise.coerceAtLeast(0L)
                                        listOf(
                                            InvoiceLineRecord(
                                                productName = review.notes.ifBlank { "Supplier Purchase" },
                                                quantityMillis = 1_000L,
                                                unitPricePaise = net,
                                                taxablePaise = net,
                                                gstPaise = gst,
                                                cgstPaise = if (isInter) 0L else gst / 2L,
                                                sgstPaise = if (isInter) 0L else gst - gst / 2L,
                                                igstPaise = if (isInter) gst else 0L,
                                                lineTotalPaise = net + gst
                                            )
                                        )
                                    }
                                    val taxableSum = lineRecords.sumOf { it.taxablePaise }
                                    val cgstSum = lineRecords.sumOf { it.cgstPaise }
                                    val sgstSum = lineRecords.sumOf { it.sgstPaise }
                                    val igstSum = lineRecords.sumOf { it.igstPaise }
                                    val grandSum = taxableSum + cgstSum + sgstSum + igstSum
                                    val invoice = Invoice(
                                        invoiceType = InvoiceType.PURCHASE_BILL.name,
                                        status = InvoiceStatus.ISSUED.name,
                                        partyId = existingSupplier?.id.orEmpty(),
                                        partyName = review.partyOrMerchantName.trim(),
                                        customerGstin = review.gstin.takeIf { it.isNotBlank() },
                                        supplierInvoiceNumber = review.invoiceNumber.takeIf { it.isNotBlank() },
                                        placeOfSupplyStateCode = review.stateCode,
                                        supplyType = if (isInter) SupplyType.INTER_STATE.name else SupplyType.INTRA_STATE.name,
                                        paymentTerms = review.paymentTerms,
                                        paymentMethod = PaymentMode.CREDIT.name,
                                        invoiceDateMillis = parseIsoDateMillis(review.invoiceDateIso) ?: System.currentTimeMillis(),
                                        dueDateMillis = parseIsoDateMillis(review.dueDateIso),
                                        taxableTotalPaise = taxableSum,
                                        cgstTotalPaise = cgstSum,
                                        sgstTotalPaise = sgstSum,
                                        igstTotalPaise = igstSum,
                                        grandTotalPaise = grandSum,
                                        itemCount = lineRecords.size.toLong(),
                                        lineItems = lineRecords,
                                        itcEligible = true,
                                        itcCgstPaise = cgstSum,
                                        itcSgstPaise = sgstSum,
                                        itcIgstPaise = igstSum,
                                        notes = review.notes.takeIf { it.isNotBlank() }
                                    )
                                    onPostPurchaseConfirmed(invoice, "ocr_${UUID.randomUUID()}")
                                    draftReview = null
                                    userVerifiedChecked = false
                                    scanState = DocumentScanState.Idle
                                }

                                ScannedDocumentType.PRODUCT_DOCUMENT -> {
                                    val validItems = review.lineItems.filter { it.name.isNotBlank() }
                                    if (validItems.isEmpty()) {
                                        onNotify("Add at least one product row with a name.", true)
                                        return@EditableDocumentReviewSection
                                    }
                                    val products = validItems.map { li ->
                                        val selling = if (li.mrpPaise > 0L) li.mrpPaise else li.unitPricePaise
                                        Product(
                                            name = li.name.trim(),
                                            sku = li.sku.ifBlank { "SKU-${System.currentTimeMillis().toString().takeLast(4)}-${(10..99).random()}" },
                                            barcode = li.barcode,
                                            brand = li.brand.ifBlank { review.partyOrMerchantName },
                                            category = li.category.ifBlank { "General" },
                                            hsnSacCode = li.hsnSacCode,
                                            unit = li.unit.ifBlank { "PCS" },
                                            purchasePricePaise = li.unitPricePaise,
                                            sellingPricePaise = selling,
                                            mrpPaise = li.mrpPaise,
                                            gstRatePercent = li.gstRatePercent.toLong(),
                                            stockQuantityMillis = 0L,
                                            openingStockMillis = 0L,
                                            branchStockMillis = mapOf(BranchLocation.DEFAULT_MAIN_BRANCH_ID to 0L)
                                        )
                                    }
                                    onAddProductsConfirmed(products)
                                    draftReview = null
                                    userVerifiedChecked = false
                                    scanState = DocumentScanState.Idle
                                }
                            }
                        },
                        onDiscard = {
                            draftReview = null
                            userVerifiedChecked = false
                            scanState = DocumentScanState.Idle
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditableDocumentReviewSection(
    review: ExtractedDocumentData,
    businessStateCode: String,
    isDemoMode: Boolean,
    hasPermission: Boolean,
    requiredPermissionLabel: String,
    verifiedChecked: Boolean,
    onVerifiedCheckedChange: (Boolean) -> Unit,
    onReviewChange: (ExtractedDocumentData) -> Unit,
    onConfirmAndPost: () -> Unit,
    onDiscard: () -> Unit
) {
    val semantic = LocalVyaparColors.current
    var categoryExpanded by remember { mutableStateOf(false) }
    var stateExpanded by remember { mutableStateOf(false) }
    var grandTotalText by remember(review.documentType, review.invoiceNumber) {
        mutableStateOf(paiseToRupeeInput(review.grandTotalPaise))
    }
    var taxTotalText by remember(review.documentType, review.invoiceNumber) {
        mutableStateOf(paiseToRupeeInput(review.totalGstPaise))
    }

    val gstinValid = review.gstin.isBlank() || GstCalculator.validateGstin(review.gstin).isValid

    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("doc_review_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Editable Review Draft", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = review.documentType.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val (badgeFg, badgeBg) = when (review.confidenceLabel.lowercase(Locale.US)) {
                "high" -> semantic.profit to semantic.profitContainer
                "low" -> semantic.loss to semantic.lossContainer
                else -> semantic.warning to semantic.warningContainer
            }
            Surface(color = badgeBg, shape = RoundedCornerShape(999.dp)) {
                Text(
                    text = "Confidence: ${review.confidenceLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        AnimatedVisibility(visible = review.warnings.isNotEmpty()) {
            Surface(
                color = semantic.warningContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(16.dp))
                        Text("Please double-check these fields:", style = MaterialTheme.typography.labelMedium, color = semantic.warning)
                    }
                    review.warnings.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = review.partyOrMerchantName,
            onValueChange = { onReviewChange(review.copy(partyOrMerchantName = it)) },
            label = {
                Text(
                    when (review.documentType) {
                        ScannedDocumentType.EXPENSE_RECEIPT -> "Merchant / Vendor Name"
                        ScannedDocumentType.PRODUCT_DOCUMENT -> "Brand / Supplier Name"
                        else -> "Supplier Name"
                    }
                )
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("doc_field_party_name")
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = review.invoiceNumber,
                onValueChange = { onReviewChange(review.copy(invoiceNumber = it)) },
                label = { Text("Bill / Ref #") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = review.invoiceDateIso,
                onValueChange = { onReviewChange(review.copy(invoiceDateIso = it)) },
                label = { Text("Date (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (review.documentType != ScannedDocumentType.PRODUCT_DOCUMENT) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = review.gstin,
                    onValueChange = { onReviewChange(review.copy(gstin = it.uppercase().take(15))) },
                    label = { Text("GSTIN (optional)") },
                    isError = !gstinValid,
                    supportingText = if (!gstinValid) {{ Text("Invalid 15-char GSTIN") }} else null,
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
                ExposedDropdownMenuBox(
                    expanded = stateExpanded,
                    onExpandedChange = { stateExpanded = it },
                    modifier = Modifier.weight(1f)
                ) {
                    val curState = IndianStates.findByCode(review.stateCode)?.name ?: "Maharashtra"
                    OutlinedTextField(
                        value = curState,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("State") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = stateExpanded,
                        onDismissRequest = { stateExpanded = false }
                    ) {
                        IndianStates.all.forEach { st ->
                            DropdownMenuItem(
                                text = { Text("${st.code} - ${st.name}") },
                                onClick = {
                                    onReviewChange(review.copy(stateCode = st.code))
                                    stateExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (review.documentType == ScannedDocumentType.EXPENSE_RECEIPT) {
            ExposedDropdownMenuBox(
                expanded = categoryExpanded,
                onExpandedChange = { categoryExpanded = it }
            ) {
                OutlinedTextField(
                    value = review.suggestedCategory.label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Expense Category") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = categoryExpanded,
                    onDismissRequest = { categoryExpanded = false }
                ) {
                    ExpenseCategory.primarySelectable.forEach { cat ->
                        DropdownMenuItem(
                            text = { Text(cat.label) },
                            onClick = {
                                onReviewChange(review.copy(suggestedCategory = cat))
                                categoryExpanded = false
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (review.documentType != ScannedDocumentType.PRODUCT_DOCUMENT) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = grandTotalText,
                    onValueChange = { raw ->
                        grandTotalText = raw
                        val paise = rupeeInputToPaise(raw)
                        onReviewChange(
                            review.copy(
                                grandTotalPaise = paise,
                                taxablePaise = (paise - review.totalGstPaise).coerceAtLeast(0L)
                            )
                        )
                    },
                    label = { Text("Grand Total (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("doc_field_grand_total")
                )
                OutlinedTextField(
                    value = taxTotalText,
                    onValueChange = { raw ->
                        taxTotalText = raw
                        val gst = rupeeInputToPaise(raw)
                        onReviewChange(
                            review.copy(
                                totalGstPaise = gst,
                                taxablePaise = (review.grandTotalPaise - gst).coerceAtLeast(0L)
                            )
                        )
                    },
                    label = { Text("GST Tax (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Net Taxable: ${FinancialCalculator.formatInrPaise(review.taxablePaise)} · " +
                    if (review.stateCode != businessStateCode) "Inter-State (IGST)" else "Intra-State (CGST+SGST)",
                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Line items editor
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (review.documentType == ScannedDocumentType.PRODUCT_DOCUMENT)
                    "Extracted Products (${review.lineItems.size})"
                else "Line Items (${review.lineItems.size})",
                style = MaterialTheme.typography.titleSmall
            )
            TextButton(
                onClick = {
                    val updated = review.lineItems + ExtractedLineItem(
                        name = "",
                        quantityMillis = 1_000L,
                        gstRatePercent = 18
                    )
                    onReviewChange(review.copy(lineItems = updated))
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Row")
            }
        }

        review.lineItems.forEachIndexed { idx, line ->
            EditableLineItemCard(
                index = idx,
                line = line,
                isProductMode = review.documentType == ScannedDocumentType.PRODUCT_DOCUMENT,
                onChange = { edited ->
                    val next = review.lineItems.toMutableList()
                    next[idx] = edited
                    val sumTaxable = next.sumOf { it.taxablePaise }
                    val sumTotal = next.sumOf { it.lineTotalPaise }
                    onReviewChange(
                        review.copy(
                            lineItems = next,
                            taxablePaise = if (review.documentType == ScannedDocumentType.EXPENSE_RECEIPT) review.taxablePaise else sumTaxable,
                            totalGstPaise = if (review.documentType == ScannedDocumentType.EXPENSE_RECEIPT) review.totalGstPaise else (sumTotal - sumTaxable).coerceAtLeast(0L),
                            grandTotalPaise = if (review.documentType == ScannedDocumentType.EXPENSE_RECEIPT) review.grandTotalPaise else sumTotal
                        )
                    )
                },
                onDelete = {
                    val next = review.lineItems.toMutableList().apply { removeAt(idx) }
                    onReviewChange(review.copy(lineItems = next))
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        OutlinedTextField(
            value = review.notes,
            onValueChange = { onReviewChange(review.copy(notes = it)) },
            label = { Text("Notes / Summary") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(8.dp))

        if (isDemoMode || !hasPermission) {
            Surface(
                color = semantic.warningContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (isDemoMode) "Demo Preview Mode: Sign in with Google to post confirmed records."
                        else "Role restricted: requires $requiredPermissionLabel permission to post.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Explicit confirmation checkbox (NEVER auto-post)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("doc_confirm_checkbox_row"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = verifiedChecked,
                onCheckedChange = onVerifiedCheckedChange,
                modifier = Modifier.testTag("doc_confirm_checkbox")
            )
            Text(
                text = "I verified the extracted amounts, GSTIN, and items match the original document.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDiscard,
                modifier = Modifier
                    .weight(0.7f)
                    .heightIn(min = 48.dp)
                    .testTag("doc_discard_btn")
            ) {
                Text("Discard")
            }
            Button(
                onClick = onConfirmAndPost,
                enabled = verifiedChecked && !isDemoMode && hasPermission && gstinValid,
                modifier = Modifier
                    .weight(1.3f)
                    .heightIn(min = 48.dp)
                    .testTag("doc_confirm_post_btn")
            ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = review.documentType.postActionLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EditableLineItemCard(
    index: Int,
    line: ExtractedLineItem,
    isProductMode: Boolean,
    onChange: (ExtractedLineItem) -> Unit,
    onDelete: () -> Unit
) {
    var rateText by remember(line.id) { mutableStateOf(paiseToRupeeInput(line.unitPricePaise)) }
    var qtyText by remember(line.id) { mutableStateOf(formatQtyInput(line.quantityMillis)) }
    var gstText by remember(line.id) { mutableStateOf(line.gstRatePercent.toString()) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Row ${index + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove row ${index + 1}", modifier = Modifier.size(18.dp))
                }
            }
            OutlinedTextField(
                value = line.name,
                onValueChange = { onChange(line.copy(name = it)) },
                label = { Text("Item Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { raw ->
                        qtyText = raw
                        val q = ((raw.toDoubleOrNull() ?: 1.0) * 1000.0).toLong().coerceAtLeast(1L)
                        val tax = ((line.unitPricePaise * q) / 1000.0).toLong().coerceAtLeast(0L)
                        val tot = tax + (tax * line.gstRatePercent) / 100L
                        onChange(line.copy(quantityMillis = q, taxablePaise = tax, lineTotalPaise = tot))
                    },
                    label = { Text(if (isProductMode) "Pack" else "Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { raw ->
                        rateText = raw
                        val rp = rupeeInputToPaise(raw)
                        val tax = ((rp * line.quantityMillis) / 1000.0).toLong().coerceAtLeast(0L)
                        val tot = tax + (tax * line.gstRatePercent) / 100L
                        onChange(line.copy(unitPricePaise = rp, taxablePaise = tax, lineTotalPaise = tot))
                    },
                    label = { Text("Rate (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1.1f)
                )
                OutlinedTextField(
                    value = gstText,
                    onValueChange = { raw ->
                        gstText = raw
                        val g = raw.toIntOrNull()?.coerceIn(0, 28) ?: 0
                        val tot = line.taxablePaise + (line.taxablePaise * g) / 100L
                        onChange(line.copy(gstRatePercent = g, lineTotalPaise = tot))
                    },
                    label = { Text("GST %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.75f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = line.hsnSacCode,
                    onValueChange = { onChange(line.copy(hsnSacCode = it.take(16))) },
                    label = { Text("HSN") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = line.sku,
                    onValueChange = { onChange(line.copy(sku = it.uppercase().take(32))) },
                    label = { Text("SKU") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun paiseToRupeeInput(paise: Long): String {
    if (paise <= 0L) return ""
    return BigDecimal.valueOf(paise).movePointLeft(2).stripTrailingZeros().toPlainString()
}

private fun rupeeInputToPaise(raw: String): Long {
    val clean = raw.trim().replace(",", "")
    if (clean.isEmpty()) return 0L
    return runCatching {
        BigDecimal(clean).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong().coerceAtLeast(0L)
    }.getOrDefault(0L)
}

private fun formatQtyInput(millis: Long): String {
    val d = millis / 1000.0
    return if (d == d.toLong().toDouble()) "${d.toLong()}" else String.format(Locale.US, "%.2f", d)
}

private fun parseIsoDateMillis(iso: String): Long? {
    val clean = iso.trim()
    if (clean.isEmpty()) return null
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(clean)?.time
    }.getOrNull()
}
