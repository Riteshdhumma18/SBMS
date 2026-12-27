package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StockMovementType(val label: String, val isInward: Boolean) {
    OPENING_STOCK("Opening Stock", true),
    STOCK_IN("Stock In", true),
    STOCK_OUT("Stock Out", false),
    STOCK_ADJUSTMENT("Stock Adjustment", true),
    PURCHASE("Purchase Inward", true),
    SALE("Sales Deduction", false),
    SALES_RETURN("Sales Return", true),
    PURCHASE_RETURN("Purchase Return", false),
    TRANSFER_IN("Branch Transfer In", true),
    TRANSFER_OUT("Branch Transfer Out", false);

    companion object {
        fun fromRaw(raw: String?): StockMovementType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STOCK_ADJUSTMENT
    }
}

enum class StockReferenceType(val label: String) {
    PRODUCT("Product Setup"),
    INVOICE("Invoice / Bill"),
    MANUAL("Manual Entry"),
    TRANSFER("Branch Transfer"),
    IMPORT("CSV Import");

    companion object {
        fun fromRaw(raw: String?): StockReferenceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val productId: String = "",
    val productName: String = "",
    val sku: String = "",
    val barcode: String = "",
    val movementType: String = StockMovementType.STOCK_IN.name,
    val quantityDeltaMillis: Long = 0L,
    val previousStockMillis: Long = 0L,
    val newStockMillis: Long = 0L,
    val unitCostPaise: Long = 0L,
    val weightedAvgCostAfterPaise: Long = 0L,
    val branchId: String = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
    val branchName: String = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
    val counterpartyBranchId: String? = null,
    val counterpartyBranchName: String? = null,
    val referenceType: String = StockReferenceType.MANUAL.name,
    val referenceId: String = "",
    val idempotencyKey: String? = null,
    val notes: String? = null,
    val actorUid: String = "",
    val movementDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMovementType: StockMovementType
        get() = StockMovementType.fromRaw(movementType)

    val parsedReferenceType: StockReferenceType
        get() = StockReferenceType.fromRaw(referenceType)

    val effectiveDateMillis: Long
        get() = if (movementDateMillis > 0L) movementDateMillis else (createdAt?.toDate()?.time ?: 0L)

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        actorUserId: String
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("productId", productId.trim().take(128))
        put("productName", productName.trim().ifBlank { "Product" }.take(150))
        put("sku", sku.trim().uppercase().ifBlank { "SKU" }.take(64))
        if (barcode.isNotBlank()) put("barcode", barcode.trim().uppercase().take(64))
        put("movementType", parsedMovementType.name)
        put("quantityDeltaMillis", quantityDeltaMillis)
        put("previousStockMillis", previousStockMillis.coerceAtLeast(0L))
        put("newStockMillis", newStockMillis.coerceAtLeast(0L))
        put("unitCostPaise", unitCostPaise.coerceAtLeast(0L))
        put("weightedAvgCostAfterPaise", weightedAvgCostAfterPaise.coerceAtLeast(0L))
        put("branchId", branchId.ifBlank { BranchLocation.DEFAULT_MAIN_BRANCH_ID }.take(64))
        put("branchName", branchName.ifBlank { BranchLocation.DEFAULT_MAIN_BRANCH_NAME }.take(100))
        counterpartyBranchId?.takeIf { it.isNotBlank() }?.let { put("counterpartyBranchId", it.take(64)) }
        counterpartyBranchName?.takeIf { it.isNotBlank() }?.let { put("counterpartyBranchName", it.take(100)) }
        put("referenceType", parsedReferenceType.name)
        if (referenceId.isNotBlank()) put("referenceId", referenceId.take(128))
        idempotencyKey?.takeIf { it.isNotBlank() }?.let { put("idempotencyKey", it.take(160)) }
        notes?.takeIf { it.isNotBlank() }?.let { put("notes", it.trim().take(500)) }
        put("actorUid", actorUserId)
        put("movementDateMillis", movementDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

object StockLockRecord {
    fun sanitizeLockId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "lock_${System.currentTimeMillis()}" }

    fun toCreateMap(
        businessId: String,
        memberUids: List<String>,
        actorUid: String,
        referenceId: String,
        movementType: String
    ): Map<String, Any> = mapOf(
        "businessId" to businessId,
        "memberUids" to memberUids.distinct().take(50),
        "actorUid" to actorUid,
        "referenceId" to referenceId.take(128),
        "movementType" to movementType.take(40),
        "createdAt" to FieldValue.serverTimestamp()
    )
}
