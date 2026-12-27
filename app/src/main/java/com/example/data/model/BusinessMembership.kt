package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class BusinessMembership(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val userId: String = "",
    val memberUids: List<String> = emptyList(),
    val displayName: String = "",
    val email: String = "",
    val role: String = UserRole.OWNER.name,
    val status: String = MembershipStatus.ACTIVE.name,
    val invitedByUid: String = "",
    val assignedBranchIds: List<String> = emptyList(),
    val allBranchesAccess: Boolean = false,
    val grantedPermissions: List<String> = emptyList(),
    val permissionOverridesEnabled: Boolean = false,
    val disabledReason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
    val parsedStatus: MembershipStatus get() = MembershipStatus.fromRaw(status)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("businessId", businessId)
        put("userId", userId)
        put("memberUids", memberUids.distinct().take(50))
        put("displayName", displayName.trim().ifBlank { "Team Member" }.take(100))
        put("email", email.trim().take(150))
        put("role", UserRole.fromRaw(role).name)
        put("status", MembershipStatus.fromRaw(status).name)
        put("invitedByUid", invitedByUid)
        if (assignedBranchIds.isNotEmpty()) put("assignedBranchIds", assignedBranchIds.distinct().take(25))
        put("allBranchesAccess", allBranchesAccess)
        if (grantedPermissions.isNotEmpty()) put("grantedPermissions", grantedPermissions.distinct().take(25))
        put("permissionOverridesEnabled", permissionOverridesEnabled)
        disabledReason?.trim()?.takeIf { it.isNotEmpty() }?.let { put("disabledReason", it.take(200)) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
