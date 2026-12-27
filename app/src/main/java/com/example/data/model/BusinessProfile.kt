package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class BusinessType(val label: String) {
    RETAIL("Retail"),
    WHOLESALE("Wholesale"),
    MANUFACTURING("Manufacturing"),
    DISTRIBUTION("Distribution"),
    SERVICES("Services"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): BusinessType = when (raw) {
            "DISTRIBUTOR" -> DISTRIBUTION
            "SERVICE" -> SERVICES
            "SME" -> OTHER
            else -> entries.firstOrNull { it.name == raw } ?: RETAIL
        }
    }
}

object BusinessCategories {
    val suggestions: List<String> = listOf(
        "Kirana & FMCG",
        "Electronics & Appliances",
        "Textiles & Apparel",
        "Pharmacy & Healthcare",
        "Hardware & Building Materials",
        "Auto Parts & Machinery",
        "Food, Beverage & Bakery",
        "IT, Consulting & Professional Services",
        "Logistics & Warehousing",
        "Other"
    )
}

@Keep
@IgnoreExtraProperties
data class BusinessProfile(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val legalName: String? = null,
    val businessType: String = BusinessType.RETAIL.name,
    val businessCategory: String = "Kirana & FMCG",
    val address: String = "",
    val stateCode: String = "27",
    val stateName: String = "Maharashtra",
    val city: String = "",
    val pinCode: String = "",
    val contactNumber: String = "",
    val email: String = "",
    val gstRegistered: Boolean = false,
    val gstin: String? = null,
    val pan: String? = null,
    val logoBase64: String? = null,
    // Convenience fields surfaced from BusinessSettings / legacy reads
    val invoicePrefix: String = "INV",
    val financialYearStartMonth: Long = 4L,
    val currencyCode: String = "INR",
    val compositionScheme: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedBusinessType: BusinessType
        get() = BusinessType.fromRaw(businessType)

    fun toCreateMap(ownerUid: String): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("ownerName", ownerName.trim().ifBlank { "Owner" }.take(120))
        put("memberUids", listOf(ownerUid))
        put("name", name.trim().take(120))
        legalName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("legalName", it.take(150)) }
        put("businessType", BusinessType.fromRaw(businessType).name)
        put("businessCategory", businessCategory.trim().ifBlank { "Other" }.take(80))
        put("address", address.trim().take(300))
        put("stateCode", stateCode)
        put("stateName", stateName)
        put("city", city.trim().take(80))
        put("pinCode", pinCode.trim().take(6))
        put("contactNumber", contactNumber.trim().take(20))
        put("email", email.trim().take(150))
        put("gstRegistered", gstRegistered)
        if (gstRegistered) {
            gstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("gstin", it.take(15)) }
        }
        pan?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("pan", it.take(10)) }
        logoBase64?.takeIf { it.isNotBlank() }?.let { put("logoBase64", it.take(120_000)) }
        put("invoicePrefix", invoicePrefix.trim().uppercase().ifBlank { "INV" }.take(12))
        put("financialYearStartMonth", financialYearStartMonth.coerceIn(1L, 12L))
        put("currencyCode", "INR")
        put("compositionScheme", compositionScheme)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("ownerName", ownerName.trim().ifBlank { "Owner" }.take(120))
        put("name", name.trim().take(120))
        legalName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("legalName", it.take(150)) }
        put("businessType", BusinessType.fromRaw(businessType).name)
        put("businessCategory", businessCategory.trim().ifBlank { "Other" }.take(80))
        put("address", address.trim().take(300))
        put("stateCode", stateCode)
        put("stateName", stateName)
        put("city", city.trim().take(80))
        put("pinCode", pinCode.trim().take(6))
        put("contactNumber", contactNumber.trim().take(20))
        put("email", email.trim().take(150))
        put("gstRegistered", gstRegistered)
        if (gstRegistered) {
            gstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("gstin", it.take(15)) }
        }
        pan?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("pan", it.take(10)) }
        logoBase64?.takeIf { it.isNotBlank() }?.let { put("logoBase64", it.take(120_000)) }
        put("invoicePrefix", invoicePrefix.trim().uppercase().ifBlank { "INV" }.take(12))
        put("financialYearStartMonth", financialYearStartMonth.coerceIn(1L, 12L))
        put("currencyCode", "INR")
        put("compositionScheme", compositionScheme)
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
