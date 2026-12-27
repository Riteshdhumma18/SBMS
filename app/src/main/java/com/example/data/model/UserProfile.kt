package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val phone: String? = null,
    val designation: String? = null,
    val activeBusinessId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = buildMap {
        put("userId", userId)
        put("displayName", displayName.trim().ifBlank { "Business Owner" }.take(100))
        email?.trim()?.takeIf { it.isNotBlank() }?.let { put("email", it.take(150)) }
        phone?.trim()?.takeIf { it.isNotBlank() }?.let { put("phone", it.take(20)) }
        designation?.trim()?.takeIf { it.isNotBlank() }?.let { put("designation", it.take(80)) }
        activeBusinessId?.trim()?.takeIf { it.isNotBlank() }?.let { put("activeBusinessId", it.take(128)) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toProfileUpdateMap(): Map<String, Any> = buildMap {
        put("displayName", displayName.trim().ifBlank { "Business Owner" }.take(100))
        phone?.trim()?.takeIf { it.isNotBlank() }?.let { put("phone", it.take(20)) }
        designation?.trim()?.takeIf { it.isNotBlank() }?.let { put("designation", it.take(80)) }
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
