package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PartyType(val label: String) {
    CUSTOMER("Customer"),
    SUPPLIER("Supplier"),
    BOTH("Customer & Supplier");

    companion object {
        fun fromRaw(raw: String?): PartyType =
            entries.firstOrNull { it.name == raw } ?: CUSTOMER
    }
}

@Keep
@IgnoreExtraProperties
data class Party(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val partyType: String = PartyType.CUSTOMER.name,
    val gstin: String? = null,
    val stateCode: String = "27",
    val stateName: String = "Maharashtra",
    val phone: String? = null,
    val email: String? = null,
    val billingAddress: String? = null,
    val contactPerson: String? = null,
    val paymentTerms: String? = null,
    val archived: Boolean = false,
    val customerCategory: String? = null,
    val customerGroup: String? = null,
    val notes: String? = null,
    val registrationDateMillis: Long? = null,
    val creditLimitPaise: Long = 0L,
    val openingBalancePaise: Long = 0L,
    val currentBalancePaise: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPartyType: PartyType
        get() = PartyType.fromRaw(partyType)

    val isSupplierAccount: Boolean
        get() = parsedPartyType == PartyType.SUPPLIER || parsedPartyType == PartyType.BOTH

    val isCustomerAccount: Boolean
        get() = parsedPartyType == PartyType.CUSTOMER || parsedPartyType == PartyType.BOTH

    val effectiveRegistrationDateMillis: Long
        get() = registrationDateMillis?.takeIf { it > 0L }
            ?: createdAt?.toDate()?.time
            ?: 0L

    fun toCreateMap(ownerUid: String, targetBusinessId: String, members: List<String> = listOf(ownerUid)): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("name", name.trim().take(150))
        put("partyType", PartyType.fromRaw(partyType).name)
        gstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("gstin", it.take(15)) }
        put("stateCode", stateCode)
        put("stateName", stateName)
        phone?.trim()?.takeIf { it.isNotEmpty() }?.let { put("phone", it.take(20)) }
        email?.trim()?.takeIf { it.isNotEmpty() }?.let { put("email", it.take(150)) }
        billingAddress?.trim()?.takeIf { it.isNotEmpty() }?.let { put("billingAddress", it.take(300)) }
        contactPerson?.trim()?.takeIf { it.isNotEmpty() }?.let { put("contactPerson", it.take(120)) }
        paymentTerms?.trim()?.takeIf { it.isNotEmpty() }?.let { put("paymentTerms", it.take(64)) }
        put("archived", archived)
        customerCategory?.trim()?.takeIf { it.isNotEmpty() }?.let { put("customerCategory", it.take(64)) }
        customerGroup?.trim()?.takeIf { it.isNotEmpty() }?.let { put("customerGroup", it.take(64)) }
        notes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it.take(1000)) }
        val regDate = registrationDateMillis?.takeIf { it > 0L } ?: System.currentTimeMillis()
        put("registrationDateMillis", regDate)
        put("creditLimitPaise", creditLimitPaise.coerceAtLeast(0L))
        put("openingBalancePaise", openingBalancePaise)
        put("currentBalancePaise", currentBalancePaise)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(members: List<String>): Map<String, Any> = buildMap {
        put("memberUids", members.distinct().take(50))
        put("name", name.trim().take(150))
        put("partyType", PartyType.fromRaw(partyType).name)
        put("gstin", gstin?.trim()?.uppercase().orEmpty().take(15))
        put("stateCode", stateCode)
        put("stateName", stateName)
        put("phone", phone?.trim().orEmpty().take(20))
        put("email", email?.trim().orEmpty().take(150))
        put("billingAddress", billingAddress?.trim().orEmpty().take(300))
        put("contactPerson", contactPerson?.trim().orEmpty().take(120))
        put("paymentTerms", paymentTerms?.trim().orEmpty().take(64))
        put("archived", archived)
        put("customerCategory", customerCategory?.trim().orEmpty().take(64))
        put("customerGroup", customerGroup?.trim().orEmpty().take(64))
        put("notes", notes?.trim().orEmpty().take(1000))
        registrationDateMillis?.takeIf { it > 0L }?.let { put("registrationDateMillis", it) }
        put("creditLimitPaise", creditLimitPaise.coerceAtLeast(0L))
        put("openingBalancePaise", openingBalancePaise)
        put("currentBalancePaise", currentBalancePaise)
        put("updatedAt", FieldValue.serverTimestamp())
    }

    companion object {
        val PAYMENT_TERMS_OPTIONS = listOf(
            "Due on Receipt",
            "Net 7 Days",
            "Net 15 Days",
            "Net 30 Days",
            "Net 45 Days",
            "Net 60 Days",
            "Advance 100%"
        )

        val CUSTOMER_CATEGORIES = listOf(
            "Retail",
            "Wholesale",
            "Distributor",
            "Corporate",
            "VIP",
            "Walk-in"
        )

        val CUSTOMER_GROUPS = listOf(
            "General",
            "Loyalty Gold",
            "Bulk Buyers",
            "Key Accounts",
            "Credit Regulars",
            "Local Retail"
        )

        fun dueDaysForTerms(terms: String?): Int = when (terms?.trim()) {
            "Net 7 Days" -> 7
            "Net 15 Days" -> 15
            "Net 30 Days" -> 30
            "Net 45 Days" -> 45
            "Net 60 Days" -> 60
            else -> 0
        }
    }
}

