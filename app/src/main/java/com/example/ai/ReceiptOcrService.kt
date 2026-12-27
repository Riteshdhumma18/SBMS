package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.model.ExpenseCategory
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
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max

data class ExtractedReceiptData(
    val merchantName: String = "",
    val invoiceDateIso: String = "",
    val invoiceNumber: String = "",
    val totalAmountPaise: Long = 0L,
    val taxAmountPaise: Long = 0L,
    val gstin: String = "",
    val suggestedCategory: ExpenseCategory = ExpenseCategory.MISCELLANEOUS,
    val notes: String = ""
)

sealed interface ReceiptOcrState {
    data object Idle : ReceiptOcrState
    data object Extracting : ReceiptOcrState
    data class Extracted(val data: ExtractedReceiptData) : ReceiptOcrState
    data class Error(val message: String) : ReceiptOcrState
}

interface ReceiptOcrService {
    suspend fun extractReceipt(bitmap: Bitmap): Result<ExtractedReceiptData>
}

/**
 * Extracts structured Indian receipt fields via Firebase AI Logic multimodal Gemini models.
 * CRITICAL: Extracted fields are ALWAYS returned for explicit user review and confirmation —
 * AI text NEVER creates accounting entries or saves expenses directly.
 */
class FirebaseReceiptOcrService : ReceiptOcrService {
    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "merchantName" to Schema.string(description = "Merchant or vendor name on receipt"),
            "invoiceDate" to Schema.string(description = "Receipt date in YYYY-MM-DD format if visible"),
            "invoiceNumber" to Schema.string(description = "Invoice, bill, or receipt number if visible"),
            "totalAmountRupees" to Schema.double(description = "Grand total payable amount in INR rupees including tax"),
            "taxAmountRupees" to Schema.double(description = "Total GST/tax amount in INR rupees (0 if none)"),
            "gstin" to Schema.string(description = "15-character Indian GSTIN if printed"),
            "suggestedCategory" to Schema.enumeration(
                values = ExpenseCategory.primarySelectable.map { it.name },
                description = "Best matching expense category"
            ),
            "notes" to Schema.string(description = "Short 1-line summary of items/services billed")
        ),
        optionalProperties = listOf("invoiceDate", "invoiceNumber", "taxAmountRupees", "gstin", "notes")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = receiptSchema
        maxOutputTokens = 4096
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

    override suspend fun extractReceipt(bitmap: Bitmap): Result<ExtractedReceiptData> {
        val scaled = scaleForOcr(bitmap, maxDim = 1280)
        val prompt = content {
            image(scaled)
            text(
                "Extract structured data from this Indian business expense receipt or GST bill. " +
                    "Return exact printed numbers in INR rupees. If a field is unreadable, omit it or use empty string."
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
                return Result.failure(IllegalStateException("OCR returned an empty response. Please retry or enter manually."))
            }
            Result.success(parseReceiptJson(rawJson))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receipt OCR timed out after fallback", e)
            Result.failure(IllegalStateException("Receipt scan timed out. Please retry with a clearer photo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Receipt OCR failed", e)
            Result.failure(e)
        }
    }

    private fun parseReceiptJson(jsonString: String): ExtractedReceiptData {
        val json = JSONObject(jsonString)
        val totalRupees = json.optDouble("totalAmountRupees", 0.0).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val taxRupees = json.optDouble("taxAmountRupees", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val catRaw = json.optString("suggestedCategory", ExpenseCategory.MISCELLANEOUS.name)
        return ExtractedReceiptData(
            merchantName = json.optString("merchantName", "").trim().take(150),
            invoiceDateIso = json.optString("invoiceDate", "").trim().take(16),
            invoiceNumber = json.optString("invoiceNumber", "").trim().take(40),
            totalAmountPaise = BigDecimal.valueOf(totalRupees)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .toLong(),
            taxAmountPaise = BigDecimal.valueOf(taxRupees)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .toLong(),
            gstin = json.optString("gstin", "").trim().uppercase().take(15),
            suggestedCategory = ExpenseCategory.fromRaw(catRaw),
            notes = json.optString("notes", "").trim().take(240)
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
            Log.w(TAG, "Primary OCR model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary OCR model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    companion object {
        private const val TAG = "ReceiptOcrService"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )

        fun scaleForOcr(source: Bitmap, maxDim: Int = 1280): Bitmap {
            val largest = max(source.width, source.height)
            if (largest <= maxDim || largest <= 0) return source
            val scale = maxDim.toFloat() / largest.toFloat()
            val w = (source.width * scale).toInt().coerceAtLeast(1)
            val h = (source.height * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(source, w, h, true)
        }

        /**
         * Compresses a receipt thumbnail strictly <= 100 KB Base64 so it safely fits inside
         * Firestore security rules (<= 120,000 chars) and stays isolated to the business document.
         */
        fun encodeReceiptThumbnailBase64(source: Bitmap, maxBytes: Int = 78_000): String? {
            val scaled = scaleForOcr(source, maxDim = 640)
            for (quality in listOf(72, 56, 42, 28)) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val bytes = out.toByteArray()
                if (bytes.size <= maxBytes) {
                    return Base64.encodeToString(bytes, Base64.NO_WRAP)
                }
            }
            return null
        }
    }
}
