package com.example.domain.accounting

import com.example.data.model.AccountType
import com.example.data.model.BranchLocation
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalEntry
import com.example.data.model.JournalStatus
import com.example.data.model.Party
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.ReferenceType
import com.example.data.model.StandardChartOfAccounts
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.inventory.InventoryCostingEngine
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class ReportDatePreset(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    THIS_QUARTER("This Quarter"),
    THIS_FY("This FY"),
    ALL_TIME("All Time"),
    CUSTOM("Custom")
}

/**
 * Deterministic financial reporting engine producing all 13 business reports
 * plus a formula-documented 10-line Profit & Loss statement in integer paise.
 *
 * Guarantees:
 * - Zero double-counting across invoices, returns, expenses, payments, and journals.
 * - Strict separation between GST liabilities/credits and income/expenses.
 * - Clear distinction between ACCRUAL basis and CASH basis.
 * - Proper COGS calculation (stock movement unit cost -> product WAC/FIFO -> legacy fallback).
 */
object FinancialReportEngine {
    private const val DAY_MS = 86_400_000L

    fun resolvePresetWindow(
        preset: ReportDatePreset,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        financialYearStartMonth: Int = 4,
        nowMillis: Long = System.currentTimeMillis()
    ): DateRangeWindow {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when (preset) {
            ReportDatePreset.TODAY -> DateRangeWindow(
                startMillis = startOfDay(nowMillis),
                endMillis = endOfDay(nowMillis),
                label = "Today"
            )
            ReportDatePreset.THIS_WEEK -> {
                val end = endOfDay(nowMillis)
                cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                DateRangeWindow(startOfDay(cal.timeInMillis), end, "This Week")
            }
            ReportDatePreset.THIS_MONTH -> {
                val end = endOfDay(nowMillis)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                DateRangeWindow(startOfDay(cal.timeInMillis), end, "This Month")
            }
            ReportDatePreset.THIS_QUARTER -> {
                val end = endOfDay(nowMillis)
                val qStartMonth = (cal.get(Calendar.MONTH) / 3) * 3
                cal.set(Calendar.MONTH, qStartMonth)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                DateRangeWindow(startOfDay(cal.timeInMillis), end, "This Quarter")
            }
            ReportDatePreset.THIS_FY -> {
                val fyZeroMonth = (financialYearStartMonth.coerceIn(1, 12)) - 1
                val curMonth = cal.get(Calendar.MONTH)
                val fyStartYear = if (curMonth >= fyZeroMonth) cal.get(Calendar.YEAR) else cal.get(Calendar.YEAR) - 1
                cal.set(fyStartYear, fyZeroMonth, 1)
                val start = startOfDay(cal.timeInMillis)
                val label = "FY $fyStartYear–${((fyStartYear + 1) % 100).toString().padStart(2, '0')}"
                DateRangeWindow(start, endOfDay(nowMillis), label)
            }
            ReportDatePreset.ALL_TIME -> DateRangeWindow(
                startMillis = 0L,
                endMillis = endOfDay(nowMillis),
                label = "All Time"
            )
            ReportDatePreset.CUSTOM -> {
                val rawStart = customStartMillis ?: startOfDay(nowMillis - 29L * DAY_MS)
                val rawEnd = customEndMillis ?: nowMillis
                val start = startOfDay(minOf(rawStart, rawEnd))
                val end = endOfDay(maxOf(rawStart, rawEnd))
                val fmt = SimpleDateFormat("dd MMM yy", Locale.US)
                DateRangeWindow(start, end, "${fmt.format(Date(start))} – ${fmt.format(Date(end))}")
            }
        }
    }

    fun buildFilterOptions(snapshot: WorkspaceSnapshot): ReportFilterOptions {
        val productOpts = snapshot.products
            .filter { !it.archived }
            .sortedBy { it.name.lowercase(Locale.US) }
            .map { it.id to it.name }

        val categories = snapshot.products
            .map { it.category.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

        val customerOpts = snapshot.parties
            .filter { !it.archived && it.isCustomerAccount }
            .sortedBy { it.name.lowercase(Locale.US) }
            .map { it.id to it.name }

        val supplierOpts = snapshot.parties
            .filter { !it.archived && it.isSupplierAccount }
            .sortedBy { it.name.lowercase(Locale.US) }
            .map { it.id to it.name }

        val branches = snapshot.branches.ifEmpty {
            listOf(BranchLocation(id = BranchLocation.DEFAULT_MAIN_BRANCH_ID, name = BranchLocation.DEFAULT_MAIN_BRANCH_NAME))
        }

        return ReportFilterOptions(
            products = productOpts,
            categories = categories,
            customers = customerOpts,
            suppliers = supplierOpts,
            branches = branches
        )
    }

    fun generateReport(
        reportType: FinancialReportType,
        snapshot: WorkspaceSnapshot,
        filters: ReportFilterState,
        dateWindow: DateRangeWindow,
        financialYearStartMonth: Int = 4,
        nowMillis: Long = System.currentTimeMillis()
    ): GeneratedFinancialReport {
        val basis = if (reportType.supportsBasisToggle) filters.accountingBasis else AccountingBasis.ACCRUAL
        val ctx = FilterContext(snapshot, filters, dateWindow, financialYearStartMonth, nowMillis)
        val filterSummary = ctx.buildFilterSummary()

        return when (reportType) {
            FinancialReportType.PROFIT_AND_LOSS -> buildProfitAndLossReport(ctx, basis, filterSummary)
            FinancialReportType.DAILY_SALES -> buildSalesBucketReport(ctx, reportType, basis, filterSummary, SalesGranularity.DAILY)
            FinancialReportType.WEEKLY_SALES -> buildSalesBucketReport(ctx, reportType, basis, filterSummary, SalesGranularity.WEEKLY)
            FinancialReportType.MONTHLY_SALES -> buildSalesBucketReport(ctx, reportType, basis, filterSummary, SalesGranularity.MONTHLY)
            FinancialReportType.ANNUAL_SALES -> buildSalesBucketReport(ctx, reportType, basis, filterSummary, SalesGranularity.ANNUAL)
            FinancialReportType.PURCHASE -> buildPurchaseReport(ctx, basis, filterSummary)
            FinancialReportType.EXPENSE -> buildExpenseReport(ctx, basis, filterSummary)
            FinancialReportType.INVENTORY_VALUATION -> buildInventoryValuationReport(ctx, filterSummary)
            FinancialReportType.STOCK_MOVEMENT -> buildStockMovementReport(ctx, filterSummary)
            FinancialReportType.CUSTOMER_OUTSTANDING -> buildOutstandingReport(ctx, isCustomer = true, filterSummary)
            FinancialReportType.SUPPLIER_OUTSTANDING -> buildOutstandingReport(ctx, isCustomer = false, filterSummary)
            FinancialReportType.TAX_SUMMARY -> buildTaxSummaryReport(ctx, filterSummary)
            FinancialReportType.CASH_FLOW -> buildCashFlowReport(ctx, filterSummary)
        }
    }

    fun computeProfitAndLoss(
        snapshot: WorkspaceSnapshot,
        filters: ReportFilterState,
        dateWindow: DateRangeWindow,
        basis: AccountingBasis = filters.accountingBasis
    ): ProfitAndLossStatement {
        val ctx = FilterContext(snapshot, filters, dateWindow, 4, System.currentTimeMillis())
        return ctx.calculatePnl(basis)
    }

    private enum class SalesGranularity { DAILY, WEEKLY, MONTHLY, ANNUAL }

    private data class ProjectedInvoice(
        val invoice: Invoice,
        val taxablePaise: Long,
        val cgstPaise: Long,
        val sgstPaise: Long,
        val utgstPaise: Long,
        val igstPaise: Long,
        val cessPaise: Long,
        val quantityMillis: Long,
        val matchingLineProductIds: Set<String>
    ) {
        val totalGstPaise: Long get() = cgstPaise + sgstPaise + utgstPaise + igstPaise + cessPaise
        val grandTotalPaise: Long get() = taxablePaise + totalGstPaise
    }

    private class FilterContext(
        val snapshot: WorkspaceSnapshot,
        val filters: ReportFilterState,
        val dateWindow: DateRangeWindow,
        val fyStartMonth: Int,
        val nowMillis: Long
    ) {
        val productMap: Map<String, Product> = snapshot.products.associateBy { it.id }
        val partyMap: Map<String, Party> = snapshot.parties.associateBy { it.id }
        val branchMap: Map<String, BranchLocation> = snapshot.branches.associateBy { it.id }
        val paymentsByInvoiceId: Map<String, List<PaymentTransaction>> = snapshot.paymentTransactions.groupBy { it.invoiceId }

        val branchInvoiceIds: Set<String>? = filters.branchId?.takeIf { it.isNotBlank() }?.let { bid ->
            snapshot.stockMovements
                .filter { it.branchId == bid && it.referenceId.isNotBlank() }
                .map { it.referenceId }
                .toSet()
        }

        val hasLineLevelFilter: Boolean = !filters.productId.isNullOrBlank() || !filters.category.isNullOrBlank()

        fun inWindow(millis: Long): Boolean {
            if (millis <= 0L) return dateWindow.startMillis == 0L
            return millis in dateWindow.startMillis..dateWindow.endMillis
        }

        fun finalizedInvoices(includeAllDates: Boolean = false): List<Invoice> =
            snapshot.invoices.filter { inv ->
                inv.parsedStatus != InvoiceStatus.DRAFT &&
                    inv.parsedStatus != InvoiceStatus.CANCELLED &&
                    inv.parsedType != InvoiceType.PURCHASE_ORDER &&
                    (includeAllDates || inWindow(inv.effectiveDateMillis))
            }

        fun projectInvoice(inv: Invoice): ProjectedInvoice? {
            val reqBranch = filters.branchId?.takeIf { it.isNotBlank() }
            if (reqBranch != null) {
                val explicitBranch = inv.branchId?.takeIf { it.isNotBlank() }
                if (explicitBranch != null) {
                    if (explicitBranch != reqBranch) return null
                } else if (branchInvoiceIds != null && inv.id.isNotBlank() && inv.id !in branchInvoiceIds) {
                    return null
                } else if (inv.id.isBlank() || branchInvoiceIds == null) {
                    if (reqBranch != BranchLocation.DEFAULT_MAIN_BRANCH_ID) return null
                }
            }
            if (!hasLineLevelFilter) {
                return ProjectedInvoice(
                    invoice = inv,
                    taxablePaise = inv.taxableTotalPaise.coerceAtLeast(0L),
                    cgstPaise = inv.cgstTotalPaise.coerceAtLeast(0L),
                    sgstPaise = inv.sgstTotalPaise.coerceAtLeast(0L),
                    utgstPaise = inv.utgstTotalPaise.coerceAtLeast(0L),
                    igstPaise = inv.igstTotalPaise.coerceAtLeast(0L),
                    cessPaise = inv.cessTotalPaise.coerceAtLeast(0L),
                    quantityMillis = inv.lineItems.sumOf { it.quantityMillis },
                    matchingLineProductIds = inv.lineItems.map { it.productId }.toSet()
                )
            }
            if (inv.lineItems.isEmpty()) return null
            val matchingLines = inv.lineItems.filter { line ->
                val matchesProd = filters.productId.isNullOrBlank() || line.productId == filters.productId
                val matchesCat = filters.category.isNullOrBlank() ||
                    productMap[line.productId]?.category?.equals(filters.category, ignoreCase = true) == true
                matchesProd && matchesCat
            }
            if (matchingLines.isEmpty()) return null
            return ProjectedInvoice(
                invoice = inv,
                taxablePaise = matchingLines.sumOf { it.taxablePaise.coerceAtLeast(0L) },
                cgstPaise = matchingLines.sumOf { it.cgstPaise.coerceAtLeast(0L) },
                sgstPaise = matchingLines.sumOf { it.sgstPaise.coerceAtLeast(0L) },
                utgstPaise = matchingLines.sumOf { it.utgstPaise.coerceAtLeast(0L) },
                igstPaise = matchingLines.sumOf { it.igstPaise.coerceAtLeast(0L) },
                cessPaise = matchingLines.sumOf { it.cessPaise.coerceAtLeast(0L) },
                quantityMillis = matchingLines.sumOf { it.quantityMillis.coerceAtLeast(0L) },
                matchingLineProductIds = matchingLines.map { it.productId }.toSet()
            )
        }

        fun salesInvoices(includeAllDates: Boolean = false): List<ProjectedInvoice> =
            finalizedInvoices(includeAllDates)
                .filter { inv ->
                    inv.parsedType in SALES_TYPES &&
                        (filters.customerId.isNullOrBlank() || inv.partyId == filters.customerId)
                }
                .mapNotNull { projectInvoice(it) }

        fun creditNotes(includeAllDates: Boolean = false): List<ProjectedInvoice> =
            finalizedInvoices(includeAllDates)
                .filter { inv ->
                    inv.parsedType == InvoiceType.CREDIT_NOTE &&
                        (filters.customerId.isNullOrBlank() || inv.partyId == filters.customerId)
                }
                .mapNotNull { projectInvoice(it) }

        fun purchaseBills(includeAllDates: Boolean = false): List<ProjectedInvoice> =
            finalizedInvoices(includeAllDates)
                .filter { inv ->
                    inv.parsedType == InvoiceType.PURCHASE_BILL &&
                        (filters.supplierId.isNullOrBlank() || inv.partyId == filters.supplierId)
                }
                .mapNotNull { projectInvoice(it) }

        fun debitNotes(includeAllDates: Boolean = false): List<ProjectedInvoice> =
            finalizedInvoices(includeAllDates)
                .filter { inv ->
                    inv.parsedType == InvoiceType.DEBIT_NOTE &&
                        (filters.supplierId.isNullOrBlank() || inv.partyId == filters.supplierId)
                }
                .mapNotNull { projectInvoice(it) }

        fun activeExpensesInWindow(): List<Expense> =
            snapshot.expenses.filter { exp ->
                !exp.isReversed && inWindow(exp.effectiveDateMillis)
            }

        /**
         * For CASH basis, returns the taxable share of actual cash settlements inside [dateWindow]
         * for a given invoice type set without double-counting invoices that have explicit PaymentTransaction rows.
         */
        fun cashSettlementsForTypes(
            types: Set<InvoiceType>,
            partyFilterId: String?,
            directionFilter: PaymentDirection
        ): List<Triple<Long, Long, ProjectedInvoice>> {
            // Triple(dateMillis, taxableSettledPaise, projectedInvoice)
            val result = mutableListOf<Triple<Long, Long, ProjectedInvoice>>()
            val allMatching = finalizedInvoices(includeAllDates = true).filter { inv ->
                inv.parsedType in types && (partyFilterId.isNullOrBlank() || inv.partyId == partyFilterId)
            }
            allMatching.forEach { inv ->
                val proj = projectInvoice(inv) ?: return@forEach
                val invGrand = inv.grandTotalPaise.coerceAtLeast(1L)
                val lineShareRatio = if (!hasLineLevelFilter) 1.0 else (proj.grandTotalPaise.toDouble() / invGrand.toDouble()).coerceIn(0.0, 1.0)
                val taxShareRatio = if (proj.grandTotalPaise > 0L) proj.taxablePaise.toDouble() / proj.grandTotalPaise.toDouble() else 1.0

                val ledgerRows = paymentsByInvoiceId[inv.id].orEmpty()
                if (ledgerRows.isNotEmpty()) {
                    ledgerRows
                        .filter {
                            it.parsedDirection == directionFilter &&
                                it.parsedPaymentMode != PaymentMode.CREDIT &&
                                inWindow(it.effectiveDateMillis)
                        }
                        .forEach { pay ->
                            val scaledTaxable = roundMultiply(pay.amountPaise, lineShareRatio * taxShareRatio)
                            result.add(Triple(pay.effectiveDateMillis, scaledTaxable, proj))
                        }
                } else {
                    // Fallback strictly for legacy invoices with zero PaymentTransaction rows
                    if (inv.parsedPaymentMethod != PaymentMode.CREDIT &&
                        inv.paidAmountPaise > 0L &&
                        inWindow(inv.effectiveDateMillis)
                    ) {
                        val cappedPaid = inv.paidAmountPaise.coerceAtMost(inv.grandTotalPaise)
                        val scaledTaxable = roundMultiply(cappedPaid, lineShareRatio * taxShareRatio)
                        result.add(Triple(inv.effectiveDateMillis, scaledTaxable, proj))
                    }
                }
            }
            return result
        }

        fun cashGrandCollectedForInvoice(inv: Invoice): Long {
            val ledgerRows = paymentsByInvoiceId[inv.id].orEmpty()
            return if (ledgerRows.isNotEmpty()) {
                ledgerRows
                    .filter { it.parsedPaymentMode != PaymentMode.CREDIT && inWindow(it.effectiveDateMillis) }
                    .sumOf { it.amountPaise }
            } else if (inv.parsedPaymentMethod != PaymentMode.CREDIT && inWindow(inv.effectiveDateMillis)) {
                inv.paidAmountPaise.coerceAtMost(inv.grandTotalPaise)
            } else 0L
        }

        fun calculatePnl(basis: AccountingBasis): ProfitAndLossStatement {
            val sales = salesInvoices()
            val returns = creditNotes()
            val purchases = purchaseBills()
            val purReturns = debitNotes()
            val netPurchasesInPeriod = (purchases.sumOf { it.taxablePaise } - purReturns.sumOf { it.taxablePaise }).coerceAtLeast(0L)

            val grossRevenue: Long
            val salesReturns: Long
            val gstExcludedOutput: Long
            val cogsMovements: Long
            val cogsProductCost: Long
            val cogsFallback: Long

            val saleMovementsByRef = snapshot.stockMovements
                .filter { it.movementType == StockMovementType.SALE.name && it.referenceId.isNotBlank() }
                .groupBy { it.referenceId }
            val returnMovementsByRef = snapshot.stockMovements
                .filter { it.movementType == StockMovementType.SALES_RETURN.name && it.referenceId.isNotBlank() }
                .groupBy { it.referenceId }

            if (basis == AccountingBasis.ACCRUAL) {
                grossRevenue = sales.sumOf { it.taxablePaise }
                salesReturns = returns.sumOf { it.taxablePaise }
                gstExcludedOutput = (sales.sumOf { it.totalGstPaise } - returns.sumOf { it.totalGstPaise }).coerceAtLeast(0L)

                var mvTotal = 0L
                var prodTotal = 0L
                var uncostedSalesTaxable = 0L
                sales.forEach { proj ->
                    val invId = proj.invoice.id
                    val mvs = saleMovementsByRef[invId].orEmpty().filter { mv ->
                        val okProd = filters.productId.isNullOrBlank() || mv.productId == filters.productId
                        val okCat = filters.category.isNullOrBlank() || productMap[mv.productId]?.category?.equals(filters.category, true) == true
                        val okBranch = filters.branchId.isNullOrBlank() || mv.branchId == filters.branchId
                        okProd && okCat && okBranch
                    }
                    if (mvs.isNotEmpty()) {
                        mvTotal += mvs.sumOf { mv ->
                            val cost = if (mv.unitCostPaise > 0L) mv.unitCostPaise else mv.weightedAvgCostAfterPaise
                            qtyTimesUnitPaise(abs(mv.quantityDeltaMillis), cost)
                        }
                    } else if (proj.invoice.lineItems.isNotEmpty()) {
                        prodTotal += computeLineItemsCogs(proj.invoice, filters, productMap)
                    } else {
                        uncostedSalesTaxable += proj.taxablePaise
                    }
                }
                // Deduct COGS of returned goods (never double-count COGS on returns!)
                returns.forEach { proj ->
                    val invId = proj.invoice.id
                    val mvs = returnMovementsByRef[invId].orEmpty().filter { mv ->
                        val okProd = filters.productId.isNullOrBlank() || mv.productId == filters.productId
                        val okCat = filters.category.isNullOrBlank() || productMap[mv.productId]?.category?.equals(filters.category, true) == true
                        val okBranch = filters.branchId.isNullOrBlank() || mv.branchId == filters.branchId
                        okProd && okCat && okBranch
                    }
                    if (mvs.isNotEmpty()) {
                        mvTotal = (mvTotal - mvs.sumOf { mv ->
                            val cost = if (mv.unitCostPaise > 0L) mv.unitCostPaise else mv.weightedAvgCostAfterPaise
                            qtyTimesUnitPaise(abs(mv.quantityDeltaMillis), cost)
                        }).coerceAtLeast(0L)
                    } else if (proj.invoice.lineItems.isNotEmpty()) {
                        prodTotal = (prodTotal - computeLineItemsCogs(proj.invoice, filters, productMap)).coerceAtLeast(0L)
                    }
                }

                // Fallback strictly when NO itemized/movement COGS exists for un-itemized legacy invoices
                cogsFallback = if (uncostedSalesTaxable > 0L && mvTotal == 0L && prodTotal == 0L) {
                    netPurchasesInPeriod
                } else 0L
                cogsMovements = mvTotal.coerceAtLeast(0L)
                cogsProductCost = prodTotal.coerceAtLeast(0L)
            } else {
                // CASH basis: recognize revenue strictly when cash/bank/UPI settlements arrive
                val cashSales = cashSettlementsForTypes(SALES_TYPES, filters.customerId, PaymentDirection.INFLOW)
                val cashReturns = cashSettlementsForTypes(setOf(InvoiceType.CREDIT_NOTE), filters.customerId, PaymentDirection.OUTFLOW)
                grossRevenue = cashSales.sumOf { it.second }
                salesReturns = cashReturns.sumOf { it.second }

                // Output GST excluded corresponding to collected invoices
                gstExcludedOutput = cashSales.sumOf { (_, taxablePart, proj) ->
                    val ratio = if (proj.taxablePaise > 0L) taxablePart.toDouble() / proj.taxablePaise.toDouble() else 0.0
                    roundMultiply(proj.totalGstPaise, ratio.coerceIn(0.0, 1.0))
                }

                var mvTotal = 0L
                var prodTotal = 0L
                val paidSalesByInv = cashSales.groupBy { it.third.invoice.id }
                paidSalesByInv.forEach { (invId, entries) ->
                    val proj = entries.first().third
                    val collectedTaxable = entries.sumOf { it.second }
                    val ratio = if (proj.taxablePaise > 0L) (collectedTaxable.toDouble() / proj.taxablePaise.toDouble()).coerceIn(0.0, 1.0) else 0.0
                    val mvs = saleMovementsByRef[invId].orEmpty()
                    val fullInvCogs = if (mvs.isNotEmpty()) {
                        mvs.sumOf { mv ->
                            val cost = if (mv.unitCostPaise > 0L) mv.unitCostPaise else mv.weightedAvgCostAfterPaise
                            qtyTimesUnitPaise(abs(mv.quantityDeltaMillis), cost)
                        }
                    } else if (proj.invoice.lineItems.isNotEmpty()) {
                        computeLineItemsCogs(proj.invoice, filters, productMap)
                    } else 0L
                    if (mvs.isNotEmpty()) mvTotal += roundMultiply(fullInvCogs, ratio)
                    else prodTotal += roundMultiply(fullInvCogs, ratio)
                }

                cogsMovements = mvTotal.coerceAtLeast(0L)
                cogsProductCost = prodTotal.coerceAtLeast(0L)
                cogsFallback = if (cogsMovements == 0L && cogsProductCost == 0L && grossRevenue > 0L) {
                    val cashOutPurchases = cashSettlementsForTypes(setOf(InvoiceType.PURCHASE_BILL), filters.supplierId, PaymentDirection.OUTFLOW)
                    cashOutPurchases.sumOf { it.second }
                } else 0L
            }

            val totalCogs = cogsMovements + cogsProductCost + cogsFallback
            val netRevenue = grossRevenue - salesReturns
            val grossProfit = netRevenue - totalCogs

            // Expenses: Net of GST ITC (13xx never enters P&L!)
            val expenses = activeExpensesInWindow()
            val opExpEntries = mutableMapOf<String, Long>()
            val otherExpEntries = mutableMapOf<String, Long>()
            var opExpTotal = 0L
            var otherExpTotal = 0L
            var expenseItc = 0L

            expenses.forEach { exp ->
                val effectiveFactor = if (basis == AccountingBasis.CASH && exp.parsedPaymentMode == PaymentMode.CREDIT) 0.0 else 1.0
                if (effectiveFactor <= 0.0) return@forEach
                val netAmt = exp.amountPaise.coerceAtLeast(0L)
                expenseItc += exp.gstInputCreditPaise.coerceAtLeast(0L)
                val label = exp.displayCategoryLabel
                if (exp.parsedCategory in GeneratedFinancialReport.OTHER_EXPENSE_CATEGORIES) {
                    otherExpTotal += netAmt
                    otherExpEntries[label] = (otherExpEntries[label] ?: 0L) + netAmt
                } else {
                    opExpTotal += netAmt
                    opExpEntries[label] = (opExpEntries[label] ?: 0L) + netAmt
                }
            }

            // Manual Journal Entries ONLY (strictly exclude INVOICE, PURCHASE, EXPENSE refs to prevent double-counting!)
            val otherIncomeEntries = mutableMapOf<String, Long>()
            var otherIncomeTotal = 0L
            snapshot.journalEntries
                .filter {
                    it.parsedReferenceType !in setOf(ReferenceType.INVOICE, ReferenceType.PURCHASE, ReferenceType.EXPENSE) &&
                        inWindow(it.effectiveDateMillis)
                }
                .forEach { jv ->
                    jv.lines.forEach { line ->
                        when {
                            line.parsedAccountType == AccountType.INCOME &&
                                line.accountCode != StandardChartOfAccounts.SALES.code &&
                                line.accountCode != StandardChartOfAccounts.SALES_RETURNS.code -> {
                                val net = line.creditPaise - line.debitPaise
                                if (net != 0L) {
                                    otherIncomeTotal += net
                                    otherIncomeEntries[line.accountName] = (otherIncomeEntries[line.accountName] ?: 0L) + net
                                }
                            }
                            line.parsedAccountType == AccountType.EXPENSE &&
                                line.accountCode != StandardChartOfAccounts.PURCHASES.code -> {
                                val net = line.debitPaise - line.creditPaise
                                if (net != 0L) {
                                    if (line.accountCode in setOf("5190", "5220", "5900")) {
                                        otherExpTotal += net
                                        otherExpEntries[line.accountName] = (otherExpEntries[line.accountName] ?: 0L) + net
                                    } else {
                                        opExpTotal += net
                                        opExpEntries[line.accountName] = (opExpEntries[line.accountName] ?: 0L) + net
                                    }
                                }
                            }
                        }
                    }
                }

            val purchaseItc = (purchases.sumOf { it.invoice.totalItcPaise } - purReturns.sumOf { it.invoice.totalItcPaise }).coerceAtLeast(0L)
            val operatingProfit = grossProfit - opExpTotal
            val netProfit = operatingProfit + otherIncomeTotal - otherExpTotal

            val cogsMethodNote = buildString {
                val parts = mutableListOf<String>()
                if (cogsMovements > 0L) parts.add("Stock-out WAC/FIFO cost (${FinancialCalculator.formatInrPaise(cogsMovements)})")
                if (cogsProductCost > 0L) parts.add("Product unit cost (${FinancialCalculator.formatInrPaise(cogsProductCost)})")
                if (cogsFallback > 0L) parts.add("Legacy un-itemized purchases (${FinancialCalculator.formatInrPaise(cogsFallback)})")
                append(if (parts.isEmpty()) "No COGS postings in period" else parts.joinToString(" + "))
            }

            return ProfitAndLossStatement(
                basis = basis,
                periodLabel = dateWindow.label,
                grossRevenuePaise = grossRevenue,
                salesReturnsPaise = salesReturns,
                netRevenuePaise = netRevenue,
                costOfGoodsSoldPaise = totalCogs,
                grossProfitPaise = grossProfit,
                operatingExpensesPaise = opExpTotal,
                operatingProfitPaise = operatingProfit,
                otherIncomePaise = otherIncomeTotal.coerceAtLeast(0L),
                otherExpensesPaise = otherExpTotal.coerceAtLeast(0L),
                netProfitPaise = netProfit,
                purchasesInPeriodPaise = netPurchasesInPeriod,
                gstExcludedOutputPaise = gstExcludedOutput,
                gstExcludedItcPaise = purchaseItc + expenseItc,
                cogsFromMovementsPaise = cogsMovements,
                cogsFromProductCostPaise = cogsProductCost,
                cogsFallbackPurchasesPaise = cogsFallback,
                cogsMethodologyNote = cogsMethodNote,
                operatingExpenseBreakdown = opExpEntries.entries.sortedByDescending { it.value }.map { it.key to it.value },
                otherExpenseBreakdown = otherExpEntries.entries.sortedByDescending { it.value }.map { it.key to it.value },
                otherIncomeBreakdown = otherIncomeEntries.entries.sortedByDescending { it.value }.map { it.key to it.value }
            )
        }

        fun buildFilterSummary(): String {
            val parts = mutableListOf("Period: ${dateWindow.label}")
            filters.productId?.let { id -> productMap[id]?.name?.let { parts.add("Product: $it") } }
            filters.category?.let { parts.add("Category: $it") }
            filters.customerId?.let { id -> partyMap[id]?.name?.let { parts.add("Customer: $it") } }
            filters.supplierId?.let { id -> partyMap[id]?.name?.let { parts.add("Supplier: $it") } }
            filters.branchId?.let { id -> branchMap[id]?.name?.let { parts.add("Branch: $it") } }
            return parts.joinToString(" • ")
        }
    }

    // ──────────────────────── 1. Profit & Loss Report ────────────────────────

    private fun buildProfitAndLossReport(
        ctx: FilterContext,
        basis: AccountingBasis,
        filterSummary: String
    ): GeneratedFinancialReport {
        val pnl = ctx.calculatePnl(basis)
        val rows = listOf(
            ReportRow("gross_rev", listOf("Gross Revenue (excl. GST)", FinancialCalculator.formatInrPaise(pnl.grossRevenuePaise), "100.0%"), tone = MetricTone.PRIMARY),
            ReportRow("sales_ret", listOf("Less: Sales Returns / Credit Notes", "(${FinancialCalculator.formatInrPaise(pnl.salesReturnsPaise)})", pctStr(pnl.salesReturnsPaise, pnl.grossRevenuePaise)), tone = MetricTone.WARNING),
            ReportRow("net_rev", listOf("Net Revenue", FinancialCalculator.formatInrPaise(pnl.netRevenuePaise), "100.0%"), emphasize = true, tone = MetricTone.PRIMARY),
            ReportRow("cogs", listOf("Less: Cost of Goods Sold (COGS)", "(${FinancialCalculator.formatInrPaise(pnl.costOfGoodsSoldPaise)})", pctStr(pnl.costOfGoodsSoldPaise, pnl.netRevenuePaise))),
            ReportRow("gross_prof", listOf("Gross Profit", FinancialCalculator.formatInrPaise(pnl.grossProfitPaise), formatPct(pnl.grossMarginPercent)), emphasize = true, tone = if (pnl.grossProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS),
            ReportRow("opex", listOf("Less: Operating Expenses (excl. ITC)", "(${FinancialCalculator.formatInrPaise(pnl.operatingExpensesPaise)})", pctStr(pnl.operatingExpensesPaise, pnl.netRevenuePaise)), tone = MetricTone.WARNING),
            ReportRow("op_prof", listOf("Operating Profit (EBIT)", FinancialCalculator.formatInrPaise(pnl.operatingProfitPaise), formatPct(pnl.operatingMarginPercent)), emphasize = true, tone = if (pnl.operatingProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS),
            ReportRow("other_inc", listOf("Add: Other Income", FinancialCalculator.formatInrPaise(pnl.otherIncomePaise), pctStr(pnl.otherIncomePaise, pnl.netRevenuePaise)), tone = MetricTone.PROFIT),
            ReportRow("other_exp", listOf("Less: Other Expenses (Bank/Fees/Misc)", "(${FinancialCalculator.formatInrPaise(pnl.otherExpensesPaise)})", pctStr(pnl.otherExpensesPaise, pnl.netRevenuePaise)), tone = MetricTone.WARNING),
            ReportRow("net_prof", listOf("Net Profit / (Loss)", FinancialCalculator.formatInrPaise(pnl.netProfitPaise), formatPct(pnl.netMarginPercent)), emphasize = true, tone = if (pnl.netProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS)
        )

        return GeneratedFinancialReport(
            reportType = FinancialReportType.PROFIT_AND_LOSS,
            title = "Profit & Loss Statement",
            subtitle = "${basis.label} • ${ctx.dateWindow.label}",
            basis = basis,
            basisLabel = basis.label,
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Net Revenue", FinancialCalculator.formatInrCompact(pnl.netRevenuePaise), MetricTone.PRIMARY),
                ReportSummaryMetric("Gross Profit", FinancialCalculator.formatInrCompact(pnl.grossProfitPaise), if (pnl.grossProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS, formatPct(pnl.grossMarginPercent)),
                ReportSummaryMetric("Operating Profit", FinancialCalculator.formatInrCompact(pnl.operatingProfitPaise), if (pnl.operatingProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS, formatPct(pnl.operatingMarginPercent)),
                ReportSummaryMetric("Net Profit", FinancialCalculator.formatInrCompact(pnl.netProfitPaise), if (pnl.netProfitPaise >= 0L) MetricTone.PROFIT else MetricTone.LOSS, formatPct(pnl.netMarginPercent))
            ),
            chartTitle = "Profit Bridge (Waterfall)",
            chartSubtitle = "Gross Revenue through Net Profit (${basis.shortLabel})",
            chartPoints = listOf(
                ReportChartPoint("Gross", pnl.grossRevenuePaise),
                ReportChartPoint("Returns", -pnl.salesReturnsPaise),
                ReportChartPoint("Net Rev", pnl.netRevenuePaise),
                ReportChartPoint("COGS", -pnl.costOfGoodsSoldPaise),
                ReportChartPoint("Gross P", pnl.grossProfitPaise),
                ReportChartPoint("OpEx", -pnl.operatingExpensesPaise),
                ReportChartPoint("Net P", pnl.netProfitPaise)
            ),
            columns = listOf(
                ReportColumn("Line Item", 2.2f, ReportColumnAlign.START),
                ReportColumn("Amount", 1.2f, ReportColumnAlign.END),
                ReportColumn("% Rev", 0.7f, ReportColumnAlign.END)
            ),
            rows = rows,
            pnlStatement = pnl,
            formulaNotes = listOf(
                ReportFormulaNote("Net Revenue", "Gross Revenue − Sales Returns", "Excludes GST output liability (${FinancialCalculator.formatInrPaise(pnl.gstExcludedOutputPaise)})."),
                ReportFormulaNote("Cost of Goods Sold", "Historical Stock-Out Cost − Return Restorations", pnl.cogsMethodologyNote),
                ReportFormulaNote("Gross Profit", "Net Revenue − COGS", "Inventory purchases (${FinancialCalculator.formatInrPaise(pnl.purchasesInPeriodPaise)}) are shown separately to avoid overstating COGS."),
                ReportFormulaNote("Operating Profit", "Gross Profit − Operating Expenses", "Excludes claimable GST Input Tax Credit (${FinancialCalculator.formatInrPaise(pnl.gstExcludedItcPaise)})."),
                ReportFormulaNote("Net Profit", "Operating Profit + Other Income − Other Expenses", "Includes Bank Charges, Statutory Fees, Misc, and unlinked manual income/expense journal entries.")
            ),
            doubleCountGuardNote = "${basis.description} Draft/Cancelled vouchers, Purchase Orders, Reversed expenses, and reversed/auto-linked journals are excluded so sales, returns, expenses, and payments are never double-counted."
        )
    }

    // ──────────────────────── 2–5. Sales Reports (Daily/Weekly/Monthly/Annual) ────────────────────────

    private fun buildSalesBucketReport(
        ctx: FilterContext,
        reportType: FinancialReportType,
        basis: AccountingBasis,
        filterSummary: String,
        granularity: SalesGranularity
    ): GeneratedFinancialReport {
        val dayFmt = SimpleDateFormat("dd MMM", Locale.US)
        val monthFmt = SimpleDateFormat("MMM yy", Locale.US)

        fun bucketKeyAndLabel(millis: Long): Pair<String, String> {
            val cal = Calendar.getInstance().apply { timeInMillis = millis }
            return when (granularity) {
                SalesGranularity.DAILY -> {
                    val key = "%04d-%02d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
                    key to dayFmt.format(Date(millis))
                }
                SalesGranularity.WEEKLY -> {
                    cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                    val key = "%04d-W%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.WEEK_OF_YEAR))
                    key to "Wk ${dayFmt.format(Date(cal.timeInMillis))}"
                }
                SalesGranularity.MONTHLY -> {
                    val key = "%04d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
                    key to monthFmt.format(Date(millis))
                }
                SalesGranularity.ANNUAL -> {
                    val fyZeroMonth = (ctx.fyStartMonth.coerceIn(1, 12)) - 1
                    val startYr = if (cal.get(Calendar.MONTH) >= fyZeroMonth) cal.get(Calendar.YEAR) else cal.get(Calendar.YEAR) - 1
                    val label = "FY $startYr–${((startYr + 1) % 100).toString().padStart(2, '0')}"
                    label to label
                }
            }
        }

        class BucketAgg(val label: String, var gross: Long = 0L, var returns: Long = 0L, var gst: Long = 0L, var count: Int = 0)
        val buckets = sortedMapOf<String, BucketAgg>()

        if (basis == AccountingBasis.ACCRUAL) {
            ctx.salesInvoices().forEach { proj ->
                val (k, lbl) = bucketKeyAndLabel(proj.invoice.effectiveDateMillis)
                val b = buckets.getOrPut(k) { BucketAgg(lbl) }
                b.gross += proj.taxablePaise
                b.gst += proj.totalGstPaise
                b.count += 1
            }
            ctx.creditNotes().forEach { proj ->
                val (k, lbl) = bucketKeyAndLabel(proj.invoice.effectiveDateMillis)
                val b = buckets.getOrPut(k) { BucketAgg(lbl) }
                b.returns += proj.taxablePaise
                b.gst -= proj.totalGstPaise
            }
        } else {
            ctx.cashSettlementsForTypes(SALES_TYPES, ctx.filters.customerId, PaymentDirection.INFLOW).forEach { (dt, taxableAmt, proj) ->
                val (k, lbl) = bucketKeyAndLabel(dt)
                val b = buckets.getOrPut(k) { BucketAgg(lbl) }
                b.gross += taxableAmt
                val ratio = if (proj.taxablePaise > 0L) (taxableAmt.toDouble() / proj.taxablePaise.toDouble()).coerceIn(0.0, 1.0) else 0.0
                b.gst += roundMultiply(proj.totalGstPaise, ratio)
                b.count += 1
            }
            ctx.cashSettlementsForTypes(setOf(InvoiceType.CREDIT_NOTE), ctx.filters.customerId, PaymentDirection.OUTFLOW).forEach { (dt, taxableAmt, _) ->
                val (k, lbl) = bucketKeyAndLabel(dt)
                val b = buckets.getOrPut(k) { BucketAgg(lbl) }
                b.returns += taxableAmt
            }
        }

        val totalGross = buckets.values.sumOf { it.gross }
        val totalReturns = buckets.values.sumOf { it.returns }
        val totalNet = totalGross - totalReturns
        val totalGst = buckets.values.sumOf { it.gst }.coerceAtLeast(0L)
        val totalCount = buckets.values.sumOf { it.count }

        val rows = buckets.entries.mapIndexed { idx, (_, agg) ->
            val net = agg.gross - agg.returns
            ReportRow(
                id = "sales_$idx",
                cells = listOf(
                    agg.label,
                    agg.count.toString(),
                    FinancialCalculator.formatInrCompact(agg.gross),
                    FinancialCalculator.formatInrCompact(agg.returns),
                    FinancialCalculator.formatInrPaise(net)
                ),
                tone = if (net >= 0L) MetricTone.PROFIT else MetricTone.LOSS
            )
        }.reversed()

        return GeneratedFinancialReport(
            reportType = reportType,
            title = reportType.title,
            subtitle = "${basis.label} • ${ctx.dateWindow.label}",
            basis = basis,
            basisLabel = basis.label,
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Gross Sales", FinancialCalculator.formatInrCompact(totalGross), MetricTone.PRIMARY),
                ReportSummaryMetric("Returns", FinancialCalculator.formatInrCompact(totalReturns), MetricTone.WARNING),
                ReportSummaryMetric("Net Sales", FinancialCalculator.formatInrCompact(totalNet), MetricTone.PROFIT),
                ReportSummaryMetric("GST Output", FinancialCalculator.formatInrCompact(totalGst), MetricTone.NEUTRAL, "$totalCount entries")
            ),
            chartTitle = "${reportType.shortLabel} Trend",
            chartSubtitle = "Net taxable sales (${basis.shortLabel})",
            chartPoints = buckets.values.map { ReportChartPoint(it.label, it.gross - it.returns) },
            columns = listOf(
                ReportColumn("Period", 1.3f, ReportColumnAlign.START),
                ReportColumn("#", 0.5f, ReportColumnAlign.END),
                ReportColumn("Gross", 1f, ReportColumnAlign.END),
                ReportColumn("Returns", 1f, ReportColumnAlign.END),
                ReportColumn("Net", 1.15f, ReportColumnAlign.END)
            ),
            rows = rows,
            totalsRow = ReportRow("total", listOf("TOTAL", totalCount.toString(), FinancialCalculator.formatInrCompact(totalGross), FinancialCalculator.formatInrCompact(totalReturns), FinancialCalculator.formatInrPaise(totalNet)), emphasize = true, tone = MetricTone.PRIMARY),
            formulaNotes = listOf(
                ReportFormulaNote("Net Sales", "Gross Sales (excl. GST) − Sales Returns", basis.description)
            ),
            doubleCountGuardNote = "Draft and Cancelled vouchers are excluded. Cash basis counts payment ledger entries strictly once per settlement."
        )
    }

    // ──────────────────────── 6. Purchase Report ────────────────────────

    private fun buildPurchaseReport(
        ctx: FilterContext,
        basis: AccountingBasis,
        filterSummary: String
    ): GeneratedFinancialReport {
        val dateFmt = SimpleDateFormat("dd MMM yy", Locale.US)
        val bills = ctx.purchaseBills()
        val returns = ctx.debitNotes()

        val grossTaxable = if (basis == AccountingBasis.ACCRUAL) {
            bills.sumOf { it.taxablePaise }
        } else {
            ctx.cashSettlementsForTypes(setOf(InvoiceType.PURCHASE_BILL), ctx.filters.supplierId, PaymentDirection.OUTFLOW).sumOf { it.second }
        }
        val returnTaxable = if (basis == AccountingBasis.ACCRUAL) {
            returns.sumOf { it.taxablePaise }
        } else {
            ctx.cashSettlementsForTypes(setOf(InvoiceType.DEBIT_NOTE), ctx.filters.supplierId, PaymentDirection.INFLOW).sumOf { it.second }
        }
        val netTaxable = (grossTaxable - returnTaxable).coerceAtLeast(0L)
        val eligibleItc = (bills.sumOf { it.invoice.totalItcPaise } - returns.sumOf { it.invoice.totalItcPaise }).coerceAtLeast(0L)

        val rows = buildList {
            bills.sortedByDescending { it.invoice.effectiveDateMillis }.forEach { proj ->
                add(
                    ReportRow(
                        id = "pur_${proj.invoice.id}",
                        cells = listOf(
                            "${proj.invoice.invoiceNumber}\n${proj.invoice.partyName}",
                            dateFmt.format(Date(proj.invoice.effectiveDateMillis)),
                            FinancialCalculator.formatInrCompact(proj.taxablePaise),
                            FinancialCalculator.formatInrCompact(proj.invoice.totalItcPaise),
                            FinancialCalculator.formatInrCompact(proj.grandTotalPaise)
                        )
                    )
                )
            }
            returns.sortedByDescending { it.invoice.effectiveDateMillis }.forEach { proj ->
                add(
                    ReportRow(
                        id = "dn_${proj.invoice.id}",
                        cells = listOf(
                            "DN ${proj.invoice.invoiceNumber}\n${proj.invoice.partyName}",
                            dateFmt.format(Date(proj.invoice.effectiveDateMillis)),
                            "-${FinancialCalculator.formatInrCompact(proj.taxablePaise)}",
                            "-${FinancialCalculator.formatInrCompact(proj.invoice.totalItcPaise)}",
                            "-${FinancialCalculator.formatInrCompact(proj.grandTotalPaise)}"
                        ),
                        tone = MetricTone.WARNING
                    )
                )
            }
        }

        val supplierTotals = bills.groupBy { it.invoice.partyName.ifBlank { "Supplier" } }
            .mapValues { (_, list) -> list.sumOf { it.taxablePaise } }
            .entries.sortedByDescending { it.value }.take(6)

        return GeneratedFinancialReport(
            reportType = FinancialReportType.PURCHASE,
            title = "Purchase Report",
            subtitle = "${basis.label} • ${ctx.dateWindow.label}",
            basis = basis,
            basisLabel = basis.label,
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Gross Purchases", FinancialCalculator.formatInrCompact(grossTaxable), MetricTone.PRIMARY),
                ReportSummaryMetric("Debit Notes", FinancialCalculator.formatInrCompact(returnTaxable), MetricTone.WARNING),
                ReportSummaryMetric("Net Purchases", FinancialCalculator.formatInrCompact(netTaxable), MetricTone.NEUTRAL),
                ReportSummaryMetric("Eligible ITC", FinancialCalculator.formatInrCompact(eligibleItc), MetricTone.PROFIT)
            ),
            chartTitle = "Top Suppliers by Purchase Value",
            chartSubtitle = "Taxable purchase bills in period",
            chartPoints = supplierTotals.map { ReportChartPoint(it.key.take(10), it.value) },
            columns = listOf(
                ReportColumn("Bill / Supplier", 1.8f, ReportColumnAlign.START),
                ReportColumn("Date", 0.9f, ReportColumnAlign.START),
                ReportColumn("Taxable", 0.95f, ReportColumnAlign.END),
                ReportColumn("ITC", 0.8f, ReportColumnAlign.END),
                ReportColumn("Total", 0.95f, ReportColumnAlign.END)
            ),
            rows = rows,
            totalsRow = ReportRow("total", listOf("NET TOTAL", "${bills.size} bills", FinancialCalculator.formatInrCompact(netTaxable), FinancialCalculator.formatInrCompact(eligibleItc), FinancialCalculator.formatInrPaise(netTaxable + eligibleItc)), emphasize = true),
            formulaNotes = listOf(
                ReportFormulaNote("Net Purchases", "Purchase Bills − Debit Notes (excl. ITC)", "Purchase Orders are excluded until converted to finalized Purchase Bills.")
            ),
            doubleCountGuardNote = "Open Purchase Orders and cancelled bills are strictly excluded. Input Tax Credit is separated from merchandise cost."
        )
    }

    // ──────────────────────── 7. Expense Report ────────────────────────

    private fun buildExpenseReport(
        ctx: FilterContext,
        basis: AccountingBasis,
        filterSummary: String
    ): GeneratedFinancialReport {
        val dateFmt = SimpleDateFormat("dd MMM yy", Locale.US)
        val allActive = ctx.activeExpensesInWindow().filter { exp ->
            if (basis == AccountingBasis.CASH) exp.parsedPaymentMode != PaymentMode.CREDIT else true
        }
        val opEx = allActive.filter { it.parsedCategory !in GeneratedFinancialReport.OTHER_EXPENSE_CATEGORIES }.sumOf { it.amountPaise }
        val otherEx = allActive.filter { it.parsedCategory in GeneratedFinancialReport.OTHER_EXPENSE_CATEGORIES }.sumOf { it.amountPaise }
        val itcTotal = allActive.sumOf { it.gstInputCreditPaise }
        val cashOutflow = opEx + otherEx + itcTotal

        val byCategory = allActive.groupBy { it.displayCategoryLabel }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
            .entries.sortedByDescending { it.value }

        val rows = allActive.sortedByDescending { it.effectiveDateMillis }.map { exp ->
            val groupTag = if (exp.parsedCategory in GeneratedFinancialReport.OTHER_EXPENSE_CATEGORIES) "Other" else "OpEx"
            ReportRow(
                id = exp.id.ifBlank { exp.title },
                cells = listOf(
                    "${exp.title}\n${exp.displayCategoryLabel} • $groupTag",
                    dateFmt.format(Date(exp.effectiveDateMillis)),
                    FinancialCalculator.formatInrCompact(exp.amountPaise),
                    FinancialCalculator.formatInrCompact(exp.gstInputCreditPaise),
                    FinancialCalculator.formatInrCompact(exp.totalOutflowPaise)
                )
            )
        }

        return GeneratedFinancialReport(
            reportType = FinancialReportType.EXPENSE,
            title = "Expense Report",
            subtitle = "${basis.label} • ${ctx.dateWindow.label}",
            basis = basis,
            basisLabel = basis.label,
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Operating Exp.", FinancialCalculator.formatInrCompact(opEx), MetricTone.WARNING),
                ReportSummaryMetric("Other Exp.", FinancialCalculator.formatInrCompact(otherEx), MetricTone.NEUTRAL),
                ReportSummaryMetric("GST ITC (13xx)", FinancialCalculator.formatInrCompact(itcTotal), MetricTone.PROFIT),
                ReportSummaryMetric("Total Outflow", FinancialCalculator.formatInrCompact(cashOutflow), MetricTone.LOSS)
            ),
            chartTitle = "Expenses by Category",
            chartSubtitle = "Net operating & other expenses (excl. ITC)",
            chartPoints = byCategory.take(8).map { ReportChartPoint(it.key.take(10), it.value) },
            columns = listOf(
                ReportColumn("Title / Category", 1.8f, ReportColumnAlign.START),
                ReportColumn("Date", 0.9f, ReportColumnAlign.START),
                ReportColumn("Net", 0.9f, ReportColumnAlign.END),
                ReportColumn("ITC", 0.8f, ReportColumnAlign.END),
                ReportColumn("Outflow", 0.95f, ReportColumnAlign.END)
            ),
            rows = rows,
            totalsRow = ReportRow("total", listOf("TOTAL", "${allActive.size} items", FinancialCalculator.formatInrCompact(opEx + otherEx), FinancialCalculator.formatInrCompact(itcTotal), FinancialCalculator.formatInrPaise(cashOutflow)), emphasize = true),
            formulaNotes = listOf(
                ReportFormulaNote("Total Outflow", "Net Expense + Separate GST ITC", "GST Input Tax Credit (13xx) is tracked as an asset, never overstated as expense.")
            ),
            doubleCountGuardNote = "Reversed expenses are excluded automatically. On Cash basis, unpaid CREDIT expenses are deferred until settled."
        )
    }

    // ──────────────────────── 8. Inventory Valuation Report ────────────────────────

    private fun buildInventoryValuationReport(
        ctx: FilterContext,
        filterSummary: String
    ): GeneratedFinancialReport {
        val branchId = ctx.filters.branchId?.takeIf { it.isNotBlank() }
        val filteredProducts = ctx.snapshot.products.filter { prod ->
            prod.isVisibleActive &&
                (ctx.filters.productId.isNullOrBlank() || prod.id == ctx.filters.productId) &&
                (ctx.filters.category.isNullOrBlank() || prod.category.equals(ctx.filters.category, ignoreCase = true)) &&
                (branchId == null || prod.stockForBranch(branchId) > 0L)
        }.sortedByDescending { prod ->
            if (branchId != null) qtyTimesUnitPaise(prod.stockForBranch(branchId), prod.purchasePricePaise)
            else InventoryCostingEngine.computeProductValuationPaise(prod)
        }

        var totalQtyMillis = 0L
        var totalCostVal = 0L
        var totalRetailVal = 0L
        val catValues = mutableMapOf<String, Long>()

        val rows = filteredProducts.map { prod ->
            val qty = if (branchId != null) prod.stockForBranch(branchId) else prod.stockQuantityMillis
            val costVal = if (branchId != null) qtyTimesUnitPaise(qty, prod.purchasePricePaise) else InventoryCostingEngine.computeProductValuationPaise(prod)
            val retailVal = qtyTimesUnitPaise(qty, prod.effectiveSellingPricePaise)
            totalQtyMillis += qty
            totalCostVal += costVal
            totalRetailVal += retailVal
            val cat = prod.category.ifBlank { "Uncategorized" }
            catValues[cat] = (catValues[cat] ?: 0L) + costVal
            ReportRow(
                id = prod.id,
                cells = listOf(
                    "${prod.name}\n${prod.sku} • ${prod.parsedCostingMethod.name.take(3)}",
                    formatQty(qty),
                    FinancialCalculator.formatInrCompact(prod.purchasePricePaise),
                    FinancialCalculator.formatInrPaise(costVal),
                    FinancialCalculator.formatInrCompact(retailVal)
                ),
                tone = if (qty <= 0L) MetricTone.LOSS else if (prod.lowStock) MetricTone.WARNING else MetricTone.NEUTRAL
            )
        }

        val unrealizedMargin = (totalRetailVal - totalCostVal).coerceAtLeast(0L)

        return GeneratedFinancialReport(
            reportType = FinancialReportType.INVENTORY_VALUATION,
            title = "Inventory Valuation Report",
            subtitle = "As-of snapshot (${if (branchId != null) ctx.branchMap[branchId]?.name ?: "Branch" else "All Branches"})",
            basis = AccountingBasis.ACCRUAL,
            basisLabel = "Cost Basis (WAC / FIFO)",
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Cost Value", FinancialCalculator.formatInrCompact(totalCostVal), MetricTone.PRIMARY),
                ReportSummaryMetric("Retail Value", FinancialCalculator.formatInrCompact(totalRetailVal), MetricTone.NEUTRAL),
                ReportSummaryMetric("Unrealized Margin", FinancialCalculator.formatInrCompact(unrealizedMargin), MetricTone.PROFIT),
                ReportSummaryMetric("SKUs / Qty", "${filteredProducts.size}", MetricTone.NEUTRAL, "${formatQty(totalQtyMillis)} units")
            ),
            chartTitle = "Valuation by Category",
            chartSubtitle = "Weighted Average / FIFO cost value",
            chartPoints = catValues.entries.sortedByDescending { it.value }.take(7).map { ReportChartPoint(it.key.take(10), it.value) },
            columns = listOf(
                ReportColumn("Product / SKU", 1.8f, ReportColumnAlign.START),
                ReportColumn("Qty", 0.7f, ReportColumnAlign.END),
                ReportColumn("Unit Cost", 0.85f, ReportColumnAlign.END),
                ReportColumn("Value", 1.1f, ReportColumnAlign.END),
                ReportColumn("Retail", 0.9f, ReportColumnAlign.END)
            ),
            rows = rows,
            totalsRow = ReportRow("total", listOf("TOTAL", formatQty(totalQtyMillis), "—", FinancialCalculator.formatInrPaise(totalCostVal), FinancialCalculator.formatInrCompact(totalRetailVal)), emphasize = true),
            formulaNotes = listOf(
                ReportFormulaNote("Valuation Formula", "Σ (On-Hand Qty × WAC or FIFO Lot Cost)", "Archived products are excluded; branch filter uses per-branch stock map.")
            ),
            doubleCountGuardNote = "Calculated directly from current on-hand stock lots without duplicating archived SKUs or transfer pairs."
        )
    }

    // ──────────────────────── 9. Stock Movement Report ────────────────────────

    private fun buildStockMovementReport(
        ctx: FilterContext,
        filterSummary: String
    ): GeneratedFinancialReport {
        val dateFmt = SimpleDateFormat("dd MMM HH:mm", Locale.US)
        val moves = ctx.snapshot.stockMovements.filter { mv ->
            ctx.inWindow(mv.effectiveDateMillis) &&
                (ctx.filters.productId.isNullOrBlank() || mv.productId == ctx.filters.productId) &&
                (ctx.filters.category.isNullOrBlank() || ctx.productMap[mv.productId]?.category?.equals(ctx.filters.category, true) == true) &&
                (ctx.filters.branchId.isNullOrBlank() || mv.branchId == ctx.filters.branchId || mv.counterpartyBranchId == ctx.filters.branchId)
        }.sortedByDescending { it.effectiveDateMillis }

        val inwardQty = moves.filter { it.quantityDeltaMillis > 0L }.sumOf { it.quantityDeltaMillis }
        val outwardQty = moves.filter { it.quantityDeltaMillis < 0L }.sumOf { abs(it.quantityDeltaMillis) }
        val netQty = inwardQty - outwardQty

        val rows = moves.map { mv ->
            val sign = if (mv.quantityDeltaMillis >= 0L) "+" else ""
            ReportRow(
                id = mv.id.ifBlank { "${mv.productId}_${mv.effectiveDateMillis}" },
                cells = listOf(
                    "${mv.productName}\n${mv.parsedMovementType.label} • ${mv.branchName}",
                    dateFmt.format(Date(mv.effectiveDateMillis)),
                    "$sign${formatQty(mv.quantityDeltaMillis)}",
                    formatQty(mv.newStockMillis),
                    FinancialCalculator.formatInrCompact(mv.weightedAvgCostAfterPaise)
                ),
                tone = if (mv.quantityDeltaMillis >= 0L) MetricTone.PROFIT else MetricTone.WARNING
            )
        }

        val byType = moves.groupBy { it.parsedMovementType.label }
            .mapValues { (_, list) -> list.sumOf { abs(it.quantityDeltaMillis) } }
            .entries.sortedByDescending { it.value }.take(7)

        return GeneratedFinancialReport(
            reportType = FinancialReportType.STOCK_MOVEMENT,
            title = "Stock Movement Report",
            subtitle = "Audit trail • ${ctx.dateWindow.label}",
            basis = AccountingBasis.ACCRUAL,
            basisLabel = "Quantity Audit Ledger",
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Total Inward", formatQty(inwardQty), MetricTone.PROFIT),
                ReportSummaryMetric("Total Outward", formatQty(outwardQty), MetricTone.WARNING),
                ReportSummaryMetric("Net Change", (if (netQty >= 0L) "+" else "") + formatQty(netQty), if (netQty >= 0L) MetricTone.PRIMARY else MetricTone.LOSS),
                ReportSummaryMetric("Movements", "${moves.size}", MetricTone.NEUTRAL)
            ),
            chartTitle = "Volume by Movement Type",
            chartSubtitle = "Units moved (inward + outward)",
            chartPoints = byType.map { ReportChartPoint(it.key.take(10), it.value) },
            columns = listOf(
                ReportColumn("Product / Type", 1.8f, ReportColumnAlign.START),
                ReportColumn("When", 0.95f, ReportColumnAlign.START),
                ReportColumn("Delta", 0.75f, ReportColumnAlign.END),
                ReportColumn("After", 0.75f, ReportColumnAlign.END),
                ReportColumn("WAC", 0.85f, ReportColumnAlign.END)
            ),
            rows = rows,
            doubleCountGuardNote = "Every stock movement is keyed by an atomic StockLockRecord idempotency key so finalized sales/purchases never deduct or add twice."
        )
    }

    // ──────────────────────── 10 & 11. Customer / Supplier Outstanding Reports ────────────────────────

    private fun buildOutstandingReport(
        ctx: FilterContext,
        isCustomer: Boolean,
        filterSummary: String
    ): GeneratedFinancialReport {
        val dateFmt = SimpleDateFormat("dd MMM yy", Locale.US)
        val openDocs = if (isCustomer) {
            ctx.salesInvoices(includeAllDates = true).filter { it.invoice.outstandingPaise > 0L }
        } else {
            ctx.purchaseBills(includeAllDates = true).filter { it.invoice.outstandingPaise > 0L }
        }.sortedByDescending { it.invoice.outstandingPaise }

        var totalDue = 0L
        var overdueTotal = 0L
        var aging0to30 = 0L
        var aging31to60 = 0L
        var aging60Plus = 0L

        val rows = openDocs.map { proj ->
            val inv = proj.invoice
            val due = inv.outstandingPaise
            totalDue += due
            val ageDays = ((ctx.nowMillis - (inv.dueDateMillis?.takeIf { it > 0L } ?: inv.effectiveDateMillis)) / DAY_MS).coerceAtLeast(0L)
            val isOverdue = inv.dueDateMillis != null && inv.dueDateMillis > 0L && ctx.nowMillis > inv.dueDateMillis
            if (isOverdue || ageDays > 30L) overdueTotal += due
            when {
                ageDays <= 30L -> aging0to30 += due
                ageDays <= 60L -> aging31to60 += due
                else -> aging60Plus += due
            }
            ReportRow(
                id = inv.id,
                cells = listOf(
                    "${inv.partyName.ifBlank { if (isCustomer) "Customer" else "Supplier" }}\n${inv.invoiceNumber}",
                    dateFmt.format(Date(inv.effectiveDateMillis)),
                    "${ageDays}d",
                    FinancialCalculator.formatInrCompact(inv.paidAmountPaise),
                    FinancialCalculator.formatInrPaise(due)
                ),
                tone = if (ageDays > 60L) MetricTone.LOSS else if (ageDays > 30L) MetricTone.WARNING else MetricTone.NEUTRAL
            )
        }

        val title = if (isCustomer) "Customer Outstanding Report" else "Supplier Outstanding Report"
        val partyCount = openDocs.map { it.invoice.partyId.ifBlank { it.invoice.partyName } }.distinct().size

        return GeneratedFinancialReport(
            reportType = if (isCustomer) FinancialReportType.CUSTOMER_OUTSTANDING else FinancialReportType.SUPPLIER_OUTSTANDING,
            title = title,
            subtitle = "All open finalized balances • Aging snapshot",
            basis = AccountingBasis.ACCRUAL,
            basisLabel = "Accrual Receivables / Payables",
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Total Open", FinancialCalculator.formatInrCompact(totalDue), if (isCustomer) MetricTone.WARNING else MetricTone.LOSS),
                ReportSummaryMetric("Overdue (>30d)", FinancialCalculator.formatInrCompact(overdueTotal), MetricTone.LOSS),
                ReportSummaryMetric("Open Docs", "${openDocs.size}", MetricTone.PRIMARY, "$partyCount parties"),
                ReportSummaryMetric("0–30 Days", FinancialCalculator.formatInrCompact(aging0to30), MetricTone.PROFIT)
            ),
            chartTitle = "Aging Buckets",
            chartSubtitle = "Open balance distribution by days elapsed",
            chartPoints = listOf(
                ReportChartPoint("0–30d", aging0to30),
                ReportChartPoint("31–60d", aging31to60),
                ReportChartPoint("60d+", aging60Plus)
            ),
            columns = listOf(
                ReportColumn(if (isCustomer) "Customer / Inv" else "Supplier / Bill", 1.8f, ReportColumnAlign.START),
                ReportColumn("Date", 0.85f, ReportColumnAlign.START),
                ReportColumn("Age", 0.6f, ReportColumnAlign.END),
                ReportColumn("Paid", 0.9f, ReportColumnAlign.END),
                ReportColumn("Balance", 1.1f, ReportColumnAlign.END)
            ),
            rows = rows,
            totalsRow = ReportRow("total", listOf("TOTAL OPEN", "${openDocs.size} docs", "—", "—", FinancialCalculator.formatInrPaise(totalDue)), emphasize = true),
            formulaNotes = listOf(
                ReportFormulaNote("Outstanding Balance", "Grand Total − Paid Amount", "Draft, Cancelled, and Purchase Orders carry zero enforceable receivable/payable balance.")
            ),
            doubleCountGuardNote = "Balances reconcile directly to invoice grandTotalPaise minus posted payments so partial settlements never double-count."
        )
    }

    // ──────────────────────── 12. Tax Summary Report (GST) ────────────────────────

    private fun buildTaxSummaryReport(
        ctx: FilterContext,
        filterSummary: String
    ): GeneratedFinancialReport {
        val sales = ctx.salesInvoices()
        val cn = ctx.creditNotes()
        val purchases = ctx.purchaseBills()
        val dn = ctx.debitNotes()
        val expenses = ctx.activeExpensesInWindow()

        val outCgst = (sales.sumOf { it.cgstPaise } - cn.sumOf { it.cgstPaise }).coerceAtLeast(0L)
        val outSgst = (sales.sumOf { it.sgstPaise } - cn.sumOf { it.sgstPaise }).coerceAtLeast(0L)
        val outUtgst = (sales.sumOf { it.utgstPaise } - cn.sumOf { it.utgstPaise }).coerceAtLeast(0L)
        val outIgst = (sales.sumOf { it.igstPaise } - cn.sumOf { it.igstPaise }).coerceAtLeast(0L)
        val outCess = (sales.sumOf { it.cessPaise } - cn.sumOf { it.cessPaise }).coerceAtLeast(0L)
        val outTotal = outCgst + outSgst + outUtgst + outIgst + outCess

        val purCgst = (purchases.sumOf { it.invoice.itcCgstPaise.takeIf { v -> v > 0L } ?: if (it.invoice.itcEligible) it.cgstPaise else 0L } - dn.sumOf { it.cgstPaise }).coerceAtLeast(0L)
        val purSgst = (purchases.sumOf { it.invoice.itcSgstPaise.takeIf { v -> v > 0L } ?: if (it.invoice.itcEligible) it.sgstPaise else 0L } - dn.sumOf { it.sgstPaise }).coerceAtLeast(0L)
        val purUtgst = (purchases.sumOf { it.invoice.itcUtgstPaise.takeIf { v -> v > 0L } ?: if (it.invoice.itcEligible) it.utgstPaise else 0L } - dn.sumOf { it.utgstPaise }).coerceAtLeast(0L)
        val purIgst = (purchases.sumOf { it.invoice.itcIgstPaise.takeIf { v -> v > 0L } ?: if (it.invoice.itcEligible) it.igstPaise else 0L } - dn.sumOf { it.igstPaise }).coerceAtLeast(0L)
        val purCess = (purchases.sumOf { it.invoice.itcCessPaise.takeIf { v -> v > 0L } ?: if (it.invoice.itcEligible) it.cessPaise else 0L } - dn.sumOf { it.cessPaise }).coerceAtLeast(0L)

        val expCgst = expenses.sumOf { it.cgstPaise }
        val expSgst = expenses.sumOf { it.sgstPaise }
        val expIgst = expenses.sumOf { it.igstPaise }
        val expUnallocated = expenses.sumOf {
            if (it.cgstPaise == 0L && it.sgstPaise == 0L && it.igstPaise == 0L) it.gstInputCreditPaise else 0L
        }
        val expTotalItc = expCgst + expSgst + expIgst + expUnallocated

        val totItcCgst = purCgst + expCgst + (expUnallocated / 2L)
        val totItcSgst = purSgst + expSgst + (expUnallocated - expUnallocated / 2L)
        val totItcIgst = purIgst + expIgst
        val totItc = totItcCgst + totItcSgst + purUtgst + totItcIgst + purCess
        val netPayable = (outTotal - totItc).coerceAtLeast(0L)
        val excessCredit = (totItc - outTotal).coerceAtLeast(0L)

        val rows = listOf(
            ReportRow("cgst", listOf("CGST", FinancialCalculator.formatInrCompact(outCgst), FinancialCalculator.formatInrCompact(totItcCgst), FinancialCalculator.formatInrCompact((outCgst - totItcCgst).coerceAtLeast(0L)))),
            ReportRow("sgst", listOf("SGST", FinancialCalculator.formatInrCompact(outSgst), FinancialCalculator.formatInrCompact(totItcSgst), FinancialCalculator.formatInrCompact((outSgst - totItcSgst).coerceAtLeast(0L)))),
            ReportRow("utgst", listOf("UTGST", FinancialCalculator.formatInrCompact(outUtgst), FinancialCalculator.formatInrCompact(purUtgst), FinancialCalculator.formatInrCompact((outUtgst - purUtgst).coerceAtLeast(0L)))),
            ReportRow("igst", listOf("IGST", FinancialCalculator.formatInrCompact(outIgst), FinancialCalculator.formatInrCompact(totItcIgst), FinancialCalculator.formatInrCompact((outIgst - totItcIgst).coerceAtLeast(0L)))),
            ReportRow("cess", listOf("Cess", FinancialCalculator.formatInrCompact(outCess), FinancialCalculator.formatInrCompact(purCess), FinancialCalculator.formatInrCompact((outCess - purCess).coerceAtLeast(0L)))),
            ReportRow("tot", listOf("TOTAL GST", FinancialCalculator.formatInrPaise(outTotal), FinancialCalculator.formatInrPaise(totItc), FinancialCalculator.formatInrPaise(netPayable)), emphasize = true, tone = if (netPayable > 0L) MetricTone.WARNING else MetricTone.PROFIT)
        )

        return GeneratedFinancialReport(
            reportType = FinancialReportType.TAX_SUMMARY,
            title = "GST Tax Summary Report",
            subtitle = "GSTR-1 / 3B summary • ${ctx.dateWindow.label}",
            basis = AccountingBasis.ACCRUAL,
            basisLabel = "GST Invoice Accrual",
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Output GST", FinancialCalculator.formatInrCompact(outTotal), MetricTone.WARNING),
                ReportSummaryMetric("Total ITC", FinancialCalculator.formatInrCompact(totItc), MetricTone.PROFIT, "Exp ITC ${FinancialCalculator.formatInrCompact(expTotalItc)}"),
                ReportSummaryMetric("Net Payable", FinancialCalculator.formatInrCompact(netPayable), if (netPayable > 0L) MetricTone.LOSS else MetricTone.PROFIT),
                ReportSummaryMetric("Excess Credit", FinancialCalculator.formatInrCompact(excessCredit), MetricTone.PRIMARY)
            ),
            chartTitle = "Output Liability vs Eligible ITC",
            chartSubtitle = "By GST head (CGST, SGST, IGST)",
            chartPoints = listOf(
                ReportChartPoint("CGST", outCgst, totItcCgst),
                ReportChartPoint("SGST", outSgst, totItcSgst),
                ReportChartPoint("IGST", outIgst, totItcIgst)
            ),
            secondaryChartLabel = "Eligible ITC",
            columns = listOf(
                ReportColumn("Tax Head", 1f, ReportColumnAlign.START),
                ReportColumn("Output", 1f, ReportColumnAlign.END),
                ReportColumn("Eligible ITC", 1.1f, ReportColumnAlign.END),
                ReportColumn("Net Payable", 1.1f, ReportColumnAlign.END)
            ),
            rows = rows,
            formulaNotes = listOf(
                ReportFormulaNote("Net GST Payable", "Output GST (21xx) − (Purchase ITC + Expense ITC [13xx])", "Credit Notes reduce Output GST; Debit Notes reduce Purchase ITC.")
            ),
            doubleCountGuardNote = "Cancelled invoices, reversed expenses, and ineligible ITC items are excluded."
        )
    }

    // ──────────────────────── 13. Cash Flow Report ────────────────────────

    private fun buildCashFlowReport(
        ctx: FilterContext,
        filterSummary: String
    ): GeneratedFinancialReport {
        val dateFmt = SimpleDateFormat("dd MMM yy", Locale.US)

        data class CashItem(val dateMillis: Long, val title: String, val activity: String, val mode: String, val inflow: Long, val outflow: Long)
        val items = mutableListOf<CashItem>()

        // 1. PaymentTransaction ledger entries in window (excluding CREDIT mode)
        ctx.snapshot.paymentTransactions
            .filter {
                it.parsedPaymentMode != PaymentMode.CREDIT &&
                    ctx.inWindow(it.effectiveDateMillis) &&
                    (ctx.filters.customerId.isNullOrBlank() || it.parsedDirection != PaymentDirection.INFLOW || it.partyId == ctx.filters.customerId) &&
                    (ctx.filters.supplierId.isNullOrBlank() || it.parsedDirection != PaymentDirection.OUTFLOW || it.partyId == ctx.filters.supplierId)
            }
            .forEach { pay ->
                val isIn = pay.parsedDirection == PaymentDirection.INFLOW
                items.add(
                    CashItem(
                        dateMillis = pay.effectiveDateMillis,
                        title = "${pay.partyName.ifBlank { "Party" }} (${pay.invoiceNumber})",
                        activity = "Operating",
                        mode = pay.parsedPaymentMode.label,
                        inflow = if (isIn) pay.amountPaise else 0L,
                        outflow = if (!isIn) pay.amountPaise else 0L
                    )
                )
            }

        // 2. Legacy finalized invoices with ZERO matching PaymentTransaction rows
        ctx.finalizedInvoices()
            .filter { inv ->
                ctx.paymentsByInvoiceId[inv.id].isNullOrEmpty() &&
                    inv.parsedPaymentMethod != PaymentMode.CREDIT &&
                    inv.paidAmountPaise > 0L
            }
            .forEach { inv ->
                val isIn = inv.parsedType in SALES_TYPES || inv.parsedType == InvoiceType.DEBIT_NOTE
                val amt = inv.paidAmountPaise.coerceAtMost(inv.grandTotalPaise)
                items.add(
                    CashItem(
                        dateMillis = inv.effectiveDateMillis,
                        title = "${inv.partyName.ifBlank { inv.parsedType.label }} (${inv.invoiceNumber})",
                        activity = "Operating",
                        mode = inv.parsedPaymentMethod.label,
                        inflow = if (isIn) amt else 0L,
                        outflow = if (!isIn) amt else 0L
                    )
                )
            }

        // 3. Operating / Other cash expenses (non-reversed, non-CREDIT)
        ctx.activeExpensesInWindow()
            .filter { it.parsedPaymentMode != PaymentMode.CREDIT }
            .forEach { exp ->
                items.add(
                    CashItem(
                        dateMillis = exp.effectiveDateMillis,
                        title = "${exp.title} (${exp.displayCategoryLabel})",
                        activity = "Operating",
                        mode = exp.parsedPaymentMode.label,
                        inflow = 0L,
                        outflow = exp.totalOutflowPaise
                    )
                )
            }

        // 4. Manual journal entries affecting Cash (1010) / Bank (1020) — e.g., Owner Capital, Loans, Drawings
        ctx.snapshot.journalEntries
            .filter {
                it.parsedReferenceType == ReferenceType.MANUAL &&
                    ctx.inWindow(it.effectiveDateMillis)
            }
            .forEach { jv ->
                val cashDelta = jv.lines
                    .filter { it.accountCode == StandardChartOfAccounts.CASH.code || it.accountCode == StandardChartOfAccounts.BANK.code }
                    .sumOf { it.debitPaise - it.creditPaise }
                if (cashDelta != 0L) {
                    val isFinancing = jv.lines.any { it.parsedAccountType == AccountType.EQUITY }
                    items.add(
                        CashItem(
                            dateMillis = jv.effectiveDateMillis,
                            title = "${jv.entryNumber}: ${jv.narration}",
                            activity = if (isFinancing) "Financing" else "Operating",
                            mode = "Journal",
                            inflow = if (cashDelta > 0L) cashDelta else 0L,
                            outflow = if (cashDelta < 0L) abs(cashDelta) else 0L
                        )
                    )
                }
            }

        val totalInflow = items.sumOf { it.inflow }
        val totalOutflow = items.sumOf { it.outflow }
        val netCash = totalInflow - totalOutflow
        val operatingNet = items.filter { it.activity == "Operating" }.sumOf { it.inflow - it.outflow }
        val financingNet = items.filter { it.activity == "Financing" }.sumOf { it.inflow - it.outflow }

        val byMode = items.groupBy { it.mode }
            .mapValues { (_, list) -> list.sumOf { it.inflow } to list.sumOf { it.outflow } }
            .entries.sortedByDescending { it.value.first + it.value.second }

        val rows = items.sortedByDescending { it.dateMillis }.mapIndexed { idx, item ->
            ReportRow(
                id = "cf_$idx",
                cells = listOf(
                    "${item.title}\n${item.activity} • ${item.mode}",
                    dateFmt.format(Date(item.dateMillis)),
                    if (item.inflow > 0L) FinancialCalculator.formatInrCompact(item.inflow) else "—",
                    if (item.outflow > 0L) FinancialCalculator.formatInrCompact(item.outflow) else "—"
                ),
                tone = if (item.inflow > 0L) MetricTone.PROFIT else MetricTone.WARNING
            )
        }

        return GeneratedFinancialReport(
            reportType = FinancialReportType.CASH_FLOW,
            title = "Cash Flow Report",
            subtitle = "Cash & Bank basis • ${ctx.dateWindow.label}",
            basis = AccountingBasis.CASH,
            basisLabel = "Strict Cash Basis",
            dateWindow = ctx.dateWindow,
            filterSummary = filterSummary,
            generatedAtMillis = ctx.nowMillis,
            summaryMetrics = listOf(
                ReportSummaryMetric("Total Inflow", FinancialCalculator.formatInrCompact(totalInflow), MetricTone.PROFIT),
                ReportSummaryMetric("Total Outflow", FinancialCalculator.formatInrCompact(totalOutflow), MetricTone.LOSS),
                ReportSummaryMetric("Net Cash Flow", FinancialCalculator.formatInrCompact(netCash), if (netCash >= 0L) MetricTone.PROFIT else MetricTone.LOSS),
                ReportSummaryMetric("Operating Net", FinancialCalculator.formatInrCompact(operatingNet), MetricTone.PRIMARY, "Fin ${FinancialCalculator.formatInrCompact(financingNet)}")
            ),
            chartTitle = "Inflow vs Outflow by Payment Mode",
            chartSubtitle = "Actual Cash/UPI/Bank/Card/Journal movements",
            chartPoints = byMode.map { ReportChartPoint(it.key.take(10), it.value.first, it.value.second) },
            secondaryChartLabel = "Outflow",
            columns = listOf(
                ReportColumn("Particulars / Mode", 1.9f, ReportColumnAlign.START),
                ReportColumn("Date", 0.85f, ReportColumnAlign.START),
                ReportColumn("Inflow", 0.95f, ReportColumnAlign.END),
                ReportColumn("Outflow", 0.95f, ReportColumnAlign.END)
            ),
            rows = rows,
            totalsRow = ReportRow("total", listOf("NET CASH FLOW", "${items.size} txns", FinancialCalculator.formatInrCompact(totalInflow), FinancialCalculator.formatInrCompact(totalOutflow)), emphasize = true, tone = if (netCash >= 0L) MetricTone.PROFIT else MetricTone.LOSS),
            formulaNotes = listOf(
                ReportFormulaNote("Net Cash Flow", "Total Cash/Bank Inflows − Total Cash/Bank Outflows", "Unpaid CREDIT invoices, credit expenses, and accrual receivables are strictly excluded.")
            ),
            doubleCountGuardNote = "Uses PaymentTransaction rows exclusively for invoices that have payment ledger records; legacy fallback applies only when zero payment rows exist."
        )
    }

    // ──────────────────────── Helpers ────────────────────────

    private val SALES_TYPES = setOf(
        InvoiceType.TAX_INVOICE,
        InvoiceType.BILL_OF_SUPPLY,
        InvoiceType.POS_RECEIPT
    )

    private fun computeLineItemsCogs(
        invoice: Invoice,
        filters: ReportFilterState,
        productMap: Map<String, Product>
    ): Long = invoice.lineItems.sumOf { line ->
        val matchesProd = filters.productId.isNullOrBlank() || line.productId == filters.productId
        val matchesCat = filters.category.isNullOrBlank() || productMap[line.productId]?.category?.equals(filters.category, true) == true
        if (!matchesProd || !matchesCat) return@sumOf 0L
        val prod = productMap[line.productId]
        val unitCost = prod?.purchasePricePaise ?: 0L
        qtyTimesUnitPaise(line.quantityMillis, unitCost)
    }

    private fun qtyTimesUnitPaise(qtyMillis: Long, unitPaise: Long): Long {
        if (qtyMillis <= 0L || unitPaise <= 0L) return 0L
        return BigDecimal(qtyMillis)
            .multiply(BigDecimal(unitPaise))
            .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP)
            .toLong()
    }

    private fun roundMultiply(value: Long, factor: Double): Long =
        BigDecimal(value).multiply(BigDecimal.valueOf(factor)).setScale(0, RoundingMode.HALF_UP).toLong()

    private fun formatQty(millis: Long): String {
        val bd = BigDecimal(millis).divide(BigDecimal(1000), 2, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString()
    }

    private fun formatPct(pct: Double): String = String.format(Locale.US, "%.1f%%", pct)

    private fun pctStr(part: Long, whole: Long): String =
        if (whole > 0L) formatPct((part * 100.0) / whole) else "—"

    private fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun endOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis
}
