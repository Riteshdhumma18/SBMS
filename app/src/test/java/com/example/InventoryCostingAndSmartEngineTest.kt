package com.example

import com.example.data.model.FifoCostLot
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Product
import com.example.data.model.StockCostingMethod
import com.example.data.model.StockLockRecord
import com.example.domain.inventory.FifoCostingStrategy
import com.example.domain.inventory.InventoryCostingEngine
import com.example.domain.inventory.ProductCsvCodec
import com.example.domain.inventory.SmartInventoryEngine
import com.example.domain.inventory.WeightedAverageCostingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryCostingAndSmartEngineTest {

    @Test
    fun weightedAverageCost_inwardAndOutward_computesDeterministically() {
        val inward = WeightedAverageCostingStrategy.applyInward(
            currentStockMillis = 10_000L,
            currentWacPaise = 10_000L,
            currentLots = emptyList(),
            addedQtyMillis = 10_000L,
            unitCostPaise = 14_000L,
            timestampMillis = 1_000L,
            referenceId = "PUR-1"
        )
        assertEquals(20_000L, inward.newStockMillis)
        assertEquals(12_000L, inward.newWeightedAvgCostPaise)
        assertEquals(2, inward.updatedFifoLots.size)

        val outward = WeightedAverageCostingStrategy.applyOutward(
            currentStockMillis = inward.newStockMillis,
            currentWacPaise = inward.newWeightedAvgCostPaise,
            currentLots = inward.updatedFifoLots,
            removedQtyMillis = 5_000L
        )
        assertEquals(15_000L, outward.newStockMillis)
        assertEquals(12_000L, outward.newWeightedAvgCostPaise)
        assertEquals(60_000L, outward.consumedCostOfGoodsPaise)
    }

    @Test
    fun fifoStrategy_consumesOldestLotsFirst_andComputesExactValuation() {
        val lots = listOf(
            FifoCostLot(qtyMillis = 5_000L, unitCostPaise = 10_000L, purchasedAtMillis = 100L, referenceId = "L1"),
            FifoCostLot(qtyMillis = 10_000L, unitCostPaise = 15_000L, purchasedAtMillis = 200L, referenceId = "L2")
        )
        val prod = Product(
            id = "p1",
            name = "Wire",
            sku = "W-1",
            purchasePricePaise = 13_333L,
            stockQuantityMillis = 15_000L,
            costingMethod = StockCostingMethod.FIFO.name,
            fifoLots = lots
        )
        // 5 * 100 + 10 * 150 = 2000 rupees = 200,000 paise
        assertEquals(200_000L, InventoryCostingEngine.computeProductValuationPaise(prod))

        // Outward 7 units -> consumes 5 units @ 100 + 2 units @ 150 = 800 rupees = 80,000 paise COGS
        val outward = FifoCostingStrategy.applyOutward(
            currentStockMillis = 15_000L,
            currentWacPaise = 13_333L,
            currentLots = lots,
            removedQtyMillis = 7_000L
        )
        assertEquals(8_000L, outward.newStockMillis)
        assertEquals(80_000L, outward.consumedCostOfGoodsPaise)
        assertEquals(1, outward.updatedFifoLots.size)
        assertEquals(8_000L, outward.updatedFifoLots.first().qtyMillis)
        assertEquals(15_000L, outward.updatedFifoLots.first().unitCostPaise)
    }

    @Test
    fun duplicateBarcodeValidation_allowsOwnEditAndArchived_rejectsActiveConflict() {
        val products = listOf(
            Product(id = "p1", name = "Item A", sku = "A1", barcode = "8901234567890", archived = false),
            Product(id = "p2", name = "Item B", sku = "B1", barcode = "8909999999999", archived = true)
        )
        assertNotNull(InventoryCostingEngine.validateUniqueBarcode("8901234567890", products))
        assertNull(InventoryCostingEngine.validateUniqueBarcode("8901234567890", products, ignoreProductId = "p1"))
        assertNull(InventoryCostingEngine.validateUniqueBarcode("8909999999999", products))
        assertNull(InventoryCostingEngine.validateUniqueBarcode("", products))
    }

    @Test
    fun smartInventoryEngine_classifiesAllSixBuckets() {
        val dayMs = 86_400_000L
        val now = 1_750_000_000_000L
        val products = listOf(
            Product(id = "fast", name = "Fast LED", sku = "F1", purchasePricePaise = 10_000L, stockQuantityMillis = 100_000L, reorderLevelMillis = 10_000L, lastRestockedAtMillis = now - 5 * dayMs),
            Product(id = "low_exp", name = "Expiring Milk", sku = "M1", purchasePricePaise = 5_000L, stockQuantityMillis = 4_000L, reorderLevelMillis = 10_000L, expiryDateMillis = now + 4 * dayMs, lastSoldAtMillis = now - 2 * dayMs),
            Product(id = "oos", name = "Empty Cable", sku = "O1", purchasePricePaise = 20_000L, stockQuantityMillis = 0L, reorderLevelMillis = 5_000L),
            Product(id = "dead", name = "Dead Heater", sku = "D1", purchasePricePaise = 50_000L, stockQuantityMillis = 10_000L, reorderLevelMillis = 2_000L, lastSoldAtMillis = null, lastRestockedAtMillis = now - 90 * dayMs)
        )
        val invoices = listOf(
            Invoice(
                id = "i1",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PAID.name,
                invoiceDateMillis = now - 2 * dayMs,
                lineItems = listOf(
                    InvoiceLineRecord(productId = "fast", productName = "Fast LED", quantityMillis = 50_000L, taxablePaise = 650_000L),
                    InvoiceLineRecord(productId = "low_exp", productName = "Expiring Milk", quantityMillis = 3_000L, taxablePaise = 21_000L)
                )
            )
        )
        val report = SmartInventoryEngine.analyze(products, invoices, emptyList(), nowMillis = now)
        assertTrue(report.lowStock.any { it.product.id == "low_exp" })
        assertEquals(listOf("oos"), report.outOfStock.map { it.product.id })
        assertEquals(listOf("fast"), report.fastMoving.map { it.product.id })
        assertTrue(report.slowMoving.any { it.product.id == "low_exp" })
        assertEquals(listOf("dead"), report.deadStock.map { it.product.id })
        assertEquals(listOf("low_exp"), report.expiring.map { it.product.id })
    }

    @Test
    fun csvCodec_exportsAndImportsWithDuplicateGuards() {
        val existing = listOf(
            Product(
                id = "p1",
                sku = "SKU-1",
                name = "Copper Coil",
                barcode = "8901112223334",
                category = "Electricals",
                brand = "Havells",
                unit = "COIL",
                purchasePricePaise = 120_000L,
                sellingPricePaise = 150_000L,
                discountPercent = 5.0,
                mrpPaise = 175_000L,
                gstRatePercent = 18L,
                openingStockMillis = 12_000L,
                stockQuantityMillis = 10_000L,
                reorderLevelMillis = 3_000L
            )
        )
        val csv = ProductCsvCodec.exportCsv(existing)
        // Re-importing same catalog skips duplicate SKU/barcode
        val duplicateCheck = ProductCsvCodec.parseImportCsv(csv, existing)
        assertEquals(0, duplicateCheck.productsToCreate.size)
        assertEquals(1, duplicateCheck.skippedRows.size)

        // Importing into empty catalog restores fields cleanly
        val cleanImport = ProductCsvCodec.parseImportCsv(csv, emptyList())
        assertEquals(1, cleanImport.productsToCreate.size)
        val parsed = cleanImport.productsToCreate.first()
        assertEquals("SKU-1", parsed.sku)
        assertEquals("8901112223334", parsed.barcode)
        assertEquals("Electricals", parsed.category)
        assertEquals(120_000L, parsed.purchasePricePaise)
        assertEquals(10_000L, parsed.stockQuantityMillis)
    }

    @Test
    fun stockLockSanitizer_producesRuleSafeId() {
        val sanitized = StockLockRecord.sanitizeLockId("inv/123:SALE+1")
        assertTrue(sanitized.matches(Regex("^[a-zA-Z0-9_\\-]+$")))
    }
}
