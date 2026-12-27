package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class BranchLocation(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = DEFAULT_MAIN_BRANCH_NAME,
    val code: String = DEFAULT_MAIN_BRANCH_ID,
    val address: String? = null,
    val city: String? = null,
    val stateCode: String? = null,
    val phone: String? = null,
    val managerEmployeeId: String? = null,
    val managerName: String? = null,
    val isPrimary: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("name", name.trim().ifBlank { DEFAULT_MAIN_BRANCH_NAME }.take(100))
        put("code", code.trim().uppercase().ifBlank { DEFAULT_MAIN_BRANCH_ID }.take(24))
        address?.takeIf { it.isNotBlank() }?.let { put("address", it.trim().take(300)) }
        city?.takeIf { it.isNotBlank() }?.let { put("city", it.trim().take(80)) }
        stateCode?.takeIf { it.isNotBlank() }?.let { put("stateCode", it.trim().take(2)) }
        phone?.takeIf { it.isNotBlank() }?.let { put("phone", it.trim().take(20)) }
        managerEmployeeId?.takeIf { it.isNotBlank() }?.let { put("managerEmployeeId", it.trim().take(128)) }
        managerName?.takeIf { it.isNotBlank() }?.let { put("managerName", it.trim().take(120)) }
        put("isPrimary", isPrimary)
        put("active", active)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(members: List<String>? = null): Map<String, Any> = buildMap {
        if (members != null) put("memberUids", members.distinct().take(50))
        put("name", name.trim().ifBlank { DEFAULT_MAIN_BRANCH_NAME }.take(100))
        put("code", code.trim().uppercase().ifBlank { DEFAULT_MAIN_BRANCH_ID }.take(24))
        put("address", address?.trim().orEmpty().take(300))
        put("city", city?.trim().orEmpty().take(80))
        stateCode?.trim()?.takeIf { it.length == 2 }?.let { put("stateCode", it) }
        put("phone", phone?.trim().orEmpty().take(20))
        put("managerEmployeeId", managerEmployeeId?.trim().orEmpty().take(128))
        put("managerName", managerName?.trim().orEmpty().take(120))
        put("isPrimary", isPrimary)
        put("active", active)
        put("updatedAt", FieldValue.serverTimestamp())
    }

    companion object {
        const val DEFAULT_MAIN_BRANCH_ID = "MAIN"
        const val DEFAULT_MAIN_BRANCH_NAME = "Main Store & Godown"

        fun defaultMainBranch(businessId: String = ""): BranchLocation = BranchLocation(
            id = DEFAULT_MAIN_BRANCH_ID,
            businessId = businessId,
            name = DEFAULT_MAIN_BRANCH_NAME,
            code = DEFAULT_MAIN_BRANCH_ID,
            isPrimary = true,
            active = true
        )
    }
}
