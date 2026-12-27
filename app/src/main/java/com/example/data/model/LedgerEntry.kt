package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AccountType(val label: String) {
    ASSET("Asset"),
    LIABILITY("Liability"),
    EQUITY("Equity"),
    INCOME("Income"),
    EXPENSE("Expense");

    companion object {
        fun fromRaw(raw: String?): AccountType =
            entries.firstOrNull { it.name == raw } ?: ASSET
    }
}

enum class ReferenceType(val label: String) {
    INVOICE("Sales Invoice"),
    PURCHASE("Purchase Bill"),
    EXPENSE("Expense Voucher"),
    PAYMENT("Payment Receipt"),
    MANUAL("Journal Entry");

    companion object {
        fun fromRaw(raw: String?): ReferenceType =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val accountCode: String = "",
    val accountName: String = "",
    val accountType: String = AccountType.ASSET.name,
    val debitPaise: Long = 0L,
    val creditPaise: Long = 0L,
    val referenceType: String = ReferenceType.MANUAL.name,
    val referenceId: String? = null,
    val narration: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String, targetBusinessId: String, members: List<String> = listOf(ownerUid)): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("accountCode", accountCode.trim().take(32))
        put("accountName", accountName.trim().take(100))
        put("accountType", AccountType.fromRaw(accountType).name)
        put("debitPaise", debitPaise.coerceAtLeast(0L))
        put("creditPaise", creditPaise.coerceAtLeast(0L))
        put("referenceType", ReferenceType.fromRaw(referenceType).name)
        referenceId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("referenceId", it.take(128)) }
        put("narration", narration.trim().ifBlank { "Entry" }.take(300))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
