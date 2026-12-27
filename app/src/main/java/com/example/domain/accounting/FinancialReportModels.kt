package com.example.domain.accounting

import com.example.data.model.BranchLocation
import com.example.data.model.ExpenseCategory

enum class AccountingBasis(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    ACCRUAL(
        label = "Accrual Basis",
        shortLabel = "Accrual",
        description = "Recognizes revenue, returns, purchases, and expenses when invoiced or incurred, regardless of when cash changes hands."
    ),
    CASH(
        label = "Cash Basis",
        shortLabel = "Cash",
        description = "Recognizes inflows and outflows strictly when cash/bank/UPI settlements occur (credit invoices count only as payments are received)."
    )
}

enum class FinancialReportType(
    val title: String,
    val shortLabel: String,
    val subtitle: String,
    val supportsBasisToggle: Boolean,
    val group: ReportGroup
) {
    PROFIT_AND_LOSS(
        title = "Profit & Loss Statement",
        shortLabel = "P&L",
        subtitle = "Gross-to-net income statement with COGS, returns, operating & other items",
        supportsBasisToggle = true,
        group = ReportGroup.FINANCIAL
    ),
    DAILY_SALES(
        title = "Daily Sales Report",
        shortLabel = "Daily Sales",
        subtitle = "Day-by-day net revenue, returns, taxes, and invoice volume",
        supportsBasisToggle = true,
        group = ReportGroup.SALES
    ),
    WEEKLY_SALES(
        title = "Weekly Sales Report",
        shortLabel = "Weekly Sales",
        subtitle = "Week-over-week net sales performance and collections",
        supportsBasisToggle = true,
        group = ReportGroup.SALES
    ),
    MONTHLY_SALES(
        title = "Monthly Sales Report",
        shortLabel = "Monthly Sales",
        subtitle = "Month-by-month revenue, credit notes, and GST breakdown",
        supportsBasisToggle = true,
        group = ReportGroup.SALES
    ),
    ANNUAL_SALES(
        title = "Annual Sales Report",
        shortLabel = "Annual Sales",
        subtitle = "Indian Financial Year (Apr–Mar) revenue & growth summary",
        supportsBasisToggle = true,
        group = ReportGroup.SALES
    ),
    PURCHASE(
        title = "Purchase Report",
        shortLabel = "Purchases",
        subtitle = "Supplier bills, purchase returns (debit notes) & eligible ITC",
        supportsBasisToggle = true,
        group = ReportGroup.OPERATIONS
    ),
    EXPENSE(
        title = "Expense Report",
        shortLabel = "Expenses",
        subtitle = "Operating vs other expenses with separated GST input tax credit",
        supportsBasisToggle = true,
        group = ReportGroup.OPERATIONS
    ),
    INVENTORY_VALUATION(
        title = "Inventory Valuation Report",
        shortLabel = "Valuation",
        subtitle = "On-hand stock valued via Weighted Average / FIFO lot costing",
        supportsBasisToggle = false,
        group = ReportGroup.INVENTORY
    ),
    STOCK_MOVEMENT(
        title = "Stock Movement Report",
        shortLabel = "Stock Moves",
        subtitle = "Chronological inward, outward, return & branch transfer audit",
        supportsBasisToggle = false,
        group = ReportGroup.INVENTORY
    ),
    CUSTOMER_OUTSTANDING(
        title = "Customer Outstanding Report",
        shortLabel = "Receivables",
        subtitle = "Open customer balances, due aging & overdue exposure",
        supportsBasisToggle = false,
        group = ReportGroup.PARTIES
    ),
    SUPPLIER_OUTSTANDING(
        title = "Supplier Outstanding Report",
        shortLabel = "Payables",
        subtitle = "Open supplier payables, credit terms & overdue bills",
        supportsBasisToggle = false,
        group = ReportGroup.PARTIES
    ),
    TAX_SUMMARY(
        title = "GST Tax Summary Report",
        shortLabel = "Tax Summary",
        subtitle = "Output CGST/SGST/UTGST/IGST vs purchase & expense ITC",
        supportsBasisToggle = false,
        group = ReportGroup.FINANCIAL
    ),
    CASH_FLOW(
        title = "Cash Flow Report",
        shortLabel = "Cash Flow",
        subtitle = "Actual cash/bank/UPI inflows & outflows across activities",
        supportsBasisToggle = false,
        group = ReportGroup.FINANCIAL
    )
}

enum class ReportGroup(val label: String) {
    FINANCIAL("Financial"),
    SALES("Sales"),
    OPERATIONS("Purchases & OpEx"),
    INVENTORY("Inventory"),
    PARTIES("Outstanding")
}

data class ReportFilterState(
    val dateFilter: DashboardDateFilter = DashboardDateFilter.THIS_MONTH,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val productId: String? = null,
    val category: String? = null,
    val customerId: String? = null,
    val supplierId: String? = null,
    val branchId: String? = null,
    val accountingBasis: AccountingBasis = AccountingBasis.ACCRUAL
) {
    val activeDimensionFilterCount: Int
        get() = listOf(productId, category, customerId, supplierId, branchId).count { !it.isNullOrBlank() }
}

data class ReportFilterOptions(
    val products: List<Pair<String, String>> = emptyList(), // id -> label
    val categories: List<String> = emptyList(),
    val customers: List<Pair<String, String>> = emptyList(),
    val suppliers: List<Pair<String, String>> = emptyList(),
    val branches: List<BranchLocation> = emptyList()
)

data class ReportSummaryMetric(
    val label: String,
    val value: String,
    val tone: MetricTone = MetricTone.NEUTRAL,
    val hint: String = ""
)

enum class MetricTone {
    NEUTRAL,
    PROFIT,
    WARNING,
    LOSS,
    PRIMARY
}

data class ReportChartPoint(
    val label: String,
    val valuePaise: Long,
    val secondaryValuePaise: Long = 0L
)

enum class ReportColumnAlign {
    START,
    END
}

data class ReportColumn(
    val header: String,
    val weight: Float = 1f,
    val align: ReportColumnAlign = ReportColumnAlign.START
)

data class ReportRow(
    val id: String,
    val cells: List<String>,
    val emphasize: Boolean = false,
    val tone: MetricTone = MetricTone.NEUTRAL
)

data class ReportFormulaNote(
    val title: String,
    val formula: String,
    val detail: String
)

data class ProfitAndLossStatement(
    val basis: AccountingBasis,
    val periodLabel: String,
    val grossRevenuePaise: Long = 0L,
    val salesReturnsPaise: Long = 0L,
    val netRevenuePaise: Long = 0L,
    val costOfGoodsSoldPaise: Long = 0L,
    val grossProfitPaise: Long = 0L,
    val operatingExpensesPaise: Long = 0L,
    val operatingProfitPaise: Long = 0L,
    val otherIncomePaise: Long = 0L,
    val otherExpensesPaise: Long = 0L,
    val netProfitPaise: Long = 0L,
    val purchasesInPeriodPaise: Long = 0L,
    val gstExcludedOutputPaise: Long = 0L,
    val gstExcludedItcPaise: Long = 0L,
    val cogsFromMovementsPaise: Long = 0L,
    val cogsFromProductCostPaise: Long = 0L,
    val cogsFallbackPurchasesPaise: Long = 0L,
    val cogsMethodologyNote: String = "",
    val operatingExpenseBreakdown: List<Pair<String, Long>> = emptyList(),
    val otherExpenseBreakdown: List<Pair<String, Long>> = emptyList(),
    val otherIncomeBreakdown: List<Pair<String, Long>> = emptyList()
) {
    val grossMarginPercent: Double
        get() = if (netRevenuePaise > 0L) (grossProfitPaise * 100.0) / netRevenuePaise else 0.0

    val operatingMarginPercent: Double
        get() = if (netRevenuePaise > 0L) (operatingProfitPaise * 100.0) / netRevenuePaise else 0.0

    val netMarginPercent: Double
        get() = if (netRevenuePaise > 0L) (netProfitPaise * 100.0) / netRevenuePaise else 0.0
}

data class GeneratedFinancialReport(
    val reportType: FinancialReportType,
    val title: String,
    val subtitle: String,
    val basis: AccountingBasis,
    val basisLabel: String,
    val dateWindow: DateRangeWindow,
    val filterSummary: String,
    val generatedAtMillis: Long,
    val summaryMetrics: List<ReportSummaryMetric> = emptyList(),
    val chartTitle: String = "",
    val chartSubtitle: String = "",
    val chartPoints: List<ReportChartPoint> = emptyList(),
    val secondaryChartLabel: String = "",
    val columns: List<ReportColumn> = emptyList(),
    val rows: List<ReportRow> = emptyList(),
    val totalsRow: ReportRow? = null,
    val pnlStatement: ProfitAndLossStatement? = null,
    val formulaNotes: List<ReportFormulaNote> = emptyList(),
    val doubleCountGuardNote: String = ""
) {
    companion object {
        val OPERATING_EXPENSE_CATEGORIES: Set<ExpenseCategory> = setOf(
            ExpenseCategory.RENT,
            ExpenseCategory.ELECTRICITY,
            ExpenseCategory.SALARIES,
            ExpenseCategory.TRANSPORTATION,
            ExpenseCategory.MARKETING,
            ExpenseCategory.PACKAGING,
            ExpenseCategory.MAINTENANCE,
            ExpenseCategory.INTERNET,
            ExpenseCategory.INSURANCE,
            ExpenseCategory.UTILITIES,
            ExpenseCategory.LOGISTICS,
            ExpenseCategory.CUSTOM
        )

        val OTHER_EXPENSE_CATEGORIES: Set<ExpenseCategory> = setOf(
            ExpenseCategory.BANK_CHARGES,
            ExpenseCategory.TAXES,
            ExpenseCategory.MISCELLANEOUS,
            ExpenseCategory.OTHER
        )
    }
}
