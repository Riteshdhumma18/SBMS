package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.example.data.model.ExpenseCategory
import com.example.data.model.IndianStates
import com.example.data.model.Party
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode

enum class ScannedDocumentType(
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val postActionLabel: String
) {
    PURCHASE_INVOICE(
        label = "Purchase Invoice",
        shortLabel = "Purchase Inv.",
        subtitle = "Vendor GST tax invoice with line items & ITC",
        postActionLabel = "Confirm & Post Purchase Bill"
    ),
    EXPENSE_RECEIPT(
        label = "Expense Receipt",
        shortLabel = "Expense",
        subtitle = "Operating receipt, utility bill, or petty cash slip",
        postActionLabel = "Confirm & Save Expense"
    ),
    SUPPLIER_BILL(
        label = "Supplier Bill",
        shortLabel = "Supplier Bill",
        subtitle = "Wholesale challan, credit bill, or distributor invoice",
        postActionLabel = "Confirm & Post Supplier Bill"
    ),
    PRODUCT_DOCUMENT(
        label = "Product Document",
        shortLabel = "Product Doc",
        subtitle = "Price list, product label, catalog, or spec sheet",
        postActionLabel = "Confirm & Add Product(s)"
    )
}

data class ExtractedLineItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "",
    val sku: String = "",
    val barcode: String = "",
    val brand: String = "",
    val category: String = "",
    val hsnSacCode: String = "",
    val unit: String = "PCS",
    val quantityMillis: Long = 1_000L,
    val unitPricePaise: Long = 0L,
    val mrpPaise: Long = 0L,
    val discountPercent: Double = 0.0,
    val gstRatePercent: Int = 0,
    val taxablePaise: Long = 0L,
    val lineTotalPaise: Long = 0L
)

data class ExtractedDocumentData(
    val documentType: ScannedDocumentType,
    val partyOrMerchantName: String = "",
    val invoiceNumber: String = "",
    val invoiceDateIso: String = "",
    val dueDateIso: String = "",
    val gstin: String = "",
    val stateCode: String = "27",
    val paymentTerms: String = "Due on Receipt",
    val suggestedCategory: ExpenseCategory = ExpenseCategory.MISCELLANEOUS,
    val subtotalPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val taxablePaise: Long = 0L,
    val cgstPaise: Long = 0L,
    val sgstPaise: Long = 0L,
    val igstPaise: Long = 0L,
    val totalGstPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val notes: String = "",
    val confidenceLabel: String = "Medium",
    val warnings: List<String> = emptyList(),
    val lineItems: List<ExtractedLineItem> = emptyList()
)

sealed interface DocumentScanState {
    data object Idle : DocumentScanState
    data object Extracting : DocumentScanState
    data class ReviewReady(val data: ExtractedDocumentData) : DocumentScanState
    data class Error(val message: String) : DocumentScanState
}

interface DocumentIntelligenceService {
    suspend fun extractDocument(
        bitmap: Bitmap,
        documentType: ScannedDocumentType
    ): Result<ExtractedDocumentData>
}

/**
 * Multimodal OCR extraction service powered by Firebase AI Logic (`Firebase.ai`).
 *
 * SAFETY CONTRACT:
 * - Returns strictly structured, unposted preview data ([ExtractedDocumentData]).
 * - NEVER posts invoices, expenses, purchases, or products to Firestore or the ledger.
 * - Every extracted value MUST be presented in an editable review screen and confirmed
 *   explicitly by an authorized user before invoking deterministic domain repositories.
 */
class FirebaseDocumentIntelligenceService : DocumentIntelligenceService {

    private val lineItemSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Product or service description"),
            "sku" to Schema.string(description = "SKU or item code if printed"),
            "barcode" to Schema.string(description = "EAN/UPC barcode digits if printed"),
            "brand" to Schema.string(description = "Brand or manufacturer name if visible"),
            "category" to Schema.string(description = "Product category guess"),
            "hsnSacCode" to Schema.string(description = "HSN or SAC code digits if printed"),
            "unit" to Schema.string(description = "Unit of measurement such as PCS, KG, BOX, LTR"),
            "quantity" to Schema.double(description = "Quantity (default 1.0 if single item)"),
            "unitPriceRupees" to Schema.double(description = "Unit rate/price in INR rupees before GST if shown"),
            "mrpRupees" to Schema.double(description = "MRP in INR rupees if printed"),
            "discountPercent" to Schema.double(description = "Line discount percent 0..100"),
            "gstRatePercent" to Schema.integer(description = "Applicable GST slab: 0, 5, 12, 18, or 28"),
            "taxableRupees" to Schema.double(description = "Line taxable value in INR rupees"),
            "lineTotalRupees" to Schema.double(description = "Total line amount in INR rupees")
        ),
        optionalProperties = listOf(
            "sku", "barcode", "brand", "category", "hsnSacCode", "unit",
            "mrpRupees", "discountPercent", "gstRatePercent", "taxableRupees", "lineTotalRupees"
        )
    )

    private val documentSchema = Schema.obj(
        properties = mapOf(
            "partyOrMerchantName" to Schema.string(description = "Supplier, vendor, merchant, or brand name"),
            "invoiceNumber" to Schema.string(description = "Invoice, bill, or document reference number"),
            "invoiceDate" to Schema.string(description = "Document date in YYYY-MM-DD format if visible"),
            "dueDate" to Schema.string(description = "Due date in YYYY-MM-DD format if visible"),
            "gstin" to Schema.string(description = "15-character Indian GSTIN of supplier/vendor if printed"),
            "stateName" to Schema.string(description = "Indian state name if printed"),
            "paymentTerms" to Schema.string(description = "Payment terms such as Net 30 Days or Due on Receipt"),
            "suggestedCategory" to Schema.enumeration(
                values = ExpenseCategory.primarySelectable.map { it.name },
                description = "Best matching expense category for receipts"
            ),
            "subtotalRupees" to Schema.double(description = "Subtotal before tax/discount in INR rupees"),
            "discountRupees" to Schema.double(description = "Total discount in INR rupees"),
            "taxableRupees" to Schema.double(description = "Total taxable amount in INR rupees"),
            "cgstRupees" to Schema.double(description = "CGST amount in INR rupees"),
            "sgstRupees" to Schema.double(description = "SGST/UTGST amount in INR rupees"),
            "igstRupees" to Schema.double(description = "IGST amount in INR rupees"),
            "totalGstRupees" to Schema.double(description = "Total GST/tax amount in INR rupees"),
            "grandTotalRupees" to Schema.double(description = "Grand total payable in INR rupees"),
            "notes" to Schema.string(description = "Short 1-line summary of the document"),
            "confidence" to Schema.enumeration(
                values = listOf("High", "Medium", "Low"),
                description = "Overall legibility and OCR confidence"
            ),
            "warnings" to Schema.array(
                items = Schema.string(),
                description = "List of blurred, ambiguous, or missing fields that need manual double-checking"
            ),
            "lineItems" to Schema.array(
                items = lineItemSchema,
                description = "Extracted invoice line items or product catalog entries"
            )
        ),
        optionalProperties = listOf(
            "invoiceNumber", "invoiceDate", "dueDate", "gstin", "stateName", "paymentTerms",
            "subtotalRupees", "discountRupees", "taxableRupees", "cgstRupees", "sgstRupees",
            "igstRupees", "totalGstRupees", "grandTotalRupees", "notes", "warnings", "lineItems"
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = documentSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    override suspend fun extractDocument(
        bitmap: Bitmap,
        documentType: ScannedDocumentType
    ): Result<ExtractedDocumentData> {
        val scaled = FirebaseReceiptOcrService.scaleForOcr(bitmap, maxDim = 1440)
        val typeInstruction = when (documentType) {
            ScannedDocumentType.PURCHASE_INVOICE ->
                "This is an Indian GST Purchase Invoice. Extract supplier details, GSTIN, invoice number, date, tax breakdown (CGST/SGST/IGST), grand total, and EVERY line item with HSN, quantity, rate, and GST slab."
            ScannedDocumentType.EXPENSE_RECEIPT ->
                "This is an Indian business Expense Receipt or utility bill. Extract merchant name, invoice/receipt number, date, GSTIN, total payable, GST tax amount separately from taxable value, best matching expense category, and summary line items."
            ScannedDocumentType.SUPPLIER_BILL ->
                "This is an Indian Supplier Bill / wholesale credit invoice. Extract supplier name, GSTIN, bill number, date, due date/payment terms, tax split, total payable, and all product lines."
            ScannedDocumentType.PRODUCT_DOCUMENT ->
                "This is a Product Document (price list, catalog, packaging label, or spec sheet). Populate lineItems with every visible product name, SKU, barcode, brand, category, HSN, unit, MRP, purchase/selling rate, and GST slab."
        }
        val prompt = content {
            image(scaled)
            text(
                "$typeInstruction\n" +
                    "Rules: Return exact printed figures in INR rupees without inventing missing values. " +
                    "Flag any unreadable, cropped, or inconsistent totals inside the warnings array."
            )
        }
        return try {
            val rawJson = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(
                    IllegalStateException("Document OCR returned an empty response. Please retry with a clearer photo.")
                )
            }
            Result.success(parseDocumentJson(rawJson, documentType))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Document OCR timed out after fallback", e)
            Result.failure(
                IllegalStateException("Document extraction timed out. Please retry with a sharper, well-lit image.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Document OCR failed", e)
            Result.failure(e)
        }
    }

    private fun parseDocumentJson(
        jsonString: String,
        documentType: ScannedDocumentType
    ): ExtractedDocumentData {
        val json = JSONObject(jsonString)
        val gstin = json.optString("gstin", "").trim().uppercase().take(15)
        val stateName = json.optString("stateName", "").trim()
        val inferredStateCode = when {
            gstin.length >= 2 && gstin.substring(0, 2).all { it.isDigit() } -> gstin.substring(0, 2)
            stateName.isNotBlank() -> IndianStates.all.firstOrNull {
                it.name.equals(stateName, ignoreCase = true)
            }?.code ?: "27"
            else -> "27"
        }

        val itemsArray = json.optJSONArray("lineItems")
        val lineItems = buildList {
            if (itemsArray != null) {
                for (i in 0 until itemsArray.length()) {
                    val obj = itemsArray.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim().take(150)
                    if (name.isBlank()) continue
                    val rawQty = obj.optDouble("quantity", 1.0).takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                    val unitPricePaise = rupeesToPaise(obj.optDouble("unitPriceRupees", 0.0))
                    val mrpPaise = rupeesToPaise(obj.optDouble("mrpRupees", 0.0))
                    val rawGst = obj.optInt("gstRatePercent", 0)
                    val gstRate = if (rawGst in VALID_GST_SLABS) rawGst else 0
                    val disc = obj.optDouble("discountPercent", 0.0).takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0
                    val qtyMillis = (rawQty * 1000.0).toLong().coerceAtLeast(1L)
                    val parsedTaxable = rupeesToPaise(obj.optDouble("taxableRupees", 0.0))
                    val computedTaxable = if (parsedTaxable > 0L) {
                        parsedTaxable
                    } else {
                        ((unitPricePaise * qtyMillis) / 1000.0 * (1.0 - disc / 100.0)).toLong().coerceAtLeast(0L)
                    }
                    val parsedTotal = rupeesToPaise(obj.optDouble("lineTotalRupees", 0.0))
                    val computedTotal = if (parsedTotal > 0L) {
                        parsedTotal
                    } else {
                        computedTaxable + (computedTaxable * gstRate) / 100L
                    }
                    add(
                        ExtractedLineItem(
                            name = name,
                            sku = obj.optString("sku", "").trim().uppercase().take(64),
                            barcode = obj.optString("barcode", "").trim().uppercase().take(64),
                            brand = obj.optString("brand", "").trim().take(60),
                            category = obj.optString("category", "").trim().take(60),
                            hsnSacCode = obj.optString("hsnSacCode", "").trim().take(16),
                            unit = obj.optString("unit", "PCS").trim().uppercase().ifBlank { "PCS" }.take(20),
                            quantityMillis = qtyMillis,
                            unitPricePaise = unitPricePaise,
                            mrpPaise = mrpPaise,
                            discountPercent = disc,
                            gstRatePercent = gstRate,
                            taxablePaise = computedTaxable,
                            lineTotalPaise = computedTotal
                        )
                    )
                }
            }
        }

        val warningsArray = json.optJSONArray("warnings")
        val warnings = buildList {
            if (warningsArray != null) {
                for (i in 0 until warningsArray.length()) {
                    val w = warningsArray.optString(i, "").trim()
                    if (w.isNotBlank()) add(w.take(200))
                }
            }
        }

        val cgst = rupeesToPaise(json.optDouble("cgstRupees", 0.0))
        val sgst = rupeesToPaise(json.optDouble("sgstRupees", 0.0))
        val igst = rupeesToPaise(json.optDouble("igstRupees", 0.0))
        val rawTotalGst = rupeesToPaise(json.optDouble("totalGstRupees", 0.0))
        val totalGst = if (rawTotalGst > 0L) rawTotalGst else (cgst + sgst + igst)
        val rawGrand = rupeesToPaise(json.optDouble("grandTotalRupees", 0.0))
        val rawTaxable = rupeesToPaise(json.optDouble("taxableRupees", 0.0))
        val taxable = when {
            rawTaxable > 0L -> rawTaxable
            lineItems.isNotEmpty() -> lineItems.sumOf { it.taxablePaise }
            rawGrand > totalGst -> rawGrand - totalGst
            else -> 0L
        }
        val grand = when {
            rawGrand > 0L -> rawGrand
            lineItems.isNotEmpty() -> lineItems.sumOf { it.lineTotalPaise }
            else -> taxable + totalGst
        }

        val rawTerms = json.optString("paymentTerms", "").trim()
        val matchedTerms = Party.PAYMENT_TERMS_OPTIONS.firstOrNull {
            it.equals(rawTerms, ignoreCase = true)
        } ?: "Due on Receipt"

        return ExtractedDocumentData(
            documentType = documentType,
            partyOrMerchantName = json.optString("partyOrMerchantName", "").trim().take(150),
            invoiceNumber = json.optString("invoiceNumber", "").trim().take(40),
            invoiceDateIso = json.optString("invoiceDate", "").trim().take(16),
            dueDateIso = json.optString("dueDate", "").trim().take(16),
            gstin = gstin,
            stateCode = inferredStateCode,
            paymentTerms = matchedTerms,
            suggestedCategory = ExpenseCategory.fromRaw(
                json.optString("suggestedCategory", ExpenseCategory.MISCELLANEOUS.name)
            ),
            subtotalPaise = rupeesToPaise(json.optDouble("subtotalRupees", 0.0)),
            discountPaise = rupeesToPaise(json.optDouble("discountRupees", 0.0)),
            taxablePaise = taxable,
            cgstPaise = cgst,
            sgstPaise = sgst,
            igstPaise = igst,
            totalGstPaise = totalGst,
            grandTotalPaise = grand,
            notes = json.optString("notes", "").trim().take(300),
            confidenceLabel = json.optString("confidence", "Medium").ifBlank { "Medium" },
            warnings = warnings,
            lineItems = lineItems
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary document OCR model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary document OCR model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    companion object {
        private const val TAG = "DocIntelService"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val VALID_GST_SLABS = setOf(0, 5, 12, 18, 28)
        private val TRANSIENT_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )

        fun rupeesToPaise(value: Double): Long {
            if (!value.isFinite() || value <= 0.0) return 0L
            return BigDecimal.valueOf(value)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .toLong()
                .coerceAtLeast(0L)
        }

        fun decodeUriToBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                }
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
            }
        }.getOrNull()

        fun createScanTempFile(context: Context): File {
            val dir = File(context.cacheDir, "scans").apply { mkdirs() }
            return File(dir, "doc_${System.currentTimeMillis()}.jpg")
        }

        fun decodeFileBitmap(file: File): Bitmap? = runCatching {
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()
    }
}
