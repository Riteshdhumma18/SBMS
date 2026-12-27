package com.example.domain.analytics

import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceType
import com.example.data.model.PaymentDirection
import com.example.data.model.Product
import com.example.data.model.StockMovementType
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.accounting.AccountingBasis
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.DateRangeWindow
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.accounting.FinancialReportEngine
import com.example.domain.accounting.ReportFilterState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 100% on-device predictive analytics engine powered strictly by transparent
 * statistical and deterministic accounting methods.
 *
 * PRIVACY GUARANTEE:
 * - Zero network calls.
 * - Zero cloud AI / LLM / Gemini invocations.
 * - Pure in-memory computation over [WorkspaceSnapshot].
 * - Strictly separated from explanation text ([LocalAnalyticsNarrator]).
 */
object LocalPredictiveEngine {

    private const val DAY_MS = 86_400_000L
    private const val EMA_ALPHA = 0.35
    private const val TREND_DAMPING = 0.5
    private const val Z80_MULTIPLIER = 1.2816
    private const val Z_ANOMALY_THRESHOLD = 1.8

    private val SALES_TYPES = setOf(
        InvoiceType.TAX_INVOICE,
        InvoiceType.BILL_OF_SUPPLY,
        InvoiceType.POS_RECEIPT
    )

    fun analyze(
        snapshot: WorkspaceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): LocalPredictiveSnapshot {
        val sales = forecastSales(snapshot, nowMillis)
        val inventory = forecastInventory(snapshot, nowMillis)
        val customers = analyzeCustomers(snapshot, nowMillis)
        val expenses = analyzeExpenses(snapshot, nowMillis)
        val health = computeBusinessHealth(snapshot, sales, inventory, customers, expenses, nowMillis)
        return LocalPredictiveSnapshot(
            generatedAtMillis = nowMillis,
            salesForecast = sales,
            inventoryForecast = inventory,
            customerAnalytics = customers,
            expenseAnalytics = expenses,
            healthScore = health,
            is100PercentOnDevice = true,
            cloudDataTransmittedBytes = 0L
        )
    }

    // ------------------------------------------------------------------------
    // FEATURE 1: SALES FORECASTING
    // Model: Holt-style damped linear trend (OLS slope × 0.5) + EMA (α=0.35)
    //        with empirical residual 80% confidence intervals.
    // ------------------------------------------------------------------------
    fun forecastSales(
        snapshot: WorkspaceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): SalesForecastResult {
        val finalizedSales = snapshot.invoices
            .filter { it.isFinalized && it.parsedType in SALES_TYPES && it.effectiveDateMillis in 1L..nowMillis + DAY_MS }
            .sortedBy { it.effectiveDateMillis }

        val creditNotes = snapshot.invoices
            .filter { it.isFinalized && it.parsedType == InvoiceType.CREDIT_NOTE && it.effectiveDateMillis in 1L..nowMillis + DAY_MS }

        val activeDayKeys = finalizedSales.map { dayIndex(it.effectiveDateMillis) }.toSet()

        if (finalizedSales.size < 2 || activeDayKeys.size < 2) {
            return SalesForecastResult(
                maturity = ForecastMaturity.UNAVAILABLE,
                historicalPeriodLabel = "Less than 2 active sales days",
                activeDaysSpan = activeDayKeys.size,
                invoicesAnalyzed = finalizedSales.size,
                unavailableReason = "Record at least 2 finalized sales invoices across at least 2 days to generate a statistical sales forecast."
            )
        }

        val firstSaleDay = finalizedSales.minOf { dayIndex(it.effectiveDateMillis) }
        val todayIdx = dayIndex(nowMillis)
        val rawSpanDays = (todayIdx - firstSaleDay + 1).toInt().coerceAtLeast(1)
        val lookbackDays = rawSpanDays.coerceIn(2, 180)
        val windowStartIdx = todayIdx - lookbackDays + 1

        val dailyNetPaise = DoubleArray(lookbackDays)
        finalizedSales.forEach { inv ->
            val idx = (dayIndex(inv.effectiveDateMillis) - windowStartIdx).toInt()
            if (idx in 0 until lookbackDays) {
                dailyNetPaise[idx] += inv.taxableTotalPaise.toDouble()
            }
        }
        creditNotes.forEach { cn ->
            val idx = (dayIndex(cn.effectiveDateMillis) - windowStartIdx).toInt()
            if (idx in 0 until lookbackDays) {
                dailyNetPaise[idx] = (dailyNetPaise[idx] - cn.taxableTotalPaise.toDouble()).coerceAtLeast(0.0)
            }
        }

        val maturity = when {
            lookbackDays < 14 || finalizedSales.size < 5 -> ForecastMaturity.PRELIMINARY
            lookbackDays < 45 || finalizedSales.size < 15 -> ForecastMaturity.MODERATE
            else -> ForecastMaturity.STRONG
        }

        // Exponential smoothing level (α = 0.35) + OLS linear trend slope damped by 0.5
        var level = dailyNetPaise[0]
        val fittedResiduals = mutableListOf<Double>()
        for (i in 1 until lookbackDays) {
            val residual = dailyNetPaise[i] - level
            fittedResiduals.add(residual)
            level = EMA_ALPHA * dailyNetPaise[i] + (1.0 - EMA_ALPHA) * level
        }
        val rawSlopePerDay = computeLinearSlope(dailyNetPaise)
        val dampedSlopePerDay = rawSlopePerDay * TREND_DAMPING
        val avgDaily = dailyNetPaise.average()

        // Blend level and overall average to avoid wild extrapolation on sparse series
        val anchorDaily = if (lookbackDays < 14) {
            (0.6 * avgDaily + 0.4 * level).coerceAtLeast(0.0)
        } else {
            (0.7 * level + 0.3 * avgDaily).coerceAtLeast(0.0)
        }

        val residualStd = if (fittedResiduals.size >= 2) {
            standardDeviation(fittedResiduals)
        } else {
            (avgDaily * 0.35).coerceAtLeast(0.0)
        }
        val smallSampleFactor = if (lookbackDays < 14) 1.35 else 1.0

        val nextWeekCi = buildHorizonForecast(
            anchorDaily = anchorDaily,
            dampedSlopePerDay = dampedSlopePerDay,
            residualStd = residualStd,
            horizonDays = 7,
            smallSampleFactor = smallSampleFactor
        )
        val nextMonthCi = buildHorizonForecast(
            anchorDaily = anchorDaily,
            dampedSlopePerDay = dampedSlopePerDay,
            residualStd = residualStd,
            horizonDays = 30,
            smallSampleFactor = smallSampleFactor
        )

        val monthlySlopePaise = (rawSlopePerDay * 30.0).roundToLong()
        val projectedMonthlyChangeRatio = if (avgDaily > 0.0) (rawSlopePerDay * 30.0) / avgDaily else 0.0
        val monthlyTrendDirection = when {
            avgDaily <= 0.0 -> TrendDirection.FLAT
            projectedMonthlyChangeRatio > 0.05 -> TrendDirection.GROWING
            projectedMonthlyChangeRatio < -0.05 -> TrendDirection.DECLINING
            else -> TrendDirection.FLAT
        }

        val periodLabel = formatPeriodRange(windowStartIdx * DAY_MS, nowMillis)
        val series = buildMonthlyForecastSeries(
            sales = finalizedSales,
            creditNotes = creditNotes,
            nowMillis = nowMillis,
            nextMonthCi = nextMonthCi,
            dampedSlopePerDay = dampedSlopePerDay
        )
        val productDemands = computeProductDemandForecasts(
            products = snapshot.products.filter { it.isVisibleActive },
            sales = finalizedSales,
            creditNotes = creditNotes,
            nowMillis = nowMillis
        )

        return SalesForecastResult(
            maturity = maturity,
            historicalPeriodLabel = "$periodLabel ($lookbackDays days)",
            activeDaysSpan = activeDayKeys.size,
            invoicesAnalyzed = finalizedSales.size,
            nextWeekForecast = nextWeekCi,
            nextMonthForecast = nextMonthCi,
            monthlyTrendSlopePaise = monthlySlopePaise,
            monthlyTrendDirection = monthlyTrendDirection,
            series = series,
            productDemands = productDemands
        )
    }

    private fun buildHorizonForecast(
        anchorDaily: Double,
        dampedSlopePerDay: Double,
        residualStd: Double,
        horizonDays: Int,
        smallSampleFactor: Double
    ): ConfidenceIntervalPaise {
        var projectedSum = 0.0
        for (h in 1..horizonDays) {
            // Gently decay the trend contribution further out
            val decay = 0.96.pow(h.toDouble())
            val estDay = (anchorDaily + dampedSlopePerDay * h * decay).coerceAtLeast(0.0)
            projectedSum += estDay
        }
        val pointPaise = projectedSum.roundToLong().coerceAtLeast(0L)
        val rawHalfWidth = Z80_MULTIPLIER * residualStd * sqrt(horizonDays.toDouble()) * smallSampleFactor
        // Keep interval honest: at least ±10% uncertainty for statistical baseline forecasts
        val minHalfWidth = pointPaise * if (smallSampleFactor > 1.0) 0.25 else 0.10
        val halfWidth = max(rawHalfWidth, minHalfWidth).roundToLong()
        val lower = (pointPaise - halfWidth).coerceAtLeast(0L)
        val upper = (pointPaise + halfWidth).coerceAtLeast(pointPaise)
        val marginPct = if (pointPaise > 0L) (halfWidth * 100.0) / pointPaise else 0.0
        return ConfidenceIntervalPaise(
            pointEstimatePaise = pointPaise,
            lowerBoundPaise = lower,
            upperBoundPaise = upper,
            confidenceLevelLabel = if (smallSampleFactor > 1.0) "80% wide interval (preliminary)" else "80% interval",
            marginPercent = marginPct
        )
    }

    private fun buildMonthlyForecastSeries(
        sales: List<Invoice>,
        creditNotes: List<Invoice>,
        nowMillis: Long,
        nextMonthCi: ConfidenceIntervalPaise,
        dampedSlopePerDay: Double
    ): List<ForecastSeriesPoint> {
        val fmt = SimpleDateFormat("MMM yy", Locale.US)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val buckets = linkedMapOf<String, Long>()

        fun monthKey(millis: Long): String {
            val c = Calendar.getInstance().apply { timeInMillis = millis }
            return "${c.get(Calendar.YEAR)}-${(c.get(Calendar.MONTH) + 1).toString().padStart(2, '0')}"
        }

        val monthLabels = mutableMapOf<String, String>()
        sales.forEach { inv ->
            val key = monthKey(inv.effectiveDateMillis)
            buckets[key] = (buckets[key] ?: 0L) + inv.taxableTotalPaise
            monthLabels.putIfAbsent(key, fmt.format(Date(inv.effectiveDateMillis)))
        }
        creditNotes.forEach { cn ->
            val key = monthKey(cn.effectiveDateMillis)
            if (buckets.containsKey(key)) {
                buckets[key] = ((buckets[key] ?: 0L) - cn.taxableTotalPaise).coerceAtLeast(0L)
            }
        }

        val actualPoints = buckets.entries
            .sortedBy { it.key }
            .takeLast(6)
            .map { (k, v) ->
                ForecastSeriesPoint(
                    label = monthLabels[k] ?: k,
                    valuePaise = v,
                    lowerBoundPaise = v,
                    upperBoundPaise = v,
                    isForecast = false
                )
            }

        val proj1Cal = Calendar.getInstance().apply {
            timeInMillis = cal.timeInMillis
            add(Calendar.MONTH, 1)
        }
        val proj2Cal = Calendar.getInstance().apply {
            timeInMillis = cal.timeInMillis
            add(Calendar.MONTH, 2)
        }

        val halfWidth1 = (nextMonthCi.upperBoundPaise - nextMonthCi.pointEstimatePaise).coerceAtLeast(0L)
        val proj2Point = (nextMonthCi.pointEstimatePaise + (dampedSlopePerDay * 15.0).roundToLong()).coerceAtLeast(0L)
        val halfWidth2 = (halfWidth1 * 1.35).roundToLong().coerceAtLeast(halfWidth1)

        val forecastPoints = listOf(
            ForecastSeriesPoint(
                label = "${fmt.format(proj1Cal.time)}*",
                valuePaise = nextMonthCi.pointEstimatePaise,
                lowerBoundPaise = nextMonthCi.lowerBoundPaise,
                upperBoundPaise = nextMonthCi.upperBoundPaise,
                isForecast = true
            ),
            ForecastSeriesPoint(
                label = "${fmt.format(proj2Cal.time)}*",
                valuePaise = proj2Point,
                lowerBoundPaise = (proj2Point - halfWidth2).coerceAtLeast(0L),
                upperBoundPaise = proj2Point + halfWidth2,
                isForecast = true
            )
        )
        return actualPoints + forecastPoints
    }

    private fun computeProductDemandForecasts(
        products: List<Product>,
        sales: List<Invoice>,
        creditNotes: List<Invoice>,
        nowMillis: Long
    ): List<ProductDemandForecast> {
        val recentCutoff = nowMillis - 30L * DAY_MS
        val priorCutoff = nowMillis - 90L * DAY_MS
        val firstSaleMillis = sales.minOfOrNull { it.effectiveDateMillis } ?: return emptyList()
        val spanDays = ((nowMillis - firstSaleMillis) / DAY_MS).coerceIn(1L, 90L).toDouble()
        val recentDays = min(30.0, spanDays)
        val priorDays = (spanDays - 30.0).coerceAtLeast(0.0)

        val recentQty = mutableMapOf<String, Long>()
        val priorQty = mutableMapOf<String, Long>()
        val lineRevenue = mutableMapOf<String, Long>()
        val lineTotalQty = mutableMapOf<String, Long>()
        val lineNames = mutableMapOf<String, String>()
        val lineSkus = mutableMapOf<String, String>()

        sales.forEach { inv ->
            val dt = inv.effectiveDateMillis
            if (dt < priorCutoff) return@forEach
            inv.lineItems.forEach { line ->
                val pid = line.productId.ifBlank { line.productName }
                lineNames.putIfAbsent(pid, line.productName)
                if (line.sku.isNotBlank()) lineSkus.putIfAbsent(pid, line.sku)
                if (dt >= recentCutoff) {
                    recentQty[pid] = (recentQty[pid] ?: 0L) + line.quantityMillis
                } else {
                    priorQty[pid] = (priorQty[pid] ?: 0L) + line.quantityMillis
                }
                lineRevenue[pid] = (lineRevenue[pid] ?: 0L) + line.taxablePaise
                lineTotalQty[pid] = (lineTotalQty[pid] ?: 0L) + line.quantityMillis
            }
        }
        creditNotes.forEach { cn ->
            val dt = cn.effectiveDateMillis
            if (dt < priorCutoff) return@forEach
            cn.lineItems.forEach { line ->
                val pid = line.productId.ifBlank { line.productName }
                if (dt >= recentCutoff) {
                    recentQty[pid] = ((recentQty[pid] ?: 0L) - line.quantityMillis).coerceAtLeast(0L)
                } else {
                    priorQty[pid] = ((priorQty[pid] ?: 0L) - line.quantityMillis).coerceAtLeast(0L)
                }
                lineRevenue[pid] = ((lineRevenue[pid] ?: 0L) - line.taxablePaise).coerceAtLeast(0L)
                lineTotalQty[pid] = ((lineTotalQty[pid] ?: 0L) - line.quantityMillis).coerceAtLeast(0L)
            }
        }

        val productById = products.associateBy { it.id }
        val keys = (recentQty.keys + priorQty.keys).distinct()
        return keys.mapNotNull { pid ->
            val rec = recentQty[pid] ?: 0L
            val pri = priorQty[pid] ?: 0L
            val total = rec + pri
            if (total <= 0L) return@mapNotNull null

            val recDaily = rec / recentDays
            val priDaily = if (priorDays >= 1.0) pri / priorDays else recDaily
            val weightedDaily = if (priorDays >= 1.0) {
                0.60 * recDaily + 0.40 * priDaily
            } else {
                recDaily
            }
            val projected30d = (weightedDaily * 30.0).roundToLong().coerceAtLeast(0L)
            val prod = productById[pid]
            val avgUnitPricePaise = if ((lineTotalQty[pid] ?: 0L) > 0L) {
                ((lineRevenue[pid] ?: 0L) * 1000.0 / (lineTotalQty[pid] ?: 1L)).roundToLong()
            } else {
                prod?.effectiveSellingPricePaise ?: 0L
            }
            val projRev = ((projected30d / 1000.0) * avgUnitPricePaise).roundToLong().coerceAtLeast(0L)
            val trend = when {
                priorDays < 5.0 -> TrendDirection.FLAT
                priDaily <= 0.0 && recDaily > 0.0 -> TrendDirection.GROWING
                recDaily > priDaily * 1.15 -> TrendDirection.GROWING
                recDaily < priDaily * 0.85 -> TrendDirection.DECLINING
                else -> TrendDirection.FLAT
            }
            val note = if (priorDays < 5.0) {
                "Based on ${recentDays.roundToInt()}d recent velocity"
            } else {
                "60/40 weighted (${recentDays.roundToInt()}d recent vs ${priorDays.roundToInt()}d prior)"
            }
            ProductDemandForecast(
                productId = pid,
                productName = prod?.name ?: (lineNames[pid] ?: "Item"),
                sku = prod?.sku ?: (lineSkus[pid] ?: ""),
                historicalQtyMillis = total,
                projectedNext30DaysMillis = projected30d,
                projectedRevenuePaise = projRev,
                velocityTrend = trend,
                confidenceNote = note
            )
        }.sortedByDescending { it.projectedRevenuePaise }.take(15)
    }

    // ------------------------------------------------------------------------
    // FEATURE 2: INVENTORY FORECASTING
    // ------------------------------------------------------------------------
    fun forecastInventory(
        snapshot: WorkspaceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): InventoryForecastResult {
        val activeProducts = snapshot.products.filter { it.isVisibleActive }
        if (activeProducts.isEmpty()) {
            return InventoryForecastResult(
                maturity = ForecastMaturity.UNAVAILABLE,
                historicalPeriodLabel = "No active products",
                lookbackDays = 0,
                unavailableReason = "Add active products to enable stockout alerts, reorder suggestions, and overstock detection."
            )
        }

        val lookbackStart = nowMillis - 90L * DAY_MS
        val saleMovements = snapshot.stockMovements.filter {
            (it.parsedMovementType == StockMovementType.SALE || it.parsedMovementType == StockMovementType.SALES_RETURN) &&
                it.effectiveDateMillis in lookbackStart..nowMillis + DAY_MS
        }
        val finalizedSales = snapshot.invoices.filter {
            it.isFinalized && it.parsedType in SALES_TYPES && it.effectiveDateMillis in lookbackStart..nowMillis + DAY_MS
        }
        val creditNotes = snapshot.invoices.filter {
            it.isFinalized && it.parsedType == InvoiceType.CREDIT_NOTE && it.effectiveDateMillis in lookbackStart..nowMillis + DAY_MS
        }

        val earliestMovement = saleMovements.minOfOrNull { it.effectiveDateMillis }
        val earliestInvoice = finalizedSales.minOfOrNull { it.effectiveDateMillis }
        val earliestData = listOfNotNull(earliestMovement, earliestInvoice).minOrNull()

        if (earliestData == null) {
            val rows = activeProducts.map { prod ->
                ProductInventoryForecast(
                    productId = prod.id,
                    productName = prod.name,
                    sku = prod.sku,
                    currentStockMillis = prod.stockQuantityMillis,
                    avgDailyDemandMillis = 0L,
                    projected30DayDemandMillis = 0L,
                    daysOfCover = null,
                    riskLevel = InventoryRiskLevel.NO_DATA,
                    suggestedReorderQtyMillis = 0L,
                    estimatedReorderCostPaise = 0L,
                    note = "No sales movements in the last 90 days"
                )
            }
            return InventoryForecastResult(
                maturity = ForecastMaturity.UNAVAILABLE,
                historicalPeriodLabel = "No sales/movement history in last 90 days",
                lookbackDays = 0,
                allItems = rows,
                unavailableReason = "Record sales invoices or stock-out movements so daily demand velocity can be calculated."
            )
        }

        val lookbackDays = (((nowMillis - earliestData) / DAY_MS).toInt() + 1).coerceIn(1, 90)
        val recentCutoff = nowMillis - 30L * DAY_MS
        val recentDays = min(30.0, lookbackDays.toDouble())
        val priorDays = (lookbackDays - 30).coerceAtLeast(0).toDouble()

        // Prefer stock movements when recorded for a product; fallback to invoice lines to avoid double counting.
        val movRecentNet = mutableMapOf<String, Long>()
        val movPriorNet = mutableMapOf<String, Long>()
        val productsWithMovements = mutableSetOf<String>()
        val lastSoldByProduct = mutableMapOf<String, Long>()

        saleMovements.forEach { mov ->
            productsWithMovements.add(mov.productId)
            val isReturn = mov.parsedMovementType == StockMovementType.SALES_RETURN
            val delta = if (isReturn) -abs(mov.quantityDeltaMillis) else abs(mov.quantityDeltaMillis)
            if (!isReturn) {
                val prev = lastSoldByProduct[mov.productId] ?: 0L
                if (mov.effectiveDateMillis > prev) lastSoldByProduct[mov.productId] = mov.effectiveDateMillis
            }
            if (mov.effectiveDateMillis >= recentCutoff) {
                movRecentNet[mov.productId] = (movRecentNet[mov.productId] ?: 0L) + delta
            } else {
                movPriorNet[mov.productId] = (movPriorNet[mov.productId] ?: 0L) + delta
            }
        }

        val invRecentNet = mutableMapOf<String, Long>()
        val invPriorNet = mutableMapOf<String, Long>()
        finalizedSales.forEach { inv ->
            inv.lineItems.forEach { line ->
                val pid = line.productId
                if (pid.isBlank()) return@forEach
                val prev = lastSoldByProduct[pid] ?: 0L
                if (inv.effectiveDateMillis > prev) lastSoldByProduct[pid] = inv.effectiveDateMillis
                if (inv.effectiveDateMillis >= recentCutoff) {
                    invRecentNet[pid] = (invRecentNet[pid] ?: 0L) + line.quantityMillis
                } else {
                    invPriorNet[pid] = (invPriorNet[pid] ?: 0L) + line.quantityMillis
                }
            }
        }
        creditNotes.forEach { cn ->
            cn.lineItems.forEach { line ->
                val pid = line.productId
                if (pid.isBlank()) return@forEach
                if (cn.effectiveDateMillis >= recentCutoff) {
                    invRecentNet[pid] = (invRecentNet[pid] ?: 0L) - line.quantityMillis
                } else {
                    invPriorNet[pid] = (invPriorNet[pid] ?: 0L) - line.quantityMillis
                }
            }
        }

        val items = activeProducts.map { prod ->
            val useMov = prod.id in productsWithMovements
            val recQty = (if (useMov) movRecentNet[prod.id] else invRecentNet[prod.id])?.coerceAtLeast(0L) ?: 0L
            val priQty = (if (useMov) movPriorNet[prod.id] else invPriorNet[prod.id])?.coerceAtLeast(0L) ?: 0L
            val recDailyMillis = recQty / recentDays
            val priDailyMillis = if (priorDays >= 1.0) priQty / priorDays else recDailyMillis
            val weightedDailyMillis = if (priorDays >= 1.0) {
                0.60 * recDailyMillis + 0.40 * priDailyMillis
            } else {
                recDailyMillis
            }.coerceAtLeast(0.0)

            val projected30dMillis = (weightedDailyMillis * 30.0).roundToLong().coerceAtLeast(0L)
            val dailyUnits = weightedDailyMillis / 1000.0
            val stockMillis = prod.stockQuantityMillis.coerceAtLeast(0L)
            val daysOfCover = if (weightedDailyMillis > 0.01) stockMillis / weightedDailyMillis else null

            val lastSaleTs = listOfNotNull(lastSoldByProduct[prod.id], prod.lastSoldAtMillis).maxOrNull()
            val daysSinceSale = lastSaleTs?.let { ((nowMillis - it) / DAY_MS).toInt().coerceAtLeast(0) }

            val risk = when {
                stockMillis <= 0L && weightedDailyMillis > 0.0 -> InventoryRiskLevel.CRITICAL
                daysOfCover != null && daysOfCover <= 7.0 -> InventoryRiskLevel.CRITICAL
                daysOfCover != null && daysOfCover <= 14.0 -> InventoryRiskLevel.WARNING
                weightedDailyMillis <= 0.0 && stockMillis > 0L -> InventoryRiskLevel.SLOW_MOVING
                dailyUnits < 0.05 && stockMillis > 0L -> InventoryRiskLevel.SLOW_MOVING
                (daysSinceSale != null && daysSinceSale >= 60 && stockMillis > 0L) -> InventoryRiskLevel.SLOW_MOVING
                daysOfCover != null && daysOfCover > 120.0 -> InventoryRiskLevel.OVERSTOCK
                weightedDailyMillis <= 0.0 -> InventoryRiskLevel.NO_DATA
                else -> InventoryRiskLevel.HEALTHY
            }

            // Target 45 days of cover + safety buffer (max of reorderLevel or 7 days demand)
            val safetyBufferMillis = max(prod.reorderLevelMillis, (weightedDailyMillis * 7.0).roundToLong())
            val targetStockMillis = (weightedDailyMillis * 45.0).roundToLong() + safetyBufferMillis
            val rawReorderMillis = if (weightedDailyMillis > 0.0 && (risk == InventoryRiskLevel.CRITICAL || risk == InventoryRiskLevel.WARNING || stockMillis < prod.reorderLevelMillis)) {
                (targetStockMillis - stockMillis).coerceAtLeast(0L)
            } else {
                0L
            }
            // Round up to nearest whole unit (1000 millis)
            val reorderMillis = if (rawReorderMillis > 0L) {
                ceil(rawReorderMillis / 1000.0).toLong() * 1000L
            } else {
                0L
            }
            val unitCostPaise = prod.purchasePricePaise.coerceAtLeast(0L)
            val estReorderCost = ((reorderMillis / 1000.0) * unitCostPaise).roundToLong().coerceAtLeast(0L)

            val note = when (risk) {
                InventoryRiskLevel.CRITICAL ->
                    if (stockMillis <= 0L) "Out of stock with active demand"
                    else "Projected stockout in ${String.format(Locale.US, "%.1f", daysOfCover ?: 0.0)} days"
                InventoryRiskLevel.WARNING ->
                    "${String.format(Locale.US, "%.0f", daysOfCover ?: 0.0)} days of cover left — reorder recommended"
                InventoryRiskLevel.OVERSTOCK ->
                    "${String.format(Locale.US, "%.0f", daysOfCover ?: 0.0)} days of cover (>120d threshold)"
                InventoryRiskLevel.SLOW_MOVING ->
                    if (daysSinceSale != null) "No recent movement ($daysSinceSale d since last sale)"
                    else "Very low turnover (<0.05 units/day)"
                InventoryRiskLevel.HEALTHY ->
                    "${String.format(Locale.US, "%.0f", daysOfCover ?: 0.0)} days of cover at current velocity"
                InventoryRiskLevel.NO_DATA -> "No stock movement recorded yet"
            }

            ProductInventoryForecast(
                productId = prod.id,
                productName = prod.name,
                sku = prod.sku,
                currentStockMillis = stockMillis,
                avgDailyDemandMillis = weightedDailyMillis.roundToLong(),
                projected30DayDemandMillis = projected30dMillis,
                daysOfCover = daysOfCover,
                riskLevel = risk,
                suggestedReorderQtyMillis = reorderMillis,
                estimatedReorderCostPaise = estReorderCost,
                note = note
            )
        }

        val stockoutAlerts = items
            .filter { it.riskLevel == InventoryRiskLevel.CRITICAL || it.riskLevel == InventoryRiskLevel.WARNING }
            .sortedBy { it.daysOfCover ?: 0.0 }
        val suggestedReorders = items
            .filter { it.suggestedReorderQtyMillis > 0L }
            .sortedBy { it.daysOfCover ?: 0.0 }
        val slowMoving = items
            .filter { it.riskLevel == InventoryRiskLevel.SLOW_MOVING }
            .sortedByDescending { it.currentStockMillis }
        val overstock = items
            .filter { it.riskLevel == InventoryRiskLevel.OVERSTOCK }
            .sortedByDescending { it.daysOfCover ?: 0.0 }

        val maturity = when {
            lookbackDays < 14 -> ForecastMaturity.PRELIMINARY
            lookbackDays < 45 -> ForecastMaturity.MODERATE
            else -> ForecastMaturity.STRONG
        }

        return InventoryForecastResult(
            maturity = maturity,
            historicalPeriodLabel = "Last $lookbackDays days",
            lookbackDays = lookbackDays,
            stockoutAlerts = stockoutAlerts,
            suggestedReorders = suggestedReorders,
            slowMovingItems = slowMoving,
            overstockItems = overstock,
            allItems = items.sortedBy { it.riskLevel.ordinal },
            totalSuggestedReorderBudgetPaise = suggestedReorders.sumOf { it.estimatedReorderCostPaise }
        )
    }

    // ------------------------------------------------------------------------
    // FEATURE 3: CUSTOMER ANALYTICS
    // ------------------------------------------------------------------------
    fun analyzeCustomers(
        snapshot: WorkspaceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): CustomerAnalyticsResult {
        val salesByParty = snapshot.invoices
            .filter { it.isFinalized && it.parsedType in SALES_TYPES && it.partyId.isNotBlank() && it.effectiveDateMillis > 0L }
            .groupBy { it.partyId }

        val creditsByParty = snapshot.invoices
            .filter { it.isFinalized && it.parsedType == InvoiceType.CREDIT_NOTE && it.partyId.isNotBlank() }
            .groupBy { it.partyId }

        if (salesByParty.isEmpty()) {
            return CustomerAnalyticsResult(
                maturity = ForecastMaturity.UNAVAILABLE,
                historicalPeriodLabel = "No linked customer sales",
                totalCustomersAnalyzed = 0,
                totalRevenuePaise = 0L,
                unavailableReason = "Link finalized sales invoices to customer profiles to compute value segments, repeat frequency, and churn signals."
            )
        }

        val partyMap = snapshot.parties.associateBy { it.id }
        val allSales = salesByParty.values.flatten()
        val earliestMillis = allSales.minOf { it.effectiveDateMillis }
        val totalSpanDays = ((nowMillis - earliestMillis) / DAY_MS).toInt().coerceAtLeast(1)

        data class RawCustomer(
            val partyId: String,
            val name: String,
            val netRevenuePaise: Long,
            val invoiceCount: Int,
            val avgOrderValuePaise: Long,
            val avgDaysBetweenOrders: Double?,
            val daysSinceLastPurchase: Int,
            val outstandingPaise: Long
        )

        val raws = salesByParty.mapNotNull { (partyId, invs) ->
            val sorted = invs.sortedBy { it.effectiveDateMillis }
            val gross = sorted.sumOf { it.taxableTotalPaise }
            val returns = creditsByParty[partyId]?.sumOf { it.taxableTotalPaise } ?: 0L
            val net = (gross - returns).coerceAtLeast(0L)
            val count = sorted.size
            val aov = if (count > 0) net / count else 0L
            val avgGap = if (count >= 2) {
                val first = sorted.first().effectiveDateMillis
                val last = sorted.last().effectiveDateMillis
                ((last - first).toDouble() / DAY_MS) / (count - 1)
            } else {
                null
            }
            val lastTs = sorted.last().effectiveDateMillis
            val daysSinceLast = ((nowMillis - lastTs) / DAY_MS).toInt().coerceAtLeast(0)
            val outstanding = sorted.sumOf { it.outstandingPaise }
                .takeIf { it > 0L }
                ?: (partyMap[partyId]?.currentBalancePaise?.coerceAtLeast(0L) ?: 0L)
            val displayName = partyMap[partyId]?.name
                ?: sorted.last().partyName.ifBlank { "Customer" }

            RawCustomer(
                partyId = partyId,
                name = displayName,
                netRevenuePaise = net,
                invoiceCount = count,
                avgOrderValuePaise = aov,
                avgDaysBetweenOrders = avgGap,
                daysSinceLastPurchase = daysSinceLast,
                outstandingPaise = outstanding
            )
        }.sortedByDescending { it.netRevenuePaise }

        val totalRevenue = raws.sumOf { it.netRevenuePaise }
        val revenuesSorted = raws.map { it.netRevenuePaise.toDouble() }.sorted()
        val medianRev = median(revenuesSorted)
        val topQuarterCutoffIndex = max(1, ceil(raws.size * 0.25).toInt())
        val topQuartileIds = raws.take(topQuarterCutoffIndex).map { it.partyId }.toSet()

        val rows = raws.map { c ->
            val sharePct = if (totalRevenue > 0L) (c.netRevenuePaise * 100.0) / totalRevenue else 0.0
            val inactiveThresholdDays = max(30.0, (c.avgDaysBetweenOrders ?: 20.0) * 1.5)
            val isBecomingInactive = c.invoiceCount >= 2 && c.daysSinceLastPurchase > inactiveThresholdDays
            val isHighValue = c.netRevenuePaise > 0L && (
                (raws.size >= 4 && c.partyId in topQuartileIds) ||
                    (medianRev > 0.0 && c.netRevenuePaise >= medianRev * 2.0) ||
                    (raws.size < 4 && sharePct >= 40.0)
                )

            val segment = when {
                isBecomingInactive -> PredictiveCustomerSegment.BECOMING_INACTIVE
                isHighValue -> PredictiveCustomerSegment.HIGH_VALUE
                c.invoiceCount >= 2 -> PredictiveCustomerSegment.REPEAT
                else -> PredictiveCustomerSegment.OCCASIONAL
            }

            val signal = when (segment) {
                PredictiveCustomerSegment.BECOMING_INACTIVE ->
                    "Last order ${c.daysSinceLastPurchase}d ago vs ~${String.format(Locale.US, "%.0f", c.avgDaysBetweenOrders ?: 0.0)}d cadence"
                PredictiveCustomerSegment.HIGH_VALUE ->
                    "${String.format(Locale.US, "%.1f", sharePct)}% of customer revenue"
                PredictiveCustomerSegment.REPEAT ->
                    if (c.avgDaysBetweenOrders != null) "Orders every ~${String.format(Locale.US, "%.0f", c.avgDaysBetweenOrders)} days"
                    else "${c.invoiceCount} orders recorded"
                PredictiveCustomerSegment.OCCASIONAL ->
                    "Single order (${c.daysSinceLastPurchase}d ago)"
            }

            CustomerAnalyticsRow(
                partyId = c.partyId,
                name = c.name,
                segment = segment,
                totalRevenuePaise = c.netRevenuePaise,
                revenueSharePercent = sharePct,
                invoiceCount = c.invoiceCount,
                avgOrderValuePaise = c.avgOrderValuePaise,
                avgDaysBetweenOrders = c.avgDaysBetweenOrders,
                daysSinceLastPurchase = c.daysSinceLastPurchase,
                outstandingPaise = c.outstandingPaise,
                signalNote = signal
            )
        }

        val contributions = PredictiveCustomerSegment.entries.map { seg ->
            val group = rows.filter { it.segment == seg }
            val segRev = group.sumOf { it.totalRevenuePaise }
            val share = if (totalRevenue > 0L) (segRev * 100.0) / totalRevenue else 0.0
            SegmentContribution(
                segment = seg,
                customerCount = group.size,
                revenuePaise = segRev,
                sharePercent = share
            )
        }.filter { it.customerCount > 0 }

        val maturity = when {
            rows.size < 2 || totalSpanDays < 14 -> ForecastMaturity.PRELIMINARY
            totalSpanDays < 45 -> ForecastMaturity.MODERATE
            else -> ForecastMaturity.STRONG
        }

        return CustomerAnalyticsResult(
            maturity = maturity,
            historicalPeriodLabel = "${formatPeriodRange(earliestMillis, nowMillis)} ($totalSpanDays days)",
            totalCustomersAnalyzed = rows.size,
            totalRevenuePaise = totalRevenue,
            segmentContributions = contributions,
            highValueCustomers = rows.filter { it.segment == PredictiveCustomerSegment.HIGH_VALUE },
            repeatCustomers = rows.filter { it.invoiceCount >= 2 },
            becomingInactiveCustomers = rows.filter { it.segment == PredictiveCustomerSegment.BECOMING_INACTIVE },
            allCustomers = rows
        )
    }

    // ------------------------------------------------------------------------
    // FEATURE 4: EXPENSE ANALYTICS
    // Net of GST ITC, excludes reversed expenses.
    // ------------------------------------------------------------------------
    fun analyzeExpenses(
        snapshot: WorkspaceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): ExpenseAnalyticsResult {
        val activeExpenses = snapshot.expenses
            .filter { !it.isReversed && it.amountPaise > 0L && it.effectiveDateMillis > 0L }
            .sortedBy { it.effectiveDateMillis }

        if (activeExpenses.size < 2) {
            return ExpenseAnalyticsResult(
                maturity = ForecastMaturity.UNAVAILABLE,
                historicalPeriodLabel = "${activeExpenses.size} active expense(s)",
                unavailableReason = "Record at least 2 non-reversed expenses to detect rising categories, Z-score anomalies, and recurring bills."
            )
        }

        val earliestMillis = activeExpenses.first().effectiveDateMillis
        val spanDays = ((nowMillis - earliestMillis) / DAY_MS).toInt().coerceAtLeast(1)

        // Split recent vs prior window (30d vs 30d if span >= 45d, else midpoint split)
        val splitMillis = if (spanDays >= 45) {
            nowMillis - 30L * DAY_MS
        } else {
            earliestMillis + ((nowMillis - earliestMillis) / 2L)
        }
        val priorStartMillis = if (spanDays >= 45) splitMillis - 30L * DAY_MS else earliestMillis

        val categoryGroups = activeExpenses.groupBy { it.displayCategoryLabel }
        val increasingCategories = mutableListOf<ExpenseCategoryTrend>()

        categoryGroups.forEach { (cat, list) ->
            val priorSum = list.filter { it.effectiveDateMillis in priorStartMillis until splitMillis }
                .sumOf { it.amountPaise }
            val recentSum = list.filter { it.effectiveDateMillis >= splitMillis }
                .sumOf { it.amountPaise }

            if (priorSum > 0L && recentSum > priorSum) {
                val changePct = ((recentSum - priorSum) * 100.0) / priorSum
                if (changePct >= 10.0) {
                    val excess = recentSum - priorSum
                    increasingCategories.add(
                        ExpenseCategoryTrend(
                            categoryLabel = cat,
                            priorPeriodPaise = priorSum,
                            recentPeriodPaise = recentSum,
                            changePercent = changePct,
                            isIncreasing = true,
                            savingOpportunityPaise = excess,
                            recommendation = "Review $cat spend (+${String.format(Locale.US, "%.0f", changePct)}% vs prior period); returning to baseline saves ~${FinancialCalculator.formatInrCompact(excess)}."
                        )
                    )
                }
            }
        }
        increasingCategories.sortByDescending { it.savingOpportunityPaise }

        // Unusual spending via leave-one-out Z-score (|z| >= 1.8) to prevent small-sample masking
        val anomalies = mutableListOf<ExpenseAnomalyItem>()
        activeExpenses.forEach { exp ->
            val catPeers = categoryGroups[exp.displayCategoryLabel].orEmpty()
                .filter { it !== exp && it.id != exp.id }
                .map { it.amountPaise.toDouble() }
            val (peerVals, scopeLabel) = if (catPeers.size >= 2) {
                catPeers to exp.displayCategoryLabel
            } else {
                activeExpenses
                    .filter { it !== exp && it.id != exp.id }
                    .map { it.amountPaise.toDouble() } to "overall expense pool"
            }
            if (peerVals.size >= 2) {
                val mean = peerVals.average()
                // Floor std at 5% of baseline mean so identical baselines still yield realistic z-scores
                val std = max(standardDeviation(peerVals), mean * 0.05)
                if (std > 1.0) {
                    val z = (exp.amountPaise - mean) / std
                    if (abs(z) >= Z_ANOMALY_THRESHOLD && exp.amountPaise > mean) {
                        anomalies.add(
                            ExpenseAnomalyItem(
                                expenseId = exp.id,
                                title = exp.title.ifBlank { exp.vendorName ?: exp.displayCategoryLabel },
                                categoryLabel = exp.displayCategoryLabel,
                                amountPaise = exp.amountPaise,
                                baselineMeanPaise = mean.roundToLong(),
                                zScore = z,
                                dateMillis = exp.effectiveDateMillis,
                                reason = "${String.format(Locale.US, "%.1f", z.coerceAtMost(99.9))}σ above $scopeLabel baseline (${FinancialCalculator.formatInrCompact(mean.roundToLong())})"
                            )
                        )
                    }
                }
            }
        }
        anomalies.sortByDescending { it.zScore }

        // Recurring expenses detection
        val recurring = detectRecurringExpenses(activeExpenses)

        val opportunities = buildList {
            increasingCategories.take(3).forEach { add(it.recommendation) }
            anomalies.take(2).forEach { item ->
                add("Verify unusual ${item.categoryLabel} entry (${item.title}: ${FinancialCalculator.formatInrCompact(item.amountPaise)}) against vendor quote.")
            }
            recurring.filter { it.cadenceLabel == "Monthly" }.take(2).forEach { rec ->
                add("Renegotiate recurring ${rec.keyLabel} (~${FinancialCalculator.formatInrCompact(rec.estimatedMonthlyCostPaise)}/mo) for annual billing discount.")
            }
        }

        val totalPotentialSaving = increasingCategories.sumOf { it.savingOpportunityPaise } +
            anomalies.sumOf { (it.amountPaise - it.baselineMeanPaise).coerceAtLeast(0L) }

        val maturity = when {
            activeExpenses.size < 4 || spanDays < 14 -> ForecastMaturity.PRELIMINARY
            spanDays < 45 -> ForecastMaturity.MODERATE
            else -> ForecastMaturity.STRONG
        }

        return ExpenseAnalyticsResult(
            maturity = maturity,
            historicalPeriodLabel = "${formatPeriodRange(earliestMillis, nowMillis)} ($spanDays days)",
            increasingCategories = increasingCategories,
            unusualSpends = anomalies.take(10),
            recurringExpenses = recurring.take(10),
            costSavingOpportunities = opportunities,
            totalPotentialSavingPaise = totalPotentialSaving
        )
    }

    private fun detectRecurringExpenses(expenses: List<Expense>): List<RecurringExpenseItem> {
        val grouped = expenses.groupBy { exp ->
            val name = exp.vendorName?.trim()?.takeIf { it.isNotEmpty() } ?: exp.title.trim()
            "${exp.displayCategoryLabel.lowercase(Locale.US)}|${name.lowercase(Locale.US)}"
        }

        return grouped.values.mapNotNull { group ->
            if (group.size < 2) return@mapNotNull null
            val sorted = group.sortedBy { it.effectiveDateMillis }
            val intervals = sorted.zipWithNext { a, b ->
                ((b.effectiveDateMillis - a.effectiveDateMillis).toDouble() / DAY_MS)
            }
            val avgInterval = intervals.average()
            val cadence = when {
                avgInterval in 5.0..10.0 -> "Weekly"
                avgInterval in 12.0..18.0 -> "Bi-weekly"
                avgInterval in 20.0..40.0 -> "Monthly"
                else -> return@mapNotNull null
            }

            val amounts = sorted.map { it.amountPaise.toDouble() }
            val avgAmt = amounts.average()
            if (avgAmt <= 0.0) return@mapNotNull null
            val maxDeviation = amounts.maxOf { abs(it - avgAmt) / avgAmt }
            if (maxDeviation > 0.25) return@mapNotNull null

            val monthlyEst = when (cadence) {
                "Weekly" -> (avgAmt * 4.33).roundToLong()
                "Bi-weekly" -> (avgAmt * 2.16).roundToLong()
                else -> avgAmt.roundToLong()
            }
            val sample = sorted.last()
            val keyLabel = sample.vendorName?.takeIf { it.isNotBlank() } ?: sample.title.ifBlank { sample.displayCategoryLabel }

            RecurringExpenseItem(
                keyLabel = keyLabel,
                categoryLabel = sample.displayCategoryLabel,
                occurrenceCount = sorted.size,
                avgIntervalDays = avgInterval,
                avgAmountPaise = avgAmt.roundToLong(),
                estimatedMonthlyCostPaise = monthlyEst,
                cadenceLabel = cadence
            )
        }.sortedByDescending { it.estimatedMonthlyCostPaise }
    }

    // ------------------------------------------------------------------------
    // FEATURE 5: EXPLAINABLE BUSINESS HEALTH SCORE (0..100)
    // Uses true COGS via FinancialReportEngine.computeProfitAndLoss.
    // Excludes missing pillars and re-normalizes remaining weights.
    // ------------------------------------------------------------------------
    fun computeBusinessHealth(
        snapshot: WorkspaceSnapshot,
        sales: SalesForecastResult,
        inventory: InventoryForecastResult,
        customers: CustomerAnalyticsResult,
        expenses: ExpenseAnalyticsResult,
        nowMillis: Long = System.currentTimeMillis()
    ): BusinessHealthScoreResult {
        val allTimeWindow = DateRangeWindow(
            startMillis = 0L,
            endMillis = nowMillis + DAY_MS,
            label = "All recorded history"
        )
        val pnl = FinancialReportEngine.computeProfitAndLoss(
            snapshot = snapshot,
            filters = ReportFilterState(
                dateFilter = DashboardDateFilter.CUSTOM,
                accountingBasis = AccountingBasis.ACCRUAL
            ),
            dateWindow = allTimeWindow,
            basis = AccountingBasis.ACCRUAL
        )

        // Pillar 1: Revenue Trends (20%)
        val revHasData = sales.maturity != ForecastMaturity.UNAVAILABLE
        val revScore = if (!revHasData) 0 else when (sales.monthlyTrendDirection) {
            TrendDirection.GROWING -> 88
            TrendDirection.FLAT -> 72
            TrendDirection.DECLINING -> 42
        }
        val pRevenue = HealthPillarScore(
            id = "revenue_trend",
            name = "Revenue Trend",
            score = revScore,
            weightPercent = 20,
            hasData = revHasData,
            statusLabel = if (!revHasData) "No Data" else sales.monthlyTrendDirection.label,
            metricValueText = if (!revHasData) "—" else "${FinancialCalculator.formatInrCompact(sales.nextMonthForecast.pointEstimatePaise)} est/mo",
            formulaNote = "Damped OLS daily slope over active sales span (${sales.activeDaysSpan} active days).",
            guidance = when {
                !revHasData -> "Log finalized sales to unlock revenue scoring."
                sales.monthlyTrendDirection == TrendDirection.DECLINING -> "Run promotions or follow up with inactive repeat buyers."
                sales.monthlyTrendDirection == TrendDirection.GROWING -> "Protect stock cover on fast-moving SKUs."
                else -> "Maintain sales momentum with cross-sell bundles."
            }
        )

        // Pillar 2: Gross Profit Margin (20% — true COGS from FinancialReportEngine)
        val gmHasData = pnl.netRevenuePaise > 0L
        val gmPct = pnl.grossMarginPercent
        val gmScore = if (!gmHasData) 0 else when {
            gmPct >= 35.0 -> 95
            gmPct >= 25.0 -> 82
            gmPct >= 15.0 -> 68
            gmPct >= 5.0 -> 48
            else -> 28
        }
        val pGrossMargin = HealthPillarScore(
            id = "gross_margin",
            name = "Gross Profit Margin",
            score = gmScore,
            weightPercent = 20,
            hasData = gmHasData,
            statusLabel = if (!gmHasData) "No Data" else if (gmPct >= 25.0) "Healthy" else if (gmPct >= 15.0) "Fair" else "Tight",
            metricValueText = if (!gmHasData) "—" else "${String.format(Locale.US, "%.1f", gmPct)}%",
            formulaNote = "(Net Revenue − COGS) ÷ Net Revenue via Accrual P&L engine (GST excluded).",
            guidance = when {
                !gmHasData -> "Record sales and purchase costs to score margin."
                gmPct < 15.0 -> "Review supplier purchase rates and heavy item discounts."
                gmPct < 25.0 -> "Shift mix toward higher-margin categories."
                else -> "Strong unit economics; preserve pricing discipline."
            }
        )

        // Pillar 3: Expense Control (15%)
        val expHasData = pnl.operatingExpensesPaise > 0L || expenses.maturity != ForecastMaturity.UNAVAILABLE
        val opExRatio = if (pnl.netRevenuePaise > 0L) (pnl.operatingExpensesPaise * 100.0) / pnl.netRevenuePaise else 0.0
        val expScore = if (!expHasData) 0 else {
            val base = when {
                pnl.netRevenuePaise <= 0L -> 55
                opExRatio <= 15.0 -> 92
                opExRatio <= 25.0 -> 80
                opExRatio <= 40.0 -> 62
                else -> 40
            }
            (base - (expenses.increasingCategories.size * 5) - (expenses.unusualSpends.size * 4)).coerceIn(15, 100)
        }
        val pExpenses = HealthPillarScore(
            id = "expense_trend",
            name = "Expense Efficiency",
            score = expScore,
            weightPercent = 15,
            hasData = expHasData,
            statusLabel = if (!expHasData) "No Data" else if (expScore >= 75) "Controlled" else if (expScore >= 55) "Watch" else "Elevated",
            metricValueText = if (!expHasData) "—" else if (pnl.netRevenuePaise > 0L) "${String.format(Locale.US, "%.1f", opExRatio)}% of sales" else "${expenses.increasingCategories.size} rising",
            formulaNote = "Operating Expenses ÷ Net Revenue (net of GST ITC), penalized for rising/anomalous categories.",
            guidance = when {
                !expHasData -> "Record operating expenses to monitor cost control."
                expenses.increasingCategories.isNotEmpty() -> "Inspect ${expenses.increasingCategories.first().categoryLabel} first."
                else -> "Operating costs are well aligned with revenue."
            }
        )

        // Pillar 4: Inventory Efficiency (15%)
        val invItems = inventory.allItems.filter { it.riskLevel != InventoryRiskLevel.NO_DATA }
        val invHasData = invItems.isNotEmpty()
        val invScore = if (!invHasData) 0 else {
            val healthyCount = invItems.count { it.riskLevel == InventoryRiskLevel.HEALTHY }
            val criticalCount = invItems.count { it.riskLevel == InventoryRiskLevel.CRITICAL }
            val warningCount = invItems.count { it.riskLevel == InventoryRiskLevel.WARNING }
            val slowOrOver = invItems.count { it.riskLevel == InventoryRiskLevel.SLOW_MOVING || it.riskLevel == InventoryRiskLevel.OVERSTOCK }
            val ratioHealthy = healthyCount.toDouble() / invItems.size
            (40.0 + ratioHealthy * 60.0 - criticalCount * 8.0 - warningCount * 3.0 - slowOrOver * 4.0)
                .roundToInt()
                .coerceIn(10, 100)
        }
        val pInventory = HealthPillarScore(
            id = "inventory_efficiency",
            name = "Inventory Efficiency",
            score = invScore,
            weightPercent = 15,
            hasData = invHasData,
            statusLabel = if (!invHasData) "No Data" else if (invScore >= 75) "Balanced" else if (invScore >= 55) "Attention" else "At Risk",
            metricValueText = if (!invHasData) "—" else "${inventory.stockoutAlerts.size} alerts / ${invItems.size} SKUs",
            formulaNote = "Share of active SKUs in optimal 15–120 day cover band, minus stockout/slow-moving penalties.",
            guidance = when {
                !invHasData -> "Track product stock & sales to score inventory."
                inventory.stockoutAlerts.isNotEmpty() -> "Reorder ${inventory.stockoutAlerts.first().productName} to prevent lost sales."
                inventory.overstockItems.isNotEmpty() -> "Clear excess stock in ${inventory.overstockItems.first().productName}."
                else -> "Stock levels match recent demand well."
            }
        )

        // Pillar 5: Outstanding Receivables (15%)
        val totalReceivables = snapshot.invoices
            .filter { it.isFinalized && it.parsedType in SALES_TYPES }
            .sumOf { it.outstandingPaise }
        val totalSalesGross = snapshot.invoices
            .filter { it.isFinalized && it.parsedType in SALES_TYPES }
            .sumOf { it.grandTotalPaise }
        val arHasData = totalSalesGross > 0L
        val arRatioPct = if (arHasData) (totalReceivables * 100.0) / totalSalesGross else 0.0
        val arScore = if (!arHasData) 0 else when {
            arRatioPct <= 10.0 -> 95
            arRatioPct <= 20.0 -> 82
            arRatioPct <= 35.0 -> 65
            arRatioPct <= 50.0 -> 45
            else -> 25
        }
        val pReceivables = HealthPillarScore(
            id = "receivables",
            name = "Receivables Health",
            score = arScore,
            weightPercent = 15,
            hasData = arHasData,
            statusLabel = if (!arHasData) "No Data" else if (arRatioPct <= 20.0) "Strong" else if (arRatioPct <= 35.0) "Moderate" else "Tight",
            metricValueText = if (!arHasData) "—" else "${String.format(Locale.US, "%.1f", arRatioPct)}% uncollected",
            formulaNote = "Open Customer Receivables ÷ Total Finalized Sales Gross Value.",
            guidance = when {
                !arHasData -> "Issue invoices to track collections efficiency."
                arRatioPct > 20.0 -> "Follow up on pending customer balances to speed up cash inflow."
                else -> "Healthy collection pace across credit customers."
            }
        )

        // Pillar 6: Cash Flow Indicators (15%)
        val inflows = snapshot.paymentTransactions
            .filter { it.parsedDirection == PaymentDirection.INFLOW }
            .sumOf { it.amountPaise }
        val outflows = snapshot.paymentTransactions
            .filter { it.parsedDirection == PaymentDirection.OUTFLOW }
            .sumOf { it.amountPaise } +
            snapshot.expenses.filter { !it.isReversed }.sumOf { it.totalOutflowPaise }
        val cfHasData = inflows > 0L || outflows > 0L
        val netCashFlow = inflows - outflows
        val cfScore = if (!cfHasData) 0 else when {
            outflows == 0L && inflows > 0L -> 95
            inflows >= outflows * 1.25 -> 92
            inflows >= outflows -> 78
            inflows >= outflows * 0.8 -> 55
            else -> 32
        }
        val pCashFlow = HealthPillarScore(
            id = "cash_flow",
            name = "Cash Flow Indicator",
            score = cfScore,
            weightPercent = 15,
            hasData = cfHasData,
            statusLabel = if (!cfHasData) "No Data" else if (netCashFlow >= 0L) "Positive" else "Negative",
            metricValueText = if (!cfHasData) "—" else "${if (netCashFlow >= 0L) "+" else ""}${FinancialCalculator.formatInrCompact(netCashFlow)}",
            formulaNote = "Actual Payment Inflows − (Payouts/Refunds + Non-reversed Expense Outflows).",
            guidance = when {
                !cfHasData -> "Record payment receipts and expenses to monitor cash flow."
                netCashFlow < 0L -> "Tighten credit terms and defer non-essential outflows."
                else -> "Positive cash cushion supports restocking and growth."
            }
        )

        val pillars = listOf(pRevenue, pGrossMargin, pExpenses, pInventory, pReceivables, pCashFlow)
        val activePillars = pillars.filter { it.hasData }
        if (activePillars.isEmpty()) {
            return BusinessHealthScoreResult(
                overallScore = 0,
                gradeLabel = "No Data",
                maturity = ForecastMaturity.UNAVAILABLE,
                historicalPeriodLabel = "No financial records yet",
                pillars = pillars,
                unavailableReason = "Record sales invoices, expenses, inventory, or payments to compute your explainable Business Health Score."
            )
        }

        val totalWeight = activePillars.sumOf { it.weightPercent }.toDouble()
        val weightedScore = activePillars
            .sumOf { it.score * (it.weightPercent / totalWeight) }
            .roundToInt()
            .coerceIn(0, 100)

        val gradeLabel = when {
            weightedScore >= 85 -> "Excellent"
            weightedScore >= 70 -> "Healthy"
            weightedScore >= 55 -> "Fair"
            weightedScore >= 40 -> "Needs Attention"
            else -> "Critical"
        }

        val maturity = when {
            activePillars.size <= 2 -> ForecastMaturity.PRELIMINARY
            activePillars.size <= 4 -> ForecastMaturity.MODERATE
            else -> ForecastMaturity.STRONG
        }

        return BusinessHealthScoreResult(
            overallScore = weightedScore,
            gradeLabel = gradeLabel,
            maturity = maturity,
            historicalPeriodLabel = if (sales.maturity != ForecastMaturity.UNAVAILABLE) sales.historicalPeriodLabel else "All recorded history",
            pillars = pillars
        )
    }

    // ------------------------------------------------------------------------
    // Pure statistical helpers
    // ------------------------------------------------------------------------
    private fun dayIndex(millis: Long): Long = millis / DAY_MS

    private fun computeLinearSlope(y: DoubleArray): Double {
        val n = y.size
        if (n < 2) return 0.0
        val xMean = (n - 1) / 2.0
        val yMean = y.average()
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val dx = i - xMean
            num += dx * (y[i] - yMean)
            den += dx * dx
        }
        return if (den > 0.0) num / den else 0.0
    }

    private fun standardDeviation(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return sqrt(variance.coerceAtLeast(0.0))
    }

    private fun median(sorted: List<Double>): Double {
        if (sorted.isEmpty()) return 0.0
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }

    private fun formatPeriodRange(startMillis: Long, endMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM yy", Locale.US)
        return "${fmt.format(Date(startMillis))} – ${fmt.format(Date(endMillis))}"
    }
}
