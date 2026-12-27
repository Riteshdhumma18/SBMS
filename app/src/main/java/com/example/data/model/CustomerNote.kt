package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CustomerNoteType(val label: String) {
    GENERAL("General"),
    FOLLOW_UP("Follow-up"),
    CALL("Call Log"),
    PAYMENT("Payment"),
    PREFERENCE("Preference");

    companion object {
        fun fromRaw(raw: String?): CustomerNoteType =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

@Keep
@IgnoreExtraProperties
data class CustomerNote(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val customerId: String = "",
    val customerName: String = "",
    val noteType: String = CustomerNoteType.GENERAL.name,
    val content: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val noteDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedNoteType: CustomerNoteType
        get() = CustomerNoteType.fromRaw(noteType)

    val effectiveDateMillis: Long
        get() = noteDateMillis.takeIf { it > 0L }
            ?: createdAt?.toDate()?.time
            ?: 0L

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        authorName: String
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("customerId", customerId.trim().take(128))
        put("customerName", customerName.trim().take(150))
        put("noteType", CustomerNoteType.fromRaw(noteType).name)
        put("content", content.trim().take(1000))
        put("actorUid", ownerUid)
        put("actorName", authorName.trim().ifBlank { "Team Member" }.take(120))
        put("noteDateMillis", noteDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
