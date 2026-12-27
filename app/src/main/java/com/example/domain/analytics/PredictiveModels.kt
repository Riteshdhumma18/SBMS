package com.example.domain.analytics

/**
 * Confidence/maturity tier for any local forecast or analytical insight.
 * Ensures unsupported estimates are NEVER presented as certain facts.
 */
enum class ForecastMaturity(val label: String, val badgeText: String) {
    UNAVAILABLE("Insufficient Data", "UNAVAILABLE"),
    PRELIMINARY("Preliminary Estimate", "PRELIMINARY"),
    MODERATE("Moderate Confidence", "MODERATE"),
    STRONG("Strong Historical Basis", "STRONG")
}

enum class TrendDirection(val label: String) {
    GROWING("Growing"),
    FLAT("Stable"),
    DECLINING("Declining")
}

data class ConfidenceIntervalPaise(
    val pointEstimatePaise: Long = 0L,
    val lowerBoundPaise: Long = 0L,
    val upperBoundPaise: Long = 0L,
    val confidenceLevelLabel: String = "80% interval",
    val marginPercent: Double = 0.0
)

data class ForecastSeriesPoint(
    val label: String,
    val valuePaise: Long,
    val lowerBoundPaise: Long = valuePaise,
    val upperBoundPaise: Long = valuePaise,
    val isForecast: Boolean = false
)

data class ProductDemandForecast(
    val productId: String,
    val productName: String,
    val sku: String,
    val historicalQtyMillis: Long,
    val projectedNext30DaysMillis: Long,
    val projectedRevenuePaise: Long,
    val velocityTrend: TrendDirection,
    val confidenceNote: String
)

data class SalesForecastResult(
    val maturity: ForecastMaturity,
    val historicalPeriodLabel: String,
    val activeDaysSpan: Int,
    val invoicesAnalyzed: Int,
    val modelName: String = "Damped Linear Trend + Exponential Smoothing (α=0.35)",
    val nextWeekForecast: ConfidenceIntervalPaise = ConfidenceIntervalPaise(),
    val nextMonthForecast: ConfidenceIntervalPaise = ConfidenceIntervalPaise(),
    val monthlyTrendSlopePaise: Long = 0L,
    val monthlyTrendDirection: TrendDirection = TrendDirection.FLAT,
    val series: List<ForecastSeriesPoint> = emptyList(),
    val productDemands: List<ProductDemandForecast> = emptyList(),
    val unavailableReason: String = ""
)

enum class InventoryRiskLevel(val label: String) {
    CRITICAL("Stockout Risk"),
    WARNING("Reorder Soon"),
    HEALTHY("Optimal"),
    OVERSTOCK("Overstock"),
    SLOW_MOVING("Slow-Moving"),
    NO_DATA("No Sales History")
}

data class ProductInventoryForecast(
    val productId: String,
    val productName: String,
    val sku: String,
    val currentStockMillis: Long,
    val avgDailyDemandMillis: Long,
    val projected30DayDemandMillis: Long,
    val daysOfCover: Double?,
    val riskLevel: InventoryRiskLevel,
    val suggestedReorderQtyMillis: Long,
    val estimatedReorderCostPaise: Long,
    val note: String
)

data class InventoryForecastResult(
    val maturity: ForecastMaturity,
    val historicalPeriodLabel: String,
    val lookbackDays: Int,
    val stockoutAlerts: List<ProductInventoryForecast> = emptyList(),
    val suggestedReorders: List<ProductInventoryForecast> = emptyList(),
    val slowMovingItems: List<ProductInventoryForecast> = emptyList(),
    val overstockItems: List<ProductInventoryForecast> = emptyList(),
    val allItems: List<ProductInventoryForecast> = emptyList(),
    val totalSuggestedReorderBudgetPaise: Long = 0L,
    val unavailableReason: String = ""
)

enum class PredictiveCustomerSegment(val label: String) {
    HIGH_VALUE("High-Value"),
    REPEAT("Repeat"),
    BECOMING_INACTIVE("Becoming Inactive"),
    OCCASIONAL("New / Occasional")
}

data class SegmentContribution(
    val segment: PredictiveCustomerSegment,
    val customerCount: Int,
    val revenuePaise: Long,
    val sharePercent: Double
)

data class CustomerAnalyticsRow(
    val partyId: String,
    val name: String,
    val segment: PredictiveCustomerSegment,
    val totalRevenuePaise: Long,
    val revenueSharePercent: Double,
    val invoiceCount: Int,
    val avgOrderValuePaise: Long,
    val avgDaysBetweenOrders: Double?,
    val daysSinceLastPurchase: Int,
    val outstandingPaise: Long,
    val signalNote: String
)

data class CustomerAnalyticsResult(
    val maturity: ForecastMaturity,
    val historicalPeriodLabel: String,
    val totalCustomersAnalyzed: Int,
    val totalRevenuePaise: Long,
    val segmentContributions: List<SegmentContribution> = emptyList(),
    val highValueCustomers: List<CustomerAnalyticsRow> = emptyList(),
    val repeatCustomers: List<CustomerAnalyticsRow> = emptyList(),
    val becomingInactiveCustomers: List<CustomerAnalyticsRow> = emptyList(),
    val allCustomers: List<CustomerAnalyticsRow> = emptyList(),
    val unavailableReason: String = ""
)

data class ExpenseCategoryTrend(
    val categoryLabel: String,
    val priorPeriodPaise: Long,
    val recentPeriodPaise: Long,
    val changePercent: Double,
    val isIncreasing: Boolean,
    val savingOpportunityPaise: Long,
    val recommendation: String
)

data class ExpenseAnomalyItem(
    val expenseId: String,
    val title: String,
    val categoryLabel: String,
    val amountPaise: Long,
    val baselineMeanPaise: Long,
    val zScore: Double,
    val dateMillis: Long,
    val reason: String
)

data class RecurringExpenseItem(
    val keyLabel: String,
    val categoryLabel: String,
    val occurrenceCount: Int,
    val avgIntervalDays: Double,
    val avgAmountPaise: Long,
    val estimatedMonthlyCostPaise: Long,
    val cadenceLabel: String
)

data class ExpenseAnalyticsResult(
    val maturity: ForecastMaturity,
    val historicalPeriodLabel: String,
    val increasingCategories: List<ExpenseCategoryTrend> = emptyList(),
    val unusualSpends: List<ExpenseAnomalyItem> = emptyList(),
    val recurringExpenses: List<RecurringExpenseItem> = emptyList(),
    val costSavingOpportunities: List<String> = emptyList(),
    val totalPotentialSavingPaise: Long = 0L,
    val unavailableReason: String = ""
)

data class HealthPillarScore(
    val id: String,
    val name: String,
    val score: Int, // 0..100
    val weightPercent: Int,
    val hasData: Boolean,
    val statusLabel: String,
    val metricValueText: String,
    val formulaNote: String,
    val guidance: String
)

data class BusinessHealthScoreResult(
    val overallScore: Int, // 0..100
    val gradeLabel: String,
    val maturity: ForecastMaturity,
    val historicalPeriodLabel: String,
    val pillars: List<HealthPillarScore> = emptyList(),
    val unavailableReason: String = ""
)

data class LocalExplanation(
    val sectionTitle: String,
    val summary: String,
    val highlights: List<String> = emptyList(),
    val cautionNote: String = ""
)

data class LocalPredictiveSnapshot(
    val generatedAtMillis: Long,
    val salesForecast: SalesForecastResult,
    val inventoryForecast: InventoryForecastResult,
    val customerAnalytics: CustomerAnalyticsResult,
    val expenseAnalytics: ExpenseAnalyticsResult,
    val healthScore: BusinessHealthScoreResult,
    val is100PercentOnDevice: Boolean = true,
    val cloudDataTransmittedBytes: Long = 0L
)
