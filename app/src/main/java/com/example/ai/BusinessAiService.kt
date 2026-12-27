package com.example.ai

import android.util.Log
import com.example.data.model.BusinessProfile
import com.example.domain.accounting.DeterministicBusinessSummary
import com.example.domain.accounting.FinancialCalculator
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

sealed interface AiInsightState {
    data object Idle : AiInsightState
    data object Loading : AiInsightState
    data class Streaming(val partialText: String) : AiInsightState
    data class Success(val fullText: String) : AiInsightState
    data class Error(val message: String) : AiInsightState
}

interface BusinessAiService {
    fun streamBusinessInsight(
        business: BusinessProfile,
        summary: DeterministicBusinessSummary,
        question: String
    ): Flow<AiInsightState>
}

class FirebaseBusinessAiService : BusinessAiService {
    private val systemPrompt = content {
        text(
            """
            You are VyaparOS AI Business Analyst for Indian SMBs.
            CRITICAL RULES:
            1. Never calculate, alter, or invent financial totals or GST amounts. Use ONLY the verified deterministic figures provided in the business snapshot.
            2. Provide concise, actionable, Indian-SMB-relevant insights on cash flow, working capital, GST input-output balance, inventory reorder risk, and profit margins.
            3. Format amounts in INR (₹) exactly as provided. Keep responses crisp with short sections and bullet points.
            """.trimIndent()
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )

    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    override fun streamBusinessInsight(
        business: BusinessProfile,
        summary: DeterministicBusinessSummary,
        question: String
    ): Flow<AiInsightState> = flow {
        emit(AiInsightState.Loading)
        val groundedPrompt = buildGroundedPrompt(business, summary, question)
        try {
            val fullText = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(groundedPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(AiInsightState.Streaming(buffer.toString()))
                    }
                }
                buffer.toString()
            }
            if (fullText.isNotBlank()) {
                emit(AiInsightState.Success(fullText))
            } else {
                emit(AiInsightState.Error("AI Analyst returned an empty response. Please try again."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI insight timed out after fallback attempt", e)
            emit(AiInsightState.Error("AI request timed out. Please check your connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI insight generation failed", e)
            emit(AiInsightState.Error(e.localizedMessage ?: "AI analysis failed."))
        }
    }

    private fun buildGroundedPrompt(
        business: BusinessProfile,
        summary: DeterministicBusinessSummary,
        question: String
    ): String {
        val gstStatus = if (business.gstin.isNullOrBlank()) "Unregistered / Composition: ${business.compositionScheme}" else "GSTIN ${business.gstin}"
        return """
            BUSINESS PROFILE:
            - Name: ${business.name}
            - Type: ${business.parsedBusinessType.label}
            - State: ${business.stateName} (${business.stateCode})
            - Tax Registration: $gstStatus

            DETERMINISTIC FINANCIAL SNAPSHOT (AUTHORITATIVE):
            - Net Sales (Taxable): ${FinancialCalculator.formatInrPaise(summary.totalSalesPaise)}
            - Net Purchases (Taxable): ${FinancialCalculator.formatInrPaise(summary.totalPurchasesPaise)}
            - Operating Expenses: ${FinancialCalculator.formatInrPaise(summary.totalExpensesPaise)}
            - Gross Profit: ${FinancialCalculator.formatInrPaise(summary.grossProfitPaise)}
            - Net Profit: ${FinancialCalculator.formatInrPaise(summary.netProfitPaise)}
            - Output GST Liability: ${FinancialCalculator.formatInrPaise(summary.outputGstPaise)}
            - Input Tax Credit (ITC): ${FinancialCalculator.formatInrPaise(summary.inputGstCreditPaise)}
            - Net GST Payable: ${FinancialCalculator.formatInrPaise(summary.netGstPayablePaise)}
            - Receivables Outstanding: ${FinancialCalculator.formatInrPaise(summary.receivablesPaise)}
            - Payables Outstanding: ${FinancialCalculator.formatInrPaise(summary.payablesPaise)}
            - Active SKUs: ${summary.activeProductsCount} (Low-stock alerts: ${summary.lowStockCount})
            - Inventory Valuation (at cost): ${FinancialCalculator.formatInrPaise(summary.inventoryValuationPaise)}
            - Customers: ${summary.customersCount}, Suppliers: ${summary.suppliersCount}

            OWNER QUESTION:
            $question
        """.trimIndent()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private companion object {
        const val TAG = "VyaparAiService"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
