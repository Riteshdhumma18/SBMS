package com.example.domain.accounting

import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.Product
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class DashboardDateFilter(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    CUSTOM("Custom Range")
}

data class DateRangeWindow(
    val startMillis: Long,
    val endMillis: Long,
    val label: String
)

data class ChartBarPoint(
    val label: String,
    val valuePaise: Long
)

data class ProfitTrendPoint(
    val label: String,
    val revenuePaise: Long,
    val netProfitPaise: Long
)

data class ExpenseCategorySlice(
    val category: ExpenseCategory,
    val amountPaise: Long,
    val sharePercent: Float
)

data class TopSellingProductStat(
    val productId: String,
    val productName: String,
    val quantityMillis: Long,
    val revenuePaise: Long
)

enum class BusinessAlertType {
    LOW_STOCK,
    OUTSTANDING_PAYMENTS,
    UNUSUAL_EXPENSE,
    DECLINING_SALES,
    EXPIRING_PRODUCTS
}

enum class BusinessAlertSeverity {
    CRITICAL,
    WARNING,
    INFO
}

data class BusinessAlert(
    val id: String,
    val type: BusinessAlertType,
    val severity: BusinessAlertSeverity,
    val title: String,
    val description: String,
    val metricBadge: String,
    val actionLabel: String
)

data class DashboardAnalytics(
    // 1..4 Today
    val todaySalesPaise: Long = 0L,
    val todayPurchasesPaise: Long = 0L,
    val todayExpensesPaise: Long = 0L,
    val todayGrossProfitPaise: Long = 0L,
    // 5..7 Month-to-date
    val mtdRevenuePaise: Long = 0L,
    val mtdPurchasesPaise: Long = 0L,
    val mtdExpensesPaise: Long = 0L,
    val mtdProfitPaise: Long = 0L,
    // 8..10 Receivables, Payables, Inventory Valuation
    val outstandingCustomerPaymentsPaise: Long = 0L,
    val openReceivableInvoicesCount: Int = 0,
    val supplierPayablesPaise: Long = 0L,
    val openPayableBillsCount: Int = 0,
    val inventoryValuationPaise: Long = 0L,
    val activeProductsCount: Int = 0,
    val lowStockCount: Int = 0,
    val expiringSoonCount: Int = 0,
    // Selected Date Range Summary
    val dateWindow: DateRangeWindow = DateRangeWindow(0L, 0L, "Today"),
    val periodSummary: DeterministicBusinessSummary = DeterministicBusinessSummary(),
    // 5 Charts
    val dailySalesSeries: List<ChartBarPoint> = emptyList(),
    val monthlyRevenueSeries: List<ChartBarPoint> = emptyList(),
    val profitTrendSeries: List<ProfitTrendPoint> = emptyList(),
    val expenseBreakdown: List<ExpenseCategorySlice> = emptyList(),
    val topSellingProducts: List<TopSellingProductStat> = emptyList(),
    // Insights
    val alerts: List<BusinessAlert> = emptyList()
)

object DashboardAnalyticsEngine {
    private const val DAY_MS = 86_400_000L

    fun resolveDateWindow(
        filter: DashboardDateFilter,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): DateRangeWindow {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when (filter) {
            DashboardDateFilter.TODAY -> {
                val start = startOfDay(cal.timeInMillis)
                val end = endOfDay(cal.timeInMillis)
                DateRangeWindow(start, end, "Today")
            }
            DashboardDateFilter.YESTERDAY -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                DateRangeWindow(startOfDay(cal.timeInMillis), endOfDay(cal.timeInMillis), "Yesterday")
            }
            DashboardDateFilter.THIS_WEEK -> {
                val end = endOfDay(cal.timeInMillis)
                cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                val start = startOfDay(cal.timeInMillis)
                DateRangeWindow(start, end, "This Week")
            }
            DashboardDateFilter.THIS_MONTH -> {
                val end = endOfDay(cal.timeInMillis)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = startOfDay(cal.timeInMillis)
                DateRangeWindow(start, end, "This Month")
            }
            DashboardDateFilter.CUSTOM -> {
                val rawStart = customStartMillis ?: startOfDay(nowMillis - 6 * DAY_MS)
                val rawEnd = customEndMillis ?: nowMillis
                val start = startOfDay(minOf(rawStart, rawEnd))
                val end = endOfDay(maxOf(rawStart, rawEnd))
                val fmt = SimpleDateFormat("dd MMM", Locale.US)
                DateRangeWindow(start, end, "${fmt.format(Date(start))} – ${fmt.format(Date(end))}")
            }
        }
    }

    fun compute(
        invoices: List<Invoice>,
        expenses: List<Expense>,
        products: List<Product>,
        parties: List<Party>,
        filter: DashboardDateFilter,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): DashboardAnalytics {
        val activeInvoices = invoices.filter {
            it.parsedStatus != InvoiceStatus.CANCELLED &&
                it.parsedStatus != InvoiceStatus.DRAFT &&
                it.parsedType != InvoiceType.PURCHASE_ORDER
        }
        val activeExpenses = expenses.filter { !it.isReversed }
        val todayWindow = resolveDateWindow(DashboardDateFilter.TODAY, nowMillis = nowMillis)
        val mtdWindow = resolveDateWindow(DashboardDateFilter.THIS_MONTH, nowMillis = nowMillis)
        val selectedWindow = resolveDateWindow(filter, customStartMillis, customEndMillis, nowMillis)

        val todayInvoices = activeInvoices.filter { inWindow(it.effectiveDateMillis, todayWindow, nowMillis) }
        val todayExpenses = activeExpenses.filter { inWindow(it.effectiveDateMillis, todayWindow, nowMillis) }
        val todaySummary = FinancialCalculator.computeSummary(todayInvoices, todayExpenses, products, parties)

        val mtdInvoices = activeInvoices.filter { inWindow(it.effectiveDateMillis, mtdWindow, nowMillis) }
        val mtdExpenses = activeExpenses.filter { inWindow(it.effectiveDateMillis, mtdWindow, nowMillis) }
        val mtdSummary = FinancialCalculator.computeSummary(mtdInvoices, mtdExpenses, products, parties)

        val selectedInvoices = activeInvoices.filter { inWindow(it.effectiveDateMillis, selectedWindow, nowMillis) }
        val selectedExpenses = activeExpenses.filter { inWindow(it.effectiveDateMillis, selectedWindow, nowMillis) }
        val periodSummary = FinancialCalculator.computeSummary(selectedInvoices, selectedExpenses, products, parties)

        val overallSummary = FinancialCalculator.computeSummary(activeInvoices, activeExpenses, products, parties)
        val openReceivableInvoicesCount = activeInvoices.count {
            (it.parsedType == InvoiceType.TAX_INVOICE ||
                it.parsedType == InvoiceType.BILL_OF_SUPPLY ||
                it.parsedType == InvoiceType.POS_RECEIPT) && it.outstandingPaise > 0L
        }
        val openPayableBillsCount = activeInvoices.count {
            it.parsedType == InvoiceType.PURCHASE_BILL && it.outstandingPaise > 0L
        }

        val activeProducts = products.filter { it.isVisibleActive }
        val expiringProducts = activeProducts.filter { it.isExpiringSoon(windowDays = 30, nowMillis = nowMillis) }

        val dailySalesSeries = buildDailySalesSeries(activeInvoices, selectedWindow, nowMillis)
        val monthlyRevenueSeries = buildMonthlyRevenueSeries(activeInvoices, nowMillis)
        val profitTrendSeries = buildProfitTrendSeries(activeInvoices, activeExpenses, nowMillis)
        val expenseBreakdown = buildExpenseBreakdown(selectedExpenses)
        val topSellingProducts = buildTopSellingProducts(selectedInvoices)

        val alerts = buildBusinessAlerts(
            activeInvoices = activeInvoices,
            expenses = activeExpenses,
            activeProducts = activeProducts,
            expiringProducts = expiringProducts,
            receivablesPaise = overallSummary.receivablesPaise,
            openReceivablesCount = openReceivableInvoicesCount,
            nowMillis = nowMillis
        )

        return DashboardAnalytics(
            todaySalesPaise = todaySummary.totalSalesPaise,
            todayPurchasesPaise = todaySummary.totalPurchasesPaise,
            todayExpensesPaise = todaySummary.totalExpensesPaise,
            todayGrossProfitPaise = todaySummary.grossProfitPaise,
            mtdRevenuePaise = mtdSummary.totalSalesPaise,
            mtdPurchasesPaise = mtdSummary.totalPurchasesPaise,
            mtdExpensesPaise = mtdSummary.totalExpensesPaise,
            mtdProfitPaise = mtdSummary.netProfitPaise,
            outstandingCustomerPaymentsPaise = overallSummary.receivablesPaise,
            openReceivableInvoicesCount = openReceivableInvoicesCount,
            supplierPayablesPaise = overallSummary.payablesPaise,
            openPayableBillsCount = openPayableBillsCount,
            inventoryValuationPaise = overallSummary.inventoryValuationPaise,
            activeProductsCount = overallSummary.activeProductsCount,
            lowStockCount = overallSummary.lowStockCount,
            expiringSoonCount = expiringProducts.size,
            dateWindow = selectedWindow,
            periodSummary = periodSummary,
            dailySalesSeries = dailySalesSeries,
            monthlyRevenueSeries = monthlyRevenueSeries,
            profitTrendSeries = profitTrendSeries,
            expenseBreakdown = expenseBreakdown,
            topSellingProducts = topSellingProducts,
            alerts = alerts
        )
    }

    private fun buildDailySalesSeries(
        activeInvoices: List<Invoice>,
        selectedWindow: DateRangeWindow,
        nowMillis: Long
    ): List<ChartBarPoint> {
        val dayFmt = SimpleDateFormat("dd MMM", Locale.US)
        val spanDays = (((selectedWindow.endMillis - selectedWindow.startMillis) / DAY_MS) + 1)
            .toInt()
            .coerceIn(7, 10)
        val endAnchor = maxOf(selectedWindow.endMillis, startOfDay(nowMillis))
        val points = mutableListOf<ChartBarPoint>()

        for (offset in (spanDays - 1) downTo 0) {
            val dayCenter = endAnchor - offset * DAY_MS
            val dayWin = DateRangeWindow(startOfDay(dayCenter), endOfDay(dayCenter), "")
            val dayInvoices = activeInvoices.filter { inWindow(it.effectiveDateMillis, dayWin, nowMillis) }
            val netSales = netSalesFor(dayInvoices)
            points.add(ChartBarPoint(label = dayFmt.format(Date(dayWin.startMillis)), valuePaise = netSales))
        }
        return points
    }

    private fun buildMonthlyRevenueSeries(
        activeInvoices: List<Invoice>,
        nowMillis: Long
    ): List<ChartBarPoint> {
        val monthFmt = SimpleDateFormat("MMM", Locale.US)
        val points = mutableListOf<ChartBarPoint>()
        for (monthsBack in 5 downTo 0) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, -monthsBack)
            }
            val start = startOfDay(cal.timeInMillis)
            cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
            val end = endOfDay(cal.timeInMillis)
            val monthInvoices = activeInvoices.filter {
                inWindow(it.effectiveDateMillis, DateRangeWindow(start, end, ""), nowMillis)
            }
            points.add(ChartBarPoint(label = monthFmt.format(Date(start)), valuePaise = netSalesFor(monthInvoices)))
        }
        return points
    }

    private fun buildProfitTrendSeries(
        activeInvoices: List<Invoice>,
        expenses: List<Expense>,
        nowMillis: Long
    ): List<ProfitTrendPoint> {
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        val points = mutableListOf<ProfitTrendPoint>()
        for (offset in 6 downTo 0) {
            val dayMillis = nowMillis - offset * DAY_MS
            val win = DateRangeWindow(startOfDay(dayMillis), endOfDay(dayMillis), "")
            val dayInv = activeInvoices.filter { inWindow(it.effectiveDateMillis, win, nowMillis) }
            val dayExp = expenses.filter { inWindow(it.effectiveDateMillis, win, nowMillis) }
            val daySummary = FinancialCalculator.computeSummary(dayInv, dayExp, emptyList(), emptyList())
            points.add(
                ProfitTrendPoint(
                    label = dayFmt.format(Date(win.startMillis)),
                    revenuePaise = daySummary.totalSalesPaise,
                    netProfitPaise = daySummary.netProfitPaise
                )
            )
        }
        return points
    }

    private fun buildExpenseBreakdown(expenses: List<Expense>): List<ExpenseCategorySlice> {
        val posted = expenses.filter { !it.isReversed }
        val total = posted.sumOf { it.amountPaise }
        if (total <= 0L) return emptyList()
        return posted.groupBy { it.parsedCategory }
            .map { (cat, list) ->
                val sum = list.sumOf { it.amountPaise }
                ExpenseCategorySlice(
                    category = cat,
                    amountPaise = sum,
                    sharePercent = (sum.toFloat() / total.toFloat()) * 100f
                )
            }
            .sortedByDescending { it.amountPaise }
    }

    private fun buildTopSellingProducts(invoices: List<Invoice>): List<TopSellingProductStat> {
        val statsByKey = linkedMapOf<String, TopSellingProductStat>()
        invoices.forEach { inv ->
            val sign = when (inv.parsedType) {
                InvoiceType.TAX_INVOICE,
                InvoiceType.BILL_OF_SUPPLY,
                InvoiceType.POS_RECEIPT -> 1L
                InvoiceType.CREDIT_NOTE -> -1L
                else -> 0L
            }
            if (sign != 0L) {
                inv.lineItems.forEach { item ->
                    val key = item.productId.ifBlank { item.productName.lowercase() }
                    val existing = statsByKey[key]
                    val nextQty = ((existing?.quantityMillis ?: 0L) + sign * item.quantityMillis).coerceAtLeast(0L)
                    val nextRev = ((existing?.revenuePaise ?: 0L) + sign * item.taxablePaise).coerceAtLeast(0L)
                    statsByKey[key] = TopSellingProductStat(
                        productId = item.productId,
                        productName = item.productName.ifBlank { "Product" },
                        quantityMillis = nextQty,
                        revenuePaise = nextRev
                    )
                }
            }
        }
        return statsByKey.values
            .filter { it.revenuePaise > 0L || it.quantityMillis > 0L }
            .sortedByDescending { it.revenuePaise }
            .take(5)
    }

    private fun buildBusinessAlerts(
        activeInvoices: List<Invoice>,
        expenses: List<Expense>,
        activeProducts: List<Product>,
        expiringProducts: List<Product>,
        receivablesPaise: Long,
        openReceivablesCount: Int,
        nowMillis: Long
    ): List<BusinessAlert> {
        val alerts = mutableListOf<BusinessAlert>()

        val lowStockItems = activeProducts.filter { it.lowStock }
        if (lowStockItems.isNotEmpty()) {
            val outOfStock = lowStockItems.count { it.stockQuantityMillis <= 0L }
            val names = lowStockItems.take(2).joinToString(", ") { it.name }
            alerts.add(
                BusinessAlert(
                    id = "alert_low_stock",
                    type = BusinessAlertType.LOW_STOCK,
                    severity = if (outOfStock > 0) BusinessAlertSeverity.CRITICAL else BusinessAlertSeverity.WARNING,
                    title = "${lowStockItems.size} Low Stock SKU${if (lowStockItems.size > 1) "s" else ""}",
                    description = "Reorder needed for $names${if (lowStockItems.size > 2) " & more" else ""}.",
                    metricBadge = if (outOfStock > 0) "$outOfStock OUT OF STOCK" else "REORDER",
                    actionLabel = "Restock"
                )
            )
        }

        if (expiringProducts.isNotEmpty()) {
            val earliestExp = expiringProducts.minOf { it.expiryDateMillis ?: Long.MAX_VALUE }
            val daysLeft = ((earliestExp - nowMillis) / DAY_MS).toInt()
            val names = expiringProducts.take(2).joinToString(", ") { it.name }
            alerts.add(
                BusinessAlert(
                    id = "alert_expiring",
                    type = BusinessAlertType.EXPIRING_PRODUCTS,
                    severity = if (daysLeft <= 7) BusinessAlertSeverity.CRITICAL else BusinessAlertSeverity.WARNING,
                    title = "${expiringProducts.size} Product${if (expiringProducts.size > 1) "s" else ""} Approaching Expiry",
                    description = "$names ${if (daysLeft <= 0) "already expired" else "expires in $daysLeft day${if (daysLeft == 1) "" else "s"}"}.",
                    metricBadge = if (daysLeft <= 0) "EXPIRED" else "${daysLeft}D LEFT",
                    actionLabel = "Inspect"
                )
            )
        }

        if (receivablesPaise > 0L) {
            alerts.add(
                BusinessAlert(
                    id = "alert_receivables",
                    type = BusinessAlertType.OUTSTANDING_PAYMENTS,
                    severity = BusinessAlertSeverity.WARNING,
                    title = "Outstanding Customer Payments",
                    description = "$openReceivablesCount open invoice${if (openReceivablesCount == 1) "" else "s"} awaiting collection.",
                    metricBadge = FinancialCalculator.formatInrCompact(receivablesPaise),
                    actionLabel = "Collect"
                )
            )
        }

        // Unusual expense increase: recent 7 days vs prior 23 days daily baseline
        val recent7Start = startOfDay(nowMillis - 6 * DAY_MS)
        val baselineStart = startOfDay(nowMillis - 29 * DAY_MS)
        val recentExp = expenses.filter { it.effectiveDateMillis in recent7Start..endOfDay(nowMillis) }.sumOf { it.amountPaise }
        val priorExp = expenses.filter { it.effectiveDateMillis in baselineStart until recent7Start }.sumOf { it.amountPaise }
        if (priorExp > 0L && recentExp > 0L) {
            val recentDaily = recentExp / 7.0
            val priorDaily = priorExp / 23.0
            if (recentDaily > priorDaily * 1.35 && (recentExp - (priorDaily * 7).toLong()) > 50_000L) {
                val pctJump = (((recentDaily - priorDaily) / priorDaily) * 100).toInt()
                alerts.add(
                    BusinessAlert(
                        id = "alert_unusual_expense",
                        type = BusinessAlertType.UNUSUAL_EXPENSE,
                        severity = BusinessAlertSeverity.WARNING,
                        title = "Unusual Expense Spike (+$pctJump%)",
                        description = "7-day spend (${FinancialCalculator.formatInrCompact(recentExp)}) is higher than your 30-day average.",
                        metricBadge = "+$pctJump% VS AVG",
                        actionLabel = "Review"
                    )
                )
            }
        }

        // Declining sales: recent 7 days vs prior 7 days
        val recentSalesWin = DateRangeWindow(recent7Start, endOfDay(nowMillis), "")
        val priorSalesWin = DateRangeWindow(startOfDay(nowMillis - 13 * DAY_MS), recent7Start - 1L, "")
        val recentSales = netSalesFor(activeInvoices.filter { inWindow(it.effectiveDateMillis, recentSalesWin, nowMillis) })
        val priorSales = netSalesFor(activeInvoices.filter { inWindow(it.effectiveDateMillis, priorSalesWin, nowMillis) })
        if (priorSales > 0L && recentSales < (priorSales * 0.80)) {
            val pctDrop = (((priorSales - recentSales).toDouble() / priorSales.toDouble()) * 100.0).toInt()
            alerts.add(
                BusinessAlert(
                    id = "alert_declining_sales",
                    type = BusinessAlertType.DECLINING_SALES,
                    severity = BusinessAlertSeverity.CRITICAL,
                    title = "Declining Sales Trend (-$pctDrop%)",
                    description = "Last 7 days sales (${FinancialCalculator.formatInrCompact(recentSales)}) dropped from ${FinancialCalculator.formatInrCompact(priorSales)} prior week.",
                    metricBadge = "-$pctDrop% W/W",
                    actionLabel = "Analyze"
                )
            )
        }

        return alerts
    }

    private fun netSalesFor(invoices: List<Invoice>): Long {
        val gross = invoices.filter {
            it.parsedType == InvoiceType.TAX_INVOICE ||
                it.parsedType == InvoiceType.BILL_OF_SUPPLY ||
                it.parsedType == InvoiceType.POS_RECEIPT
        }.sumOf { it.taxableTotalPaise }
        val returns = invoices.filter { it.parsedType == InvoiceType.CREDIT_NOTE }
            .sumOf { it.taxableTotalPaise }
        return (gross - returns).coerceAtLeast(0L)
    }

    private fun inWindow(tsMillis: Long, window: DateRangeWindow, fallbackNow: Long): Boolean {
        val effective = if (tsMillis > 0L) tsMillis else fallbackNow
        return effective in window.startMillis..window.endMillis
    }

    private fun startOfDay(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun endOfDay(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }
}
