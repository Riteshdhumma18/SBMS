package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class EmployeeActivityCategory(val label: String) {
    EMPLOYEE("Employees"),
    PERMISSION("Permissions"),
    BRANCH("Branches"),
    TRANSFER("Transfers"),
    SECURITY("Security");

    companion object {
        fun fromRaw(raw: String?): EmployeeActivityCategory =
            entries.firstOrNull { it.name == raw } ?: EMPLOYEE
    }
}

enum class EmployeeActivityAction(val label: String, val category: EmployeeActivityCategory) {
    EMPLOYEE_CREATED("Employee Created", EmployeeActivityCategory.EMPLOYEE),
    EMPLOYEE_INVITED("Employee Invited", EmployeeActivityCategory.EMPLOYEE),
    EMPLOYEE_UPDATED("Employee Updated", EmployeeActivityCategory.EMPLOYEE),
    ROLE_CHANGED("Role Changed", EmployeeActivityCategory.PERMISSION),
    PERMISSIONS_UPDATED("Permissions Updated", EmployeeActivityCategory.PERMISSION),
    ACCOUNT_DISABLED("Account Disabled", EmployeeActivityCategory.SECURITY),
    ACCOUNT_ENABLED("Account Enabled", EmployeeActivityCategory.SECURITY),
    BRANCH_CREATED("Branch Created", EmployeeActivityCategory.BRANCH),
    BRANCH_UPDATED("Branch Updated", EmployeeActivityCategory.BRANCH),
    STOCK_TRANSFERRED("Stock Transferred", EmployeeActivityCategory.TRANSFER),
    BRANCH_REPORT_VIEWED("Branch Report Viewed", EmployeeActivityCategory.BRANCH),
    ACCESS_DENIED("Access Denied", EmployeeActivityCategory.SECURITY);

    companion object {
        fun fromRaw(raw: String?): EmployeeActivityAction =
            entries.firstOrNull { it.name == raw } ?: EMPLOYEE_UPDATED
    }
}

/**
 * Immutable audit trail record for employee management, permissions, branches & stock transfers.
 */
@Keep
@IgnoreExtraProperties
data class EmployeeActivityLog(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val actorUid: String = "",
    val actorName: String = "",
    val actorRole: String = UserRole.OWNER.name,
    val targetEmployeeId: String? = null,
    val targetName: String? = null,
    val branchId: String? = null,
    val branchName: String? = null,
    val action: String = EmployeeActivityAction.EMPLOYEE_UPDATED.name,
    val category: String = EmployeeActivityCategory.EMPLOYEE.name,
    val summary: String = "",
    val eventDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedAction: EmployeeActivityAction get() = EmployeeActivityAction.fromRaw(action)
    val parsedCategory: EmployeeActivityCategory get() = EmployeeActivityCategory.fromRaw(category)
    val effectiveDateMillis: Long get() = if (eventDateMillis > 0L) eventDateMillis else (createdAt?.toDate()?.time ?: 0L)

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        actorUserId: String
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("actorUid", actorUserId)
        put("actorName", actorName.trim().ifBlank { "Team Member" }.take(120))
        put("actorRole", UserRole.fromRaw(actorRole).name)
        targetEmployeeId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("targetEmployeeId", it.take(128)) }
        targetName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("targetName", it.take(120)) }
        branchId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchId", it.take(64)) }
        branchName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchName", it.take(100)) }
        val act = parsedAction
        put("action", act.name)
        put("category", act.category.name)
        put("summary", summary.trim().ifBlank { act.label }.take(400))
        put("eventDateMillis", eventDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

enum class StockTransferStatus(val label: String) {
    COMPLETED("Completed"),
    IN_TRANSIT("In Transit"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): StockTransferStatus =
            entries.firstOrNull { it.name == raw } ?: COMPLETED
    }
}

/**
 * First-class inter-branch stock transfer document for audit and tracking.
 * Always paired atomically with TRANSFER_OUT and TRANSFER_IN StockMovements.
 */
@Keep
@IgnoreExtraProperties
data class StockTransferRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val transferNumber: String = "",
    val productId: String = "",
    val productName: String = "",
    val sku: String = "",
    val unit: String = "PCS",
    val sourceBranchId: String = "",
    val sourceBranchName: String = "",
    val targetBranchId: String = "",
    val targetBranchName: String = "",
    val quantityMillis: Long = 0L,
    val unitCostPaise: Long = 0L,
    val totalValuePaise: Long = 0L,
    val status: String = StockTransferStatus.COMPLETED.name,
    val notes: String? = null,
    val requestedByUid: String = "",
    val requestedByName: String = "",
    val transferDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: StockTransferStatus get() = StockTransferStatus.fromRaw(status)
    val effectiveDateMillis: Long get() = if (transferDateMillis > 0L) transferDateMillis else (createdAt?.toDate()?.time ?: 0L)

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        actorUserId: String
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("transferNumber", transferNumber.trim().ifBlank { "TRF-${System.currentTimeMillis() % 1_000_000L}" }.take(40))
        put("productId", productId.trim().take(128))
        put("productName", productName.trim().ifBlank { "Product" }.take(150))
        put("sku", sku.trim().uppercase().ifBlank { "SKU" }.take(64))
        put("unit", unit.trim().ifBlank { "PCS" }.take(20))
        put("sourceBranchId", sourceBranchId.trim().take(64))
        put("sourceBranchName", sourceBranchName.trim().take(100))
        put("targetBranchId", targetBranchId.trim().take(64))
        put("targetBranchName", targetBranchName.trim().take(100))
        put("quantityMillis", quantityMillis.coerceAtLeast(1L))
        put("unitCostPaise", unitCostPaise.coerceAtLeast(0L))
        put("totalValuePaise", totalValuePaise.coerceAtLeast(0L))
        put("status", parsedStatus.name)
        notes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it.take(500)) }
        put("requestedByUid", actorUserId)
        put("requestedByName", requestedByName.trim().ifBlank { "Team Member" }.take(120))
        put("transferDateMillis", transferDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
