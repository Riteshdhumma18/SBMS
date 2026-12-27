package com.example.domain.analytics

import com.example.domain.accounting.FinancialCalculator
import java.util.Locale

/**
 * Strictly separated explanation layer running 100% locally on-device.
 * NEVER alters numerical forecasts and transmits ZERO business data off the device.
 */
interface AnalyticsExplanationProvider {
    fun explainSalesForecast(result: SalesForecastResult): LocalExplanation
    fun explainInventoryForecast(result: InventoryForecastResult): LocalExplanation
    fun explainCustomerAnalytics(result: CustomerAnalyticsResult): LocalExplanation
    fun explainExpenseAnalytics(result: ExpenseAnalyticsResult): LocalExplanation
    fun explainBusinessHealth(result: BusinessHealthScoreResult): LocalExplanation
}

object LocalAnalyticsNarrator : AnalyticsExplanationProvider {

    override fun explainSalesForecast(result: SalesForecastResult): LocalExplanation {
        if (result.maturity == ForecastMaturity.UNAVAILABLE) {
            return LocalExplanation(
                sectionTitle = "Local Explanation",
                summary = result.unavailableReason.ifBlank {
                    "Not enough finalized sales history to generate a reliable numerical forecast yet."
                },
                highlights = listOf("Record at least 2 finalized invoices across multiple days to unlock baseline projections."),
                cautionNote = "No speculative numbers are shown when historical data is insufficient."
            )
        }
        val wk = FinancialCalculator.formatInrCompact(result.nextWeekForecast.pointEstimatePaise)
        val wkLow = FinancialCalculator.formatInrCompact(result.nextWeekForecast.lowerBoundPaise)
        val wkHigh = FinancialCalculator.formatInrCompact(result.nextWeekForecast.upperBoundPaise)
        val mo = FinancialCalculator.formatInrCompact(result.nextMonthForecast.pointEstimatePaise)
        val directionText = when (result.monthlyTrendDirection) {
            TrendDirection.GROWING -> "an upward trajectory"
            TrendDirection.DECLINING -> "a softening trajectory"
            TrendDirection.FLAT -> "a steady trajectory"
        }
        return LocalExplanation(
            sectionTitle = "Local Explanation (On-Device)",
            summary = "Using ${result.invoicesAnalyzed} finalized sales records over ${result.historicalPeriodLabel}, revenue shows $directionText. The baseline model estimates next week around $wk ($wkLow to $wkHigh) and next 30 days around $mo.",
            highlights = buildList {
                add("Model: ${result.modelName}")
                add("Interval width reflects observed day-to-day sales volatility (±${formatPct(result.nextWeekForecast.marginPercent)} weekly).")
                if (result.productDemands.isNotEmpty()) {
                    val top = result.productDemands.first()
                    add("Top expected demand: ${top.productName} (${formatQty(top.projectedNext30DaysMillis)} units / 30d).")
                }
            },
            cautionNote = if (result.maturity == ForecastMaturity.PRELIMINARY) {
                "Preliminary estimate: limited history means wider uncertainty. Treat this as directional guidance, not a guaranteed outcome."
            } else {
                "Statistical baseline only — excludes unrecorded seasonality, promotions, or supply disruptions."
            }
        )
    }

    override fun explainInventoryForecast(result: InventoryForecastResult): LocalExplanation {
        if (result.maturity == ForecastMaturity.UNAVAILABLE) {
            return LocalExplanation(
                sectionTitle = "Local Explanation",
                summary = result.unavailableReason.ifBlank {
                    "Add active products and finalized sales or stock movements to compute local demand velocity."
                }
            )
        }
        val budget = FinancialCalculator.formatInrCompact(result.totalSuggestedReorderBudgetPaise)
        return LocalExplanation(
            sectionTitle = "Local Explanation (On-Device)",
            summary = "Across ${result.allItems.size} active SKUs analyzed over ${result.lookbackDays} days: ${result.stockoutAlerts.size} face stockout or reorder risk, ${result.slowMovingItems.size} are slow-moving, and ${result.overstockItems.size} appear overstocked.",
            highlights = buildList {
                if (result.suggestedReorders.isNotEmpty()) {
                    add("Estimated replenishment budget for 45 days of cover: $budget.")
                }
                add("Reorder formulas apply weighted recent demand (60% recent / 40% prior) with a safety-stock buffer.")
            },
            cautionNote = "Verify supplier lead times before issuing purchase orders."
        )
    }

    override fun explainCustomerAnalytics(result: CustomerAnalyticsResult): LocalExplanation {
        if (result.maturity == ForecastMaturity.UNAVAILABLE) {
            return LocalExplanation(
                sectionTitle = "Local Explanation",
                summary = result.unavailableReason.ifBlank {
                    "Link sales invoices to customer profiles to reveal value segments and churn signals."
                }
            )
        }
        val topShare = result.segmentContributions
            .firstOrNull { it.segment == PredictiveCustomerSegment.HIGH_VALUE }
            ?.sharePercent ?: 0.0
        return LocalExplanation(
            sectionTitle = "Local Explanation (On-Device)",
            summary = "Analyzed ${result.totalCustomersAnalyzed} customers (${FinancialCalculator.formatInrCompact(result.totalRevenuePaise)} net taxable revenue). High-value accounts contribute ${formatPct(topShare)} of sales, and ${result.becomingInactiveCustomers.size} repeat buyers show signs of going inactive.",
            highlights = listOf(
                "${result.repeatCustomers.size} repeat buyers with 2+ finalized invoices.",
                "Inactivity triggers when silence exceeds 1.5× a customer's average order gap (minimum 30 days)."
            ),
            cautionNote = "All customer segmentation runs strictly on-device; zero customer records leave your phone."
        )
    }

    override fun explainExpenseAnalytics(result: ExpenseAnalyticsResult): LocalExplanation {
        if (result.maturity == ForecastMaturity.UNAVAILABLE) {
            return LocalExplanation(
                sectionTitle = "Local Explanation",
                summary = result.unavailableReason.ifBlank {
                    "Record non-reversed operating expenses to detect spending trends, anomalies, and recurring costs."
                }
            )
        }
        val saving = FinancialCalculator.formatInrCompact(result.totalPotentialSavingPaise)
        return LocalExplanation(
            sectionTitle = "Local Explanation (On-Device)",
            summary = "Detected ${result.increasingCategories.size} rising categories, ${result.unusualSpends.size} statistically unusual entries, and ${result.recurringExpenses.size} recurring commitments (all net of GST ITC).",
            highlights = buildList {
                if (result.totalPotentialSavingPaise > 0L) {
                    add("Estimated addressable cost-saving headroom: ~$saving based on historical baseline variance.")
                }
                add("Anomaly detection uses local Z-score (threshold |z| ≥ 1.8) against historical category averages.")
            },
            cautionNote = "One-off capital investments or annual renewals can legitimately trigger anomaly alerts."
        )
    }

    override fun explainBusinessHealth(result: BusinessHealthScoreResult): LocalExplanation {
        if (result.maturity == ForecastMaturity.UNAVAILABLE) {
            return LocalExplanation(
                sectionTitle = "Local Explanation",
                summary = result.unavailableReason.ifBlank {
                    "Post sales, purchase/COGS, and expense records to calculate an explainable Business Health Score."
                }
            )
        }
        val strongest = result.pillars.filter { it.hasData }.maxByOrNull { it.score }
        val weakest = result.pillars.filter { it.hasData }.minByOrNull { it.score }
        return LocalExplanation(
            sectionTitle = "Local Explanation (On-Device)",
            summary = "Overall Business Health is ${result.overallScore}/100 (${result.gradeLabel}), computed transparently from ${result.pillars.count { it.hasData }} active financial pillars over ${result.historicalPeriodLabel}.",
            highlights = buildList {
                strongest?.let { add("Strongest pillar: ${it.name} (${it.score}/100 — ${it.metricValueText}).") }
                weakest?.let { add("Biggest improvement lever: ${it.name} (${it.score}/100 — ${it.guidance}).") }
            },
            cautionNote = "Missing pillars are excluded from the weighted average rather than penalized as zero."
        )
    }

    private fun formatPct(value: Double): String = String.format(Locale.US, "%.1f%%", value)
    private fun formatQty(millis: Long): String {
        val whole = millis / 1000.0
        return if (whole == whole.toLong().toDouble()) "${whole.toLong()}" else String.format(Locale.US, "%.1f", whole)
    }
}
