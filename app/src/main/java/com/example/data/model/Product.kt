package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.roundToLong

enum class StockCostingMethod(val label: String) {
    WEIGHTED_AVERAGE("Weighted Average (WAC)"),
    FIFO("First-In, First-Out (FIFO)");

    companion object {
        fun fromRaw(raw: String?): StockCostingMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WEIGHTED_AVERAGE
    }
}

@Keep
@IgnoreExtraProperties
data class FifoCostLot(
    val qtyMillis: Long = 0L,
    val unitCostPaise: Long = 0L,
    val purchasedAtMillis: Long = 0L,
    val referenceId: String = ""
) {
    fun toMap(): Map<String, Any> = mapOf(
        "qtyMillis" to qtyMillis.coerceAtLeast(0L),
        "unitCostPaise" to unitCostPaise.coerceAtLeast(0L),
        "purchasedAtMillis" to purchasedAtMillis.coerceAtLeast(0L),
        "referenceId" to referenceId.take(128)
    )
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val sku: String = "",
    val barcode: String = "",
    val category: String = "",
    val brand: String = "",
    val description: String = "",
    val hsnSacCode: String = "",
    val unit: String = "PCS",
    val gstRatePercent: Long = 18L,
    val cessPercent: Double = 0.0,
    val purchasePricePaise: Long = 0L,
    val sellingPricePaise: Long = 0L,
    val discountPercent: Double = 0.0,
    val mrpPaise: Long = 0L,
    val openingStockMillis: Long = 0L,
    val stockQuantityMillis: Long = 0L,
    val reorderLevelMillis: Long = 0L,
    val branchStockMillis: Map<String, Long> = emptyMap(),
    val imageBase64: String? = null,
    val expiryDateMillis: Long? = null,
    val costingMethod: String = StockCostingMethod.WEIGHTED_AVERAGE.name,
    val fifoLots: List<FifoCostLot> = emptyList(),
    val lastSoldAtMillis: Long? = null,
    val lastRestockedAtMillis: Long? = null,
    val taxInclusive: Boolean = false,
    val archived: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCostingMethod: StockCostingMethod
        get() = StockCostingMethod.fromRaw(costingMethod)

    val isVisibleActive: Boolean
        get() = active && !archived

    val isOutOfStock: Boolean
        get() = isVisibleActive && stockQuantityMillis <= 0L

    val lowStock: Boolean
        get() = isVisibleActive && stockQuantityMillis <= reorderLevelMillis

    val effectiveSellingPricePaise: Long
        get() {
            val pct = discountPercent.coerceIn(0.0, 100.0)
            if (pct <= 0.0) return sellingPricePaise.coerceAtLeast(0L)
            return (sellingPricePaise.coerceAtLeast(0L) * (1.0 - pct / 100.0))
                .roundToLong()
                .coerceAtLeast(0L)
        }

    fun effectiveBranchStock(defaultBranchId: String = BranchLocation.DEFAULT_MAIN_BRANCH_ID): Map<String, Long> {
        if (branchStockMillis.isNotEmpty()) return branchStockMillis
        return if (stockQuantityMillis > 0L) mapOf(defaultBranchId to stockQuantityMillis) else emptyMap()
    }

    fun stockForBranch(branchId: String): Long =
        effectiveBranchStock()[branchId] ?: 0L

    fun isExpiringSoon(windowDays: Int = 30, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val exp = expiryDateMillis?.takeIf { it > 0L } ?: return false
        if (!isVisibleActive || stockQuantityMillis <= 0L) return false
        return exp <= nowMillis + windowDays * 86_400_000L
    }

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val exp = expiryDateMillis?.takeIf { it > 0L } ?: return false
        if (!isVisibleActive || stockQuantityMillis <= 0L) return false
        return exp <= nowMillis
    }

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String> = listOf(ownerUid)
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("name", name.trim().take(150))
        put("sku", sku.trim().uppercase().take(64))
        put("barcode", barcode.trim().uppercase().take(64))
        put("category", category.trim().take(60))
        put("brand", brand.trim().take(60))
        put("description", description.trim().take(500))
        put("hsnSacCode", hsnSacCode.trim().take(16))
        put("unit", unit.trim().uppercase().ifBlank { "PCS" }.take(20))
        put("gstRatePercent", (gstRatePercent.takeIf { it in listOf(0L, 5L, 12L, 18L, 28L) } ?: 18L))
        put("cessPercent", cessPercent.coerceIn(0.0, 100.0))
        put("purchasePricePaise", purchasePricePaise.coerceAtLeast(0L))
        put("sellingPricePaise", sellingPricePaise.coerceAtLeast(0L))
        put("discountPercent", discountPercent.coerceIn(0.0, 100.0))
        put("mrpPaise", mrpPaise.coerceAtLeast(0L))
        val safeStock = stockQuantityMillis.coerceAtLeast(0L)
        val safeOpening = openingStockMillis.coerceAtLeast(0L)
        put("openingStockMillis", safeOpening)
        put("stockQuantityMillis", safeStock)
        put("reorderLevelMillis", reorderLevelMillis.coerceAtLeast(0L))
        put(
            "branchStockMillis",
            if (branchStockMillis.isNotEmpty()) {
                branchStockMillis.mapValues { (_, v) -> v.coerceAtLeast(0L) }
            } else if (safeStock > 0L) {
                mapOf(BranchLocation.DEFAULT_MAIN_BRANCH_ID to safeStock)
            } else {
                emptyMap<String, Long>()
            }
        )
        imageBase64?.takeIf { it.isNotBlank() && it.length <= 120_000 }?.let { put("imageBase64", it) }
        expiryDateMillis?.takeIf { it > 0L }?.let { put("expiryDateMillis", it) }
        put("costingMethod", parsedCostingMethod.name)
        val initialLots = if (fifoLots.isNotEmpty()) {
            fifoLots.take(200)
        } else if (safeStock > 0L) {
            listOf(
                FifoCostLot(
                    qtyMillis = safeStock,
                    unitCostPaise = purchasePricePaise.coerceAtLeast(0L),
                    purchasedAtMillis = lastRestockedAtMillis ?: System.currentTimeMillis(),
                    referenceId = "OPENING"
                )
            )
        } else {
            emptyList()
        }
        put("fifoLots", initialLots.map { it.toMap() })
        lastSoldAtMillis?.takeIf { it > 0L }?.let { put("lastSoldAtMillis", it) }
        lastRestockedAtMillis?.takeIf { it > 0L }?.let { put("lastRestockedAtMillis", it) }
        put("taxInclusive", taxInclusive)
        put("archived", archived)
        put("active", active && !archived)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("name", name.trim().take(150))
        put("sku", sku.trim().uppercase().take(64))
        put("barcode", barcode.trim().uppercase().take(64))
        put("category", category.trim().take(60))
        put("brand", brand.trim().take(60))
        put("description", description.trim().take(500))
        put("hsnSacCode", hsnSacCode.trim().take(16))
        put("unit", unit.trim().uppercase().ifBlank { "PCS" }.take(20))
        put("gstRatePercent", (gstRatePercent.takeIf { it in listOf(0L, 5L, 12L, 18L, 28L) } ?: 18L))
        put("cessPercent", cessPercent.coerceIn(0.0, 100.0))
        put("purchasePricePaise", purchasePricePaise.coerceAtLeast(0L))
        put("sellingPricePaise", sellingPricePaise.coerceAtLeast(0L))
        put("discountPercent", discountPercent.coerceIn(0.0, 100.0))
        put("mrpPaise", mrpPaise.coerceAtLeast(0L))
        put("openingStockMillis", openingStockMillis.coerceAtLeast(0L))
        put("stockQuantityMillis", stockQuantityMillis.coerceAtLeast(0L))
        put("reorderLevelMillis", reorderLevelMillis.coerceAtLeast(0L))
        if (branchStockMillis.isNotEmpty()) {
            put("branchStockMillis", branchStockMillis.mapValues { (_, v) -> v.coerceAtLeast(0L) })
        }
        put("imageBase64", imageBase64?.takeIf { it.length <= 120_000 }.orEmpty())
        put("expiryDateMillis", expiryDateMillis?.takeIf { it > 0L } ?: 0L)
        put("costingMethod", parsedCostingMethod.name)
        if (fifoLots.isNotEmpty()) {
            put("fifoLots", fifoLots.take(200).map { it.toMap() })
        }
        lastSoldAtMillis?.takeIf { it > 0L }?.let { put("lastSoldAtMillis", it) }
        lastRestockedAtMillis?.takeIf { it > 0L }?.let { put("lastRestockedAtMillis", it) }
        put("taxInclusive", taxInclusive)
        put("archived", archived)
        put("active", active && !archived)
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
