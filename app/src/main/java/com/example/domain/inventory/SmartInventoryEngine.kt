package com.example.domain.inventory

import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Product
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType

enum class SmartInventoryBucket(
    val title: String,
    val shortTitle: String,
    val description: String
) {
    LOW_STOCK(
        title = "Low-Stock Products",
        shortTitle = "Low Stock",
        description = "Items at or below reorder threshold requiring replenishment."
    ),
    OUT_OF_STOCK(
        title = "Out-of-Stock Products",
        shortTitle = "Out of Stock",
        description = "Active SKUs with zero available quantity."
    ),
    FAST_MOVING(
        title = "Fast-Moving Products",
        shortTitle = "Fast Moving",
        description = "High-velocity SKUs driving the highest 30-day unit outflow."
    ),
    SLOW_MOVING(
        title = "Slow-Moving Products",
        shortTitle = "Slow Moving",
        description = "Stocked items with minimal sales velocity in the past 30–60 days."
    ),
    DEAD_STOCK(
        title = "Dead Stock",
        shortTitle = "Dead Stock",
        description = "Unsold inventory locked on shelves with no sales in 60+ days."
    ),
    EXPIRING(
        title = "Expiring Products",
        shortTitle = "Expiring",
        description = "Stock approaching or past expiry date within 30 days."
    );

    companion object {
        fun fromKey(raw: String?): SmartInventoryBucket =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LOW_STOCK
    }
}

data class SmartInventoryEntry(
    val product: Product,
    val soldUnits30dMillis: Long = 0L,
    val soldRevenue30dPaise: Long = 0L,
    val lockedCapitalPaise: Long = 0L,
    val statusBadge: String = "",
    val insightDetail: String = ""
)

data class SmartInventoryReport(
    val lowStock: List<SmartInventoryEntry> = emptyList(),
    val outOfStock: List<SmartInventoryEntry> = emptyList(),
    val fastMoving: List<SmartInventoryEntry> = emptyList(),
    val slowMoving: List<SmartInventoryEntry> = emptyList(),
    val deadStock: List<SmartInventoryEntry> = emptyList(),
    val expiring: List<SmartInventoryEntry> = emptyList(),
    val totalValuationPaise: Long = 0L
) {
    fun entriesFor(bucket: SmartInventoryBucket): List<SmartInventoryEntry> = when (bucket) {
        SmartInventoryBucket.LOW_STOCK -> lowStock
        SmartInventoryBucket.OUT_OF_STOCK -> outOfStock
        SmartInventoryBucket.FAST_MOVING -> fastMoving
        SmartInventoryBucket.SLOW_MOVING -> slowMoving
        SmartInventoryBucket.DEAD_STOCK -> deadStock
        SmartInventoryBucket.EXPIRING -> expiring
    }
}

object SmartInventoryEngine {
    private const val DAY_MS = 86_400_000L

    fun analyze(
        products: List<Product>,
        invoices: List<Invoice>,
        stockMovements: List<StockMovement>,
        nowMillis: Long = System.currentTimeMillis()
    ): SmartInventoryReport {
        val visible = products.filter { it.isVisibleActive }
        val cutoff30d = nowMillis - 30L * DAY_MS
        val cutoff60d = nowMillis - 60L * DAY_MS

        val soldQty30d = mutableMapOf<String, Long>()
        val soldRev30d = mutableMapOf<String, Long>()
        val lastSoldSeen = mutableMapOf<String, Long>()

        invoices
            .filter {
                it.parsedStatus != InvoiceStatus.CANCELLED &&
                    it.parsedStatus != InvoiceStatus.DRAFT
            }
            .forEach { inv ->
                val sign = when (inv.parsedType) {
                    InvoiceType.TAX_INVOICE,
                    InvoiceType.BILL_OF_SUPPLY,
                    InvoiceType.POS_RECEIPT -> 1L
                    InvoiceType.CREDIT_NOTE -> -1L
                    else -> 0L
                }
                if (sign != 0L) {
                    val ts = inv.effectiveDateMillis
                    inv.lineItems.forEach { line ->
                        if (line.productId.isNotBlank()) {
                            if (sign > 0L) {
                                lastSoldSeen[line.productId] = maxOf(lastSoldSeen[line.productId] ?: 0L, ts)
                            }
                            if (ts >= cutoff30d || ts == 0L) {
                                soldQty30d[line.productId] =
                                    ((soldQty30d[line.productId] ?: 0L) + sign * line.quantityMillis).coerceAtLeast(0L)
                                soldRev30d[line.productId] =
                                    ((soldRev30d[line.productId] ?: 0L) + sign * line.taxablePaise).coerceAtLeast(0L)
                            }
                        }
                    }
                }
            }

        stockMovements.forEach { mov ->
            if (mov.productId.isNotBlank() && mov.parsedMovementType == StockMovementType.SALE) {
                val ts = mov.effectiveDateMillis
                lastSoldSeen[mov.productId] = maxOf(lastSoldSeen[mov.productId] ?: 0L, ts)
                if ((ts >= cutoff30d || ts == 0L) && (soldQty30d[mov.productId] ?: 0L) == 0L) {
                    val absQty = kotlin.math.abs(mov.quantityDeltaMillis)
                    soldQty30d[mov.productId] = (soldQty30d[mov.productId] ?: 0L) + absQty
                }
            }
        }

        val outOfStock = visible
            .filter { it.isOutOfStock }
            .map { prod ->
                SmartInventoryEntry(
                    product = prod,
                    soldUnits30dMillis = soldQty30d[prod.id] ?: 0L,
                    soldRevenue30dPaise = soldRev30d[prod.id] ?: 0L,
                    lockedCapitalPaise = 0L,
                    statusBadge = "0 ${prod.unit}",
                    insightDetail = "Reorder target: ${formatUnits(prod.reorderLevelMillis)} ${prod.unit}"
                )
            }

        val lowStock = visible
            .filter { it.lowStock }
            .sortedBy { it.stockQuantityMillis }
            .map { prod ->
                val deficit = (prod.reorderLevelMillis - prod.stockQuantityMillis).coerceAtLeast(0L)
                SmartInventoryEntry(
                    product = prod,
                    soldUnits30dMillis = soldQty30d[prod.id] ?: 0L,
                    soldRevenue30dPaise = soldRev30d[prod.id] ?: 0L,
                    lockedCapitalPaise = InventoryCostingEngine.computeProductValuationPaise(prod),
                    statusBadge = if (prod.stockQuantityMillis <= 0L) "OUT" else "LOW",
                    insightDetail = "On hand ${formatUnits(prod.stockQuantityMillis)} / Min ${formatUnits(prod.reorderLevelMillis)} ${prod.unit}" +
                        if (deficit > 0L) " (Short ${formatUnits(deficit)})" else ""
                )
            }

        val withSales30d = visible
            .map { prod -> prod to (soldQty30d[prod.id] ?: 0L) }
            .filter { it.second > 0L }
            .sortedByDescending { it.second }

        val medianVelocity = if (withSales30d.isNotEmpty()) {
            withSales30d[withSales30d.size / 2].second.coerceAtLeast(10_000L)
        } else {
            25_000L
        }
        val fastThreshold = maxOf(medianVelocity, 20_000L)

        val fastMoving = withSales30d
            .filter { (_, qty) -> qty >= fastThreshold }
            .map { (prod, qty) ->
                SmartInventoryEntry(
                    product = prod,
                    soldUnits30dMillis = qty,
                    soldRevenue30dPaise = soldRev30d[prod.id] ?: 0L,
                    lockedCapitalPaise = InventoryCostingEngine.computeProductValuationPaise(prod),
                    statusBadge = "${formatUnits(qty)} SOLD",
                    insightDetail = "30d velocity: ${formatUnits(qty)} ${prod.unit} • Stock ${formatUnits(prod.stockQuantityMillis)}"
                )
            }.orEmpty()

        val fastIds = fastMoving.map { it.product.id }.toSet()

        val deadStock = visible.filter { prod ->
            if (prod.stockQuantityMillis <= 0L) return@filter false
            val lastSale = maxOf(prod.lastSoldAtMillis ?: 0L, lastSoldSeen[prod.id] ?: 0L)
            val createdOrRestocked = prod.lastRestockedAtMillis
                ?: prod.createdAt?.toDate()?.time
                ?: nowMillis
            val noSales60d = (lastSale == 0L && createdOrRestocked <= cutoff60d) || (lastSale in 1L..cutoff60d)
            noSales60d && (soldQty30d[prod.id] ?: 0L) == 0L
        }.map { prod ->
            val valuation = InventoryCostingEngine.computeProductValuationPaise(prod)
            SmartInventoryEntry(
                product = prod,
                soldUnits30dMillis = 0L,
                lockedCapitalPaise = valuation,
                statusBadge = "DEAD STOCK",
                insightDetail = "0 sales in 60+ days • ${formatUnits(prod.stockQuantityMillis)} ${prod.unit} tying up capital"
            )
        }
        val deadIds = deadStock.map { it.product.id }.toSet()

        val slowMoving = visible.filter { prod ->
            if (prod.stockQuantityMillis <= 0L) return@filter false
            if (prod.id in fastIds || prod.id in deadIds) return@filter false
            val qty30d = soldQty30d[prod.id] ?: 0L
            qty30d in 0L until fastThreshold
        }.sortedBy { soldQty30d[it.id] ?: 0L }
            .map { prod ->
                val qty30d = soldQty30d[prod.id] ?: 0L
                val valuation = InventoryCostingEngine.computeProductValuationPaise(prod)
                SmartInventoryEntry(
                    product = prod,
                    soldUnits30dMillis = qty30d,
                    soldRevenue30dPaise = soldRev30d[prod.id] ?: 0L,
                    lockedCapitalPaise = valuation,
                    statusBadge = if (qty30d == 0L) "0 SOLD (30D)" else "${formatUnits(qty30d)} SOLD",
                    insightDetail = "Stock ${formatUnits(prod.stockQuantityMillis)} ${prod.unit} • Low 30d turnover"
                )
            }

        val expiring = visible
            .filter { it.isExpiringSoon(windowDays = 30, nowMillis = nowMillis) }
            .sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }
            .map { prod ->
                val exp = prod.expiryDateMillis ?: nowMillis
                val daysLeft = ((exp - nowMillis) / DAY_MS).toInt()
                val valuation = InventoryCostingEngine.computeProductValuationPaise(prod)
                SmartInventoryEntry(
                    product = prod,
                    lockedCapitalPaise = valuation,
                    statusBadge = if (daysLeft <= 0) "EXPIRED" else "${daysLeft}D LEFT",
                    insightDetail = "${formatUnits(prod.stockQuantityMillis)} ${prod.unit} " +
                        if (daysLeft <= 0) "expired" else "expiring in $daysLeft day${if (daysLeft == 1) "" else "s"}"
                )
            }

        return SmartInventoryReport(
            lowStock = lowStock,
            outOfStock = outOfStock,
            fastMoving = fastMoving,
            slowMoving = slowMoving,
            deadStock = deadStock,
            expiring = expiring,
            totalValuationPaise = InventoryCostingEngine.computeTotalValuationPaise(visible)
        )
    }

    fun formatUnits(millis: Long): String {
        val units = millis / 1000.0
        return if (units % 1.0 == 0.0) {
            units.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", units)
        }
    }
}
