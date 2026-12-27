package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class BusinessSettings(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val financialYearStartMonth: Long = 4L,
    val financialYearLabel: String = "FY 2026-27",
    val invoicePrefix: String = "INV",
    val currencyCode: String = "INR",
    val gstRegistered: Boolean = false,
    val compositionScheme: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "businessId" to businessId,
        "ownerId" to ownerId,
        "memberUids" to memberUids.distinct().take(50),
        "financialYearStartMonth" to financialYearStartMonth.coerceIn(1L, 12L),
        "financialYearLabel" to financialYearLabel.trim().ifBlank { "FY 2026-27" }.take(24),
        "invoicePrefix" to invoicePrefix.trim().uppercase().ifBlank { "INV" }.take(12),
        "currencyCode" to "INR",
        "gstRegistered" to gstRegistered,
        "compositionScheme" to compositionScheme,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "financialYearStartMonth" to financialYearStartMonth.coerceIn(1L, 12L),
        "financialYearLabel" to financialYearLabel.trim().ifBlank { "FY 2026-27" }.take(24),
        "invoicePrefix" to invoicePrefix.trim().uppercase().ifBlank { "INV" }.take(12),
        "currencyCode" to "INR",
        "gstRegistered" to gstRegistered,
        "compositionScheme" to compositionScheme,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        const val GENERAL_DOC_ID = "general"
    }
}
