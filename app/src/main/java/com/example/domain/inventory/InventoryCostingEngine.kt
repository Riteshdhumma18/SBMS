package com.example.domain.inventory

import com.example.data.model.FifoCostLot
import com.example.data.model.Product
import com.example.data.model.StockCostingMethod
import java.math.BigDecimal
import java.math.RoundingMode

data class StockCostingOutcome(
    val newStockMillis: Long,
    val newWeightedAvgCostPaise: Long,
    val updatedFifoLots: List<FifoCostLot>,
    val consumedCostOfGoodsPaise: Long = 0L
)

/**
 * Pluggable stock valuation strategy so Weighted Average Cost (WAC) is active by default
 * while FIFO lot queues remain cleanly supported and extensible.
 */
interface StockValuationStrategy {
    val method: StockCostingMethod

    fun computeValuationPaise(product: Product): Long

    fun applyInward(
        currentStockMillis: Long,
        currentWacPaise: Long,
        currentLots: List<FifoCostLot>,
        addedQtyMillis: Long,
        unitCostPaise: Long,
        timestampMillis: Long,
        referenceId: String
    ): StockCostingOutcome

    fun applyOutward(
        currentStockMillis: Long,
        currentWacPaise: Long,
        currentLots: List<FifoCostLot>,
        removedQtyMillis: Long
    ): StockCostingOutcome
}

object WeightedAverageCostingStrategy : StockValuationStrategy {
    override val method: StockCostingMethod = StockCostingMethod.WEIGHTED_AVERAGE

    override fun computeValuationPaise(product: Product): Long {
        if (!product.isVisibleActive || product.stockQuantityMillis <= 0L) return 0L
        return quantityTimesPaise(product.stockQuantityMillis, product.purchasePricePaise)
    }

    override fun applyInward(
        currentStockMillis: Long,
        currentWacPaise: Long,
        currentLots: List<FifoCostLot>,
        addedQtyMillis: Long,
        unitCostPaise: Long,
        timestampMillis: Long,
        referenceId: String
    ): StockCostingOutcome {
        val safeCurrentQty = currentStockMillis.coerceAtLeast(0L)
        val safeAddedQty = addedQtyMillis.coerceAtLeast(0L)
        val safeCurrentCost = currentWacPaise.coerceAtLeast(0L)
        val safeUnitCost = unitCostPaise.coerceAtLeast(0L)
        val totalQty = safeCurrentQty + safeAddedQty

        val nextWac = if (totalQty <= 0L) {
            safeUnitCost
        } else if (safeCurrentQty == 0L) {
            safeUnitCost
        } else {
            val currentValue = BigDecimal(safeCurrentQty).multiply(BigDecimal(safeCurrentCost))
            val addedValue = BigDecimal(safeAddedQty).multiply(BigDecimal(safeUnitCost))
            currentValue.add(addedValue)
                .divide(BigDecimal(totalQty), 0, RoundingMode.HALF_UP)
                .longValueExact()
                .coerceAtLeast(0L)
        }

        val updatedLots = appendFifoLot(
            existingLots = currentLots,
            fallbackQtyMillis = safeCurrentQty,
            fallbackUnitCostPaise = safeCurrentCost,
            addedQtyMillis = safeAddedQty,
            unitCostPaise = safeUnitCost,
            timestampMillis = timestampMillis,
            referenceId = referenceId
        )

        return StockCostingOutcome(
            newStockMillis = totalQty,
            newWeightedAvgCostPaise = nextWac,
            updatedFifoLots = updatedLots
        )
    }

    override fun applyOutward(
        currentStockMillis: Long,
        currentWacPaise: Long,
        currentLots: List<FifoCostLot>,
        removedQtyMillis: Long
    ): StockCostingOutcome {
        val safeCurrentQty = currentStockMillis.coerceAtLeast(0L)
        val safeRemovedQty = removedQtyMillis.coerceAtLeast(0L).coerceAtMost(safeCurrentQty)
        val nextQty = (safeCurrentQty - safeRemovedQty).coerceAtLeast(0L)
        val cogs = quantityTimesPaise(safeRemovedQty, currentWacPaise.coerceAtLeast(0L))
        val (remainingLots, _) = consumeFifoLots(
            existingLots = currentLots,
            fallbackQtyMillis = safeCurrentQty,
            fallbackUnitCostPaise = currentWacPaise,
            removedQtyMillis = safeRemovedQty
        )
        return StockCostingOutcome(
            newStockMillis = nextQty,
            newWeightedAvgCostPaise = currentWacPaise.coerceAtLeast(0L),
            updatedFifoLots = remainingLots,
            consumedCostOfGoodsPaise = cogs
        )
    }
}

object FifoCostingStrategy : StockValuationStrategy {
    override val method: StockCostingMethod = StockCostingMethod.FIFO

    override fun computeValuationPaise(product: Product): Long {
        if (!product.isVisibleActive || product.stockQuantityMillis <= 0L) return 0L
        if (product.fifoLots.isEmpty()) {
            return quantityTimesPaise(product.stockQuantityMillis, product.purchasePricePaise)
        }
        var accountedMillis = 0L
        var totalPaise = 0L
        for (lot in product.fifoLots) {
            if (lot.qtyMillis <= 0L) continue
            val usable = lot.qtyMillis.coerceAtMost((product.stockQuantityMillis - accountedMillis).coerceAtLeast(0L))
            if (usable <= 0L) break
            totalPaise += quantityTimesPaise(usable, lot.unitCostPaise)
            accountedMillis += usable
        }
        val unallocated = (product.stockQuantityMillis - accountedMillis).coerceAtLeast(0L)
        if (unallocated > 0L) {
            totalPaise += quantityTimesPaise(unallocated, product.purchasePricePaise)
        }
        return totalPaise
    }

    override fun applyInward(
        currentStockMillis: Long,
        currentWacPaise: Long,
        currentLots: List<FifoCostLot>,
        addedQtyMillis: Long,
        unitCostPaise: Long,
        timestampMillis: Long,
        referenceId: String
    ): StockCostingOutcome {
        val wacOutcome = WeightedAverageCostingStrategy.applyInward(
            currentStockMillis = currentStockMillis,
            currentWacPaise = currentWacPaise,
            currentLots = currentLots,
            addedQtyMillis = addedQtyMillis,
            unitCostPaise = unitCostPaise,
            timestampMillis = timestampMillis,
            referenceId = referenceId
        )
        return wacOutcome
    }

    override fun applyOutward(
        currentStockMillis: Long,
        currentWacPaise: Long,
        currentLots: List<FifoCostLot>,
        removedQtyMillis: Long
    ): StockCostingOutcome {
        val safeCurrentQty = currentStockMillis.coerceAtLeast(0L)
        val safeRemoved = removedQtyMillis.coerceAtLeast(0L).coerceAtMost(safeCurrentQty)
        val nextQty = (safeCurrentQty - safeRemoved).coerceAtLeast(0L)
        val (remainingLots, fifoCogs) = consumeFifoLots(
            existingLots = currentLots,
            fallbackQtyMillis = safeCurrentQty,
            fallbackUnitCostPaise = currentWacPaise,
            removedQtyMillis = safeRemoved
        )
        val nextAvgUnitCost = if (nextQty > 0L && remainingLots.isNotEmpty()) {
            val totalRemainingValue = remainingLots.sumOf {
                BigDecimal(it.qtyMillis).multiply(BigDecimal(it.unitCostPaise))
            }
            val totalLotQty = remainingLots.sumOf { it.qtyMillis }.coerceAtLeast(1L)
            totalRemainingValue.divide(BigDecimal(totalLotQty), 0, RoundingMode.HALF_UP).longValueExact()
        } else {
            currentWacPaise.coerceAtLeast(0L)
        }
        return StockCostingOutcome(
            newStockMillis = nextQty,
            newWeightedAvgCostPaise = nextAvgUnitCost,
            updatedFifoLots = remainingLots,
            consumedCostOfGoodsPaise = fifoCogs
        )
    }
}

object InventoryCostingEngine {
    fun strategyFor(method: StockCostingMethod): StockValuationStrategy = when (method) {
        StockCostingMethod.WEIGHTED_AVERAGE -> WeightedAverageCostingStrategy
        StockCostingMethod.FIFO -> FifoCostingStrategy
    }

    fun computeProductValuationPaise(product: Product): Long =
        strategyFor(product.parsedCostingMethod).computeValuationPaise(product)

    fun computeTotalValuationPaise(products: List<Product>): Long =
        products.sumOf { computeProductValuationPaise(it) }

    fun validateUniqueBarcode(
        candidateBarcode: String,
        existingProducts: List<Product>,
        ignoreProductId: String = ""
    ): String? {
        val normalized = candidateBarcode.trim().uppercase()
        if (normalized.isEmpty()) return null
        val conflict = existingProducts.firstOrNull { prod ->
            !prod.archived &&
                prod.id != ignoreProductId &&
                prod.barcode.trim().uppercase() == normalized
        } ?: return null
        return "Barcode '$normalized' is already assigned to '${conflict.name}' (SKU ${conflict.sku})."
    }
}

private fun quantityTimesPaise(qtyMillis: Long, unitPricePaise: Long): Long {
    if (qtyMillis <= 0L || unitPricePaise <= 0L) return 0L
    return BigDecimal(qtyMillis)
        .divide(BigDecimal(1000), 3, RoundingMode.HALF_UP)
        .multiply(BigDecimal(unitPricePaise))
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()
}

private fun appendFifoLot(
    existingLots: List<FifoCostLot>,
    fallbackQtyMillis: Long,
    fallbackUnitCostPaise: Long,
    addedQtyMillis: Long,
    unitCostPaise: Long,
    timestampMillis: Long,
    referenceId: String
): List<FifoCostLot> {
    val baseLots = if (existingLots.isEmpty() && fallbackQtyMillis > 0L) {
        listOf(
            FifoCostLot(
                qtyMillis = fallbackQtyMillis,
                unitCostPaise = fallbackUnitCostPaise,
                purchasedAtMillis = timestampMillis,
                referenceId = "CARRY_FORWARD"
            )
        )
    } else {
        existingLots.filter { it.qtyMillis > 0L }
    }
    if (addedQtyMillis <= 0L) return baseLots.take(200)
    return (baseLots + FifoCostLot(
        qtyMillis = addedQtyMillis,
        unitCostPaise = unitCostPaise,
        purchasedAtMillis = timestampMillis,
        referenceId = referenceId
    )).takeLast(200)
}

private fun consumeFifoLots(
    existingLots: List<FifoCostLot>,
    fallbackQtyMillis: Long,
    fallbackUnitCostPaise: Long,
    removedQtyMillis: Long
): Pair<List<FifoCostLot>, Long> {
    val baseLots = if (existingLots.isEmpty() && fallbackQtyMillis > 0L) {
        listOf(
            FifoCostLot(
                qtyMillis = fallbackQtyMillis,
                unitCostPaise = fallbackUnitCostPaise,
                purchasedAtMillis = 0L,
                referenceId = "CARRY_FORWARD"
            )
        )
    } else {
        existingLots.filter { it.qtyMillis > 0L }
    }
    var toConsume = removedQtyMillis.coerceAtLeast(0L)
    var cogs = 0L
    val remaining = mutableListOf<FifoCostLot>()
    for (lot in baseLots) {
        if (toConsume <= 0L) {
            remaining.add(lot)
            continue
        }
        val take = lot.qtyMillis.coerceAtMost(toConsume)
        cogs += quantityTimesPaise(take, lot.unitCostPaise)
        val leftover = lot.qtyMillis - take
        toConsume -= take
        if (leftover > 0L) {
            remaining.add(lot.copy(qtyMillis = leftover))
        }
    }
    if (toConsume > 0L) {
        cogs += quantityTimesPaise(toConsume, fallbackUnitCostPaise.coerceAtLeast(0L))
    }
    return remaining to cogs
}
