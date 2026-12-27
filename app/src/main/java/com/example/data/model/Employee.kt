package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class EmployeeRole(val label: String, val mappedUserRole: UserRole) {
    OWNER("Owner", UserRole.OWNER),
    MANAGER("Store Manager", UserRole.MANAGER),
    CASHIER("POS Cashier", UserRole.SALESPERSON),
    ACCOUNTANT("Accountant", UserRole.ACCOUNTANT),
    INVENTORY_STAFF("Inventory Staff", UserRole.INVENTORY_MANAGER);

    companion object {
        fun fromRaw(raw: String?): EmployeeRole =
            entries.firstOrNull { it.name == raw } ?: CASHIER

        fun fromUserRole(role: UserRole): EmployeeRole = when (role) {
            UserRole.OWNER -> OWNER
            UserRole.ADMIN, UserRole.MANAGER -> MANAGER
            UserRole.ACCOUNTANT -> ACCOUNTANT
            UserRole.SALESPERSON -> CASHIER
            UserRole.INVENTORY_MANAGER -> INVENTORY_STAFF
        }
    }
}

enum class EmployeeAccountStatus(val label: String) {
    ACTIVE("Active"),
    INVITED("Invited"),
    DISABLED("Disabled");

    companion object {
        fun fromRaw(raw: String?, activeFallback: Boolean = true): EmployeeAccountStatus =
            entries.firstOrNull { it.name == raw } ?: if (activeFallback) ACTIVE else DISABLED
    }
}

@Keep
@IgnoreExtraProperties
data class Employee(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val fullName: String = "",
    val role: String = EmployeeRole.CASHIER.name,
    val phone: String? = null,
    val email: String? = null,
    val monthlySalaryPaise: Long = 0L,
    val active: Boolean = true,
    val linkedUserId: String? = null,
    val assignedBranchId: String? = null,
    val assignedBranchName: String? = null,
    val assignedBranchIds: List<String> = emptyList(),
    val allBranchesAccess: Boolean = false,
    val grantedPermissions: List<String> = emptyList(),
    val permissionOverridesEnabled: Boolean = false,
    val inviteStatus: String = EmployeeAccountStatus.ACTIVE.name,
    val inviteToken: String? = null,
    val invitedByUid: String? = null,
    val lastActiveAtMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: EmployeeRole get() = EmployeeRole.fromRaw(role)
    val parsedAccountStatus: EmployeeAccountStatus
        get() = if (!active) EmployeeAccountStatus.DISABLED
        else EmployeeAccountStatus.fromRaw(inviteStatus, active)

    val effectiveBranchIds: List<String>
        get() = when {
            assignedBranchIds.isNotEmpty() -> assignedBranchIds.distinct()
            !assignedBranchId.isNullOrBlank() -> listOf(assignedBranchId)
            else -> emptyList()
        }

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String> = listOf(ownerUid)
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("fullName", fullName.trim().take(120))
        put("role", EmployeeRole.fromRaw(role).name)
        phone?.trim()?.takeIf { it.isNotEmpty() }?.let { put("phone", it.take(20)) }
        email?.trim()?.takeIf { it.isNotEmpty() }?.let { put("email", it.take(150)) }
        put("monthlySalaryPaise", monthlySalaryPaise.coerceAtLeast(0L))
        put("active", active)
        linkedUserId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("linkedUserId", it.take(128)) }
        assignedBranchId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("assignedBranchId", it.take(64)) }
        assignedBranchName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("assignedBranchName", it.take(100)) }
        if (assignedBranchIds.isNotEmpty()) put("assignedBranchIds", assignedBranchIds.distinct().take(25))
        put("allBranchesAccess", allBranchesAccess)
        if (grantedPermissions.isNotEmpty()) put("grantedPermissions", grantedPermissions.distinct().take(25))
        put("permissionOverridesEnabled", permissionOverridesEnabled)
        put("inviteStatus", EmployeeAccountStatus.fromRaw(inviteStatus, active).name)
        inviteToken?.trim()?.takeIf { it.isNotEmpty() }?.let { put("inviteToken", it.take(64)) }
        invitedByUid?.trim()?.takeIf { it.isNotEmpty() }?.let { put("invitedByUid", it.take(128)) }
        lastActiveAtMillis?.takeIf { it > 0L }?.let { put("lastActiveAtMillis", it) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(members: List<String>): Map<String, Any> = buildMap {
        put("memberUids", members.distinct().take(50))
        put("fullName", fullName.trim().take(120))
        put("role", EmployeeRole.fromRaw(role).name)
        put("phone", phone?.trim().orEmpty().take(20))
        put("email", email?.trim().orEmpty().take(150))
        put("monthlySalaryPaise", monthlySalaryPaise.coerceAtLeast(0L))
        put("active", active)
        put("linkedUserId", linkedUserId?.trim().orEmpty().take(128))
        put("assignedBranchId", assignedBranchId?.trim().orEmpty().take(64))
        put("assignedBranchName", assignedBranchName?.trim().orEmpty().take(100))
        put("assignedBranchIds", assignedBranchIds.distinct().take(25))
        put("allBranchesAccess", allBranchesAccess)
        put("grantedPermissions", grantedPermissions.distinct().take(25))
        put("permissionOverridesEnabled", permissionOverridesEnabled)
        put("inviteStatus", EmployeeAccountStatus.fromRaw(inviteStatus, active).name)
        lastActiveAtMillis?.takeIf { it > 0L }?.let { put("lastActiveAtMillis", it) }
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
