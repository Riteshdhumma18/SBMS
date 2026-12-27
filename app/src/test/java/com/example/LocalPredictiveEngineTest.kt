package com.example

import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseStatus
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.analytics.ForecastMaturity
import com.example.domain.analytics.InventoryRiskLevel
import com.example.domain.analytics.LocalAnalyticsNarrator
import com.example.domain.analytics.LocalPredictiveEngine
import com.example.domain.analytics.PredictiveCustomerSegment
import com.example.domain.analytics.TrendDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPredictiveEngineTest {

    private val dayMs = 86_400_000L
    private val now = 1_760_000_000_000L

    @Test
    fun emptySnapshot_marksAllForecastsUnavailableAndZeroCloudBytes() {
        val snap = LocalPredictiveEngine.analyze(WorkspaceSnapshot(), now)
        assertTrue(snap.is100PercentOnDevice)
        assertEquals(0L, snap.cloudDataTransmittedBytes)
        assertEquals(ForecastMaturity.UNAVAILABLE, snap.salesForecast.maturity)
        assertEquals(ForecastMaturity.UNAVAILABLE, snap.inventoryForecast.maturity)
        assertEquals(ForecastMaturity.UNAVAILABLE, snap.customerAnalytics.maturity)
        assertEquals(ForecastMaturity.UNAVAILABLE, snap.expenseAnalytics.maturity)
        assertEquals(ForecastMaturity.UNAVAILABLE, snap.healthScore.maturity)

        val exp = LocalAnalyticsNarrator.explainSalesForecast(snap.salesForecast)
        assertTrue(exp.summary.isNotBlank())
        assertTrue(exp.cautionNote.contains("No speculative"))
    }

    @Test
    fun salesForecast_sparseHistoryMarkedPreliminary_andConfidenceIntervalOrdered() {
        val invoices = listOf(
            saleInvoice("i1", "c1", "Asha", 100_000L, now - 4 * dayMs),
            saleInvoice("i2", "c1", "Asha", 120_000L, now - 1 * dayMs)
        )
        val result = LocalPredictiveEngine.forecastSales(WorkspaceSnapshot(invoices = invoices), now)
        assertEquals(ForecastMaturity.PRELIMINARY, result.maturity)
        assertTrue(result.nextWeekForecast.lowerBoundPaise <= result.nextWeekForecast.pointEstimatePaise)
        assertTrue(result.nextWeekForecast.pointEstimatePaise <= result.nextWeekForecast.upperBoundPaise)
        assertTrue(result.nextMonthForecast.lowerBoundPaise <= result.nextMonthForecast.pointEstimatePaise)
        assertTrue(result.nextMonthForecast.pointEstimatePaise <= result.nextMonthForecast.upperBoundPaise)
        assertTrue(result.series.any { it.isForecast })
    }

    @Test
    fun salesForecast_excludesDraftCancelledAndDeductsCreditNotes() {
        val invoices = listOf(
            saleInvoice("i1", "c1", "Asha", 200_000L, now - 20 * dayMs),
            saleInvoice("i2", "c1", "Asha", 220_000L, now - 10 * dayMs),
            saleInvoice("i3", "c1", "Asha", 240_000L, now - 2 * dayMs),
            // Must be excluded:
            saleInvoice("d1", "c1", "Asha", 99_999_900L, now - 1 * dayMs, status = InvoiceStatus.DRAFT),
            saleInvoice("x1", "c1", "Asha", 99_999_900L, now - 1 * dayMs, status = InvoiceStatus.CANCELLED),
            saleInvoice("po1", "s1", "Vendor", 99_999_900L, now - 1 * dayMs, type = InvoiceType.PURCHASE_ORDER),
            // Credit note reduces net revenue:
            Invoice(
                id = "cn1",
                invoiceNumber = "CN-1",
                invoiceType = InvoiceType.CREDIT_NOTE.name,
                status = InvoiceStatus.ISSUED.name,
                partyId = "c1",
                partyName = "Asha",
                taxableTotalPaise = 50_000L,
                grandTotalPaise = 59_000L,
                invoiceDateMillis = now - 2 * dayMs
            )
        )
        val result = LocalPredictiveEngine.forecastSales(WorkspaceSnapshot(invoices = invoices), now)
        assertEquals(3, result.invoicesAnalyzed)
        // Monthly forecast should stay reasonable, nowhere near the excluded 999k draft/PO values
        assertTrue(result.nextMonthForecast.pointEstimatePaise < 5_000_000L)
    }

    @Test
    fun salesForecast_growingSeriesDetected() {
        val invoices = (0..10).map { i ->
            val daysAgo = (60 - i * 6).toLong()
            val amt = 50_000L + i * 25_000L
            saleInvoice("g$i", "c1", "Buyer", amt, now - daysAgo * dayMs)
        }
        val result = LocalPredictiveEngine.forecastSales(WorkspaceSnapshot(invoices = invoices), now)
        assertEquals(ForecastMaturity.MODERATE, result.maturity)
        assertEquals(TrendDirection.GROWING, result.monthlyTrendDirection)
    }

    @Test
    fun inventoryForecast_detectsStockoutOverstockAndReorderQty() {
        val products = listOf(
            Product(id = "p_low", name = "Fast Cable", sku = "FC-1", stockQuantityMillis = 5_000L, reorderLevelMillis = 10_000L, purchasePricePaise = 10_000L),
            Product(id = "p_over", name = "Slow Stand", sku = "SS-1", stockQuantityMillis = 500_000L, reorderLevelMillis = 5_000L, purchasePricePaise = 20_000L),
            Product(id = "p_idle", name = "Dead Case", sku = "DC-1", stockQuantityMillis = 40_000L, reorderLevelMillis = 5_000L, purchasePricePaise = 5_000L)
        )
        val movements = listOf(
            // Fast Cable: 20 units over 10 days = 2 units/day -> 5 in stock = 2.5d cover -> CRITICAL
            StockMovement(id = "m1", productId = "p_low", movementType = StockMovementType.SALE.name, quantityDeltaMillis = -20_000L, movementDateMillis = now - 5 * dayMs),
            StockMovement(id = "m2", productId = "p_low", movementType = StockMovementType.SALE.name, quantityDeltaMillis = -10_000L, movementDateMillis = now - 10 * dayMs),
            // Slow Stand: 1 unit over 10 days = 0.1/day -> 500 units = 5000d cover -> OVERSTOCK
            StockMovement(id = "m3", productId = "p_over", movementType = StockMovementType.SALE.name, quantityDeltaMillis = -1_000L, movementDateMillis = now - 3 * dayMs)
        )
        val res = LocalPredictiveEngine.forecastInventory(
            WorkspaceSnapshot(products = products, stockMovements = movements),
            now
        )
        val lowItem = res.allItems.first { it.productId == "p_low" }
        val overItem = res.allItems.first { it.productId == "p_over" }
        val idleItem = res.allItems.first { it.productId == "p_idle" }

        assertEquals(InventoryRiskLevel.CRITICAL, lowItem.riskLevel)
        assertTrue(lowItem.suggestedReorderQtyMillis > 0L)
        assertTrue(lowItem.estimatedReorderCostPaise > 0L)
        assertEquals(InventoryRiskLevel.OVERSTOCK, overItem.riskLevel)
        assertEquals(InventoryRiskLevel.SLOW_MOVING, idleItem.riskLevel)
    }

    @Test
    fun customerAnalytics_identifiesHighValueAndBecomingInactive() {
        val parties = listOf(
            Party(id = "c1", name = "Titan Retail"),
            Party(id = "c2", name = "Slipping Buyer"),
            Party(id = "c3", name = "Regular Co"),
            Party(id = "c4", name = "Walk-in One")
        )
        val invoices = listOf(
            // High value: huge recent orders
            saleInvoice("h1", "c1", "Titan Retail", 500_000L, now - 25 * dayMs),
            saleInvoice("h2", "c1", "Titan Retail", 600_000L, now - 5 * dayMs),
            // Becoming inactive: used to order every 10d, silent for 45d (> max(30, 15))
            saleInvoice("s1", "c2", "Slipping Buyer", 80_000L, now - 65 * dayMs),
            saleInvoice("s2", "c2", "Slipping Buyer", 90_000L, now - 55 * dayMs),
            saleInvoice("s3", "c2", "Slipping Buyer", 85_000L, now - 45 * dayMs),
            // Regular
            saleInvoice("r1", "c3", "Regular Co", 100_000L, now - 20 * dayMs),
            saleInvoice("r2", "c3", "Regular Co", 105_000L, now - 8 * dayMs),
            // Occasional
            saleInvoice("o1", "c4", "Walk-in One", 40_000L, now - 12 * dayMs)
        )
        val res = LocalPredictiveEngine.analyzeCustomers(WorkspaceSnapshot(parties = parties, invoices = invoices), now)
        assertEquals(4, res.totalCustomersAnalyzed)
        assertTrue(res.highValueCustomers.any { it.partyId == "c1" })
        assertTrue(res.becomingInactiveCustomers.any { it.partyId == "c2" })
        assertEquals(PredictiveCustomerSegment.REPEAT, res.allCustomers.first { it.partyId == "c3" }.segment)
        val totalShare = res.segmentContributions.sumOf { it.sharePercent }
        assertEquals(100.0, totalShare, 0.5)
    }

    @Test
    fun expenseAnalytics_detectsIncreasingAnomaliesAndRecurring() {
        val expenses = listOf(
            // Recurring monthly Rent (exact 30d interval)
            Expense(id = "e1", title = "Shop Rent", vendorName = "ABC Estates", category = ExpenseCategory.RENT.name, amountPaise = 200_000L, expenseDateMillis = now - 60 * dayMs),
            Expense(id = "e2", title = "Shop Rent", vendorName = "ABC Estates", category = ExpenseCategory.RENT.name, amountPaise = 200_000L, expenseDateMillis = now - 30 * dayMs),
            Expense(id = "e3", title = "Shop Rent", vendorName = "ABC Estates", category = ExpenseCategory.RENT.name, amountPaise = 200_000L, expenseDateMillis = now - 1 * dayMs),
            // Increasing Marketing + one extreme anomaly
            Expense(id = "m0", title = "Ads Baseline", category = ExpenseCategory.MARKETING.name, amountPaise = 50_000L, expenseDateMillis = now - 50 * dayMs),
            Expense(id = "m1", title = "Ads Baseline 2", category = ExpenseCategory.MARKETING.name, amountPaise = 52_000L, expenseDateMillis = now - 40 * dayMs),
            Expense(id = "m2", title = "Ads Normal", category = ExpenseCategory.MARKETING.name, amountPaise = 51_000L, expenseDateMillis = now - 20 * dayMs),
            Expense(id = "m3", title = "Huge Promo Spike", category = ExpenseCategory.MARKETING.name, amountPaise = 450_000L, expenseDateMillis = now - 2 * dayMs),
            // Reversed expense must be ignored
            Expense(id = "rev", title = "Mistake", category = ExpenseCategory.OTHER.name, amountPaise = 9_999_900L, status = ExpenseStatus.REVERSED.name, expenseDateMillis = now - 2 * dayMs)
        )
        val res = LocalPredictiveEngine.analyzeExpenses(WorkspaceSnapshot(expenses = expenses), now)
        assertFalse(res.maturity == ForecastMaturity.UNAVAILABLE)
        assertTrue(res.recurringExpenses.any { it.keyLabel == "ABC Estates" && it.cadenceLabel == "Monthly" })
        assertTrue(res.increasingCategories.any { it.categoryLabel == "Marketing" })
        assertTrue(res.unusualSpends.any { it.expenseId == "m3" })
        assertFalse(res.unusualSpends.any { it.expenseId == "rev" })
    }

    @Test
    fun businessHealthScore_usesTrueCogsAndRenormalizesAvailablePillars() {
        val products = listOf(
            Product(id = "p1", name = "Widget", sku = "W1", purchasePricePaise = 60_000L, sellingPricePaise = 100_000L, stockQuantityMillis = 50_000L)
        )
        val invoices = listOf(
            Invoice(
                id = "i1",
                invoiceNumber = "INV-1",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PAID.name,
                partyId = "c1",
                partyName = "Alpha",
                taxableTotalPaise = 200_000L,
                grandTotalPaise = 236_000L,
                paidAmountPaise = 236_000L,
                invoiceDateMillis = now - 15 * dayMs,
                lineItems = listOf(InvoiceLineRecord(productId = "p1", productName = "Widget", quantityMillis = 2_000L, taxablePaise = 200_000L, unitPricePaise = 100_000L))
            ),
            Invoice(
                id = "i2",
                invoiceNumber = "INV-2",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PAID.name,
                partyId = "c1",
                partyName = "Alpha",
                taxableTotalPaise = 300_000L,
                grandTotalPaise = 354_000L,
                paidAmountPaise = 354_000L,
                invoiceDateMillis = now - 2 * dayMs,
                lineItems = listOf(InvoiceLineRecord(productId = "p1", productName = "Widget", quantityMillis = 3_000L, taxablePaise = 300_000L, unitPricePaise = 100_000L))
            )
        )
        val payments = listOf(
            PaymentTransaction(id = "pay1", direction = PaymentDirection.INFLOW.name, amountPaise = 590_000L, paymentDateMillis = now - 2 * dayMs)
        )
        val snap = WorkspaceSnapshot(products = products, invoices = invoices, paymentTransactions = payments)
        val full = LocalPredictiveEngine.analyze(snap, now)
        assertTrue(full.healthScore.overallScore in 1..100)
        // Gross margin should be (500k - 300k)/500k = 40.0%
        val gmPillar = full.healthScore.pillars.first { it.id == "gross_margin" }
        assertTrue(gmPillar.hasData)
        assertEquals("40.0%", gmPillar.metricValueText)
        // Narrator produces explanation without mutating score
        val exp = LocalAnalyticsNarrator.explainBusinessHealth(full.healthScore)
        assertTrue(exp.summary.contains("${full.healthScore.overallScore}/100"))
    }

    private fun saleInvoice(
        id: String,
        partyId: String,
        partyName: String,
        taxablePaise: Long,
        dateMillis: Long,
        status: InvoiceStatus = InvoiceStatus.PAID,
        type: InvoiceType = InvoiceType.TAX_INVOICE
    ) = Invoice(
        id = id,
        invoiceNumber = "INV-$id",
        invoiceType = type.name,
        status = status.name,
        partyId = partyId,
        partyName = partyName,
        taxableTotalPaise = taxablePaise,
        cgstTotalPaise = (taxablePaise * 9) / 100,
        sgstTotalPaise = (taxablePaise * 9) / 100,
        grandTotalPaise = taxablePaise + (taxablePaise * 18) / 100,
        paidAmountPaise = if (status == InvoiceStatus.PAID) taxablePaise + (taxablePaise * 18) / 100 else 0L,
        invoiceDateMillis = dateMillis
    )
}
