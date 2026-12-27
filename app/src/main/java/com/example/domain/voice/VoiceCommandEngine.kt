package com.example.domain.voice

import com.example.data.model.UserRole
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.accounting.AccountingBasis
import com.example.domain.accounting.DashboardAnalyticsEngine
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.accounting.FinancialReportEngine
import com.example.domain.accounting.FinancialReportType
import com.example.domain.accounting.ReportDatePreset
import com.example.domain.accounting.ReportFilterState
import com.example.domain.analytics.LocalPredictiveEngine
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.inventory.SmartInventoryEngine
import java.util.Locale

enum class VoiceSafetyStatus(val label: String) {
    SAFE_READ_ONLY("Read-Only Verified"),
    BLOCKED_TRANSACTION("Confirmation Required — Blocked"),
    ACCESS_DENIED("Restricted by Role")
}

enum class VoiceQuickActionTarget(val label: String) {
    OPEN_SALES("View Sales"),
    OPEN_LOW_STOCK("View Low Stock"),
    OPEN_RECEIVABLES("View Customers"),
    OPEN_REPORTS("Open Financial Reports"),
    OPEN_EXPENSES("Open Expenses"),
    OPEN_PURCHASES("Open Purchases"),
    OPEN_POS_BILLING("Open POS Billing"),
    OPEN_PREDICTIVE_ANALYTICS("Open Forecast & Health")
}

data class VoiceMetricChip(
    val label: String,
    val value: String
)

data class VoiceQueryResponse(
    val query: String,
    val intentLabel: String,
    val title: String,
    val summaryText: String,
    val spokenText: String,
    val bulletPoints: List<String> = emptyList(),
    val metrics: List<VoiceMetricChip> = emptyList(),
    val safetyStatus: VoiceSafetyStatus = VoiceSafetyStatus.SAFE_READ_ONLY,
    val quickAction: VoiceQuickActionTarget? = null,
    val requiredPermission: ErpPermission? = null,
    val shouldDelegateToAiAnalyst: Boolean = false
)

/**
 * Deterministic, RBAC-enforced voice command processor.
 *
 * SAFETY & AUTHORIZATION GUARANTEES:
 * 1. Voice commands NEVER execute financial transactions, create/delete invoices,
 *    record payments, modify stock, or post accounting entries automatically.
 * 2. Every read-only query checks [RolePermissionMatrix.hasPermission] before returning figures.
 * 3. All INR amounts come exclusively from existing deterministic analytics engines.
 */
object VoiceCommandEngine {

    private val MUTATION_VERBS = listOf(
        "create", "make", "add", "record", "post", "save", "submit", "issue",
        "delete", "remove", "cancel", "void", "reverse", "approve",
        "pay", "transfer", "send", "refund", "settle", "adjust", "deduct", "update", "change"
    )
    private val TRANSACTION_NOUNS = listOf(
        "invoice", "bill", "sale", "expense", "payment", "purchase", "order",
        "receipt", "journal", "entry", "stock", "price", "product", "supplier",
        "customer", "salary", "refund", "credit note", "debit note", "account"
    )

    fun processCommand(
        rawQuery: String,
        snapshot: WorkspaceSnapshot,
        userRole: UserRole,
        businessName: String = "your business",
        nowMillis: Long = System.currentTimeMillis()
    ): VoiceQueryResponse {
        val cleaned = rawQuery.trim()
        val q = cleaned.lowercase(Locale.US)

        if (cleaned.isBlank()) {
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Help",
                title = "How can I help?",
                summaryText = "Try asking about today's sales, low-stock items, customer dues, or this month's sales report.",
                spokenText = "Ask me about today's sales, low stock products, customer receivables, or monthly reports."
            )
        }

        // 1. VOICE SAFETY GATE: Block any transaction or state-mutating request first.
        if (isMutatingCommand(q)) {
            val actionHint = when {
                "expense" in q -> VoiceQuickActionTarget.OPEN_EXPENSES
                "purchase" in q || "supplier" in q -> VoiceQuickActionTarget.OPEN_PURCHASES
                "stock" in q || "product" in q -> VoiceQuickActionTarget.OPEN_LOW_STOCK
                "bill" in q || "invoice" in q || "sale" in q -> VoiceQuickActionTarget.OPEN_POS_BILLING
                else -> null
            }
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Safety Guard",
                title = "Explicit Confirmation Required",
                summaryText = "For financial safety, voice commands cannot create, modify, pay, or delete records automatically. Please review and confirm this action manually in the appropriate screen.",
                spokenText = "For your financial safety, I cannot execute transactions or modify records by voice. Please open the screen below to review and confirm manually.",
                bulletPoints = listOf(
                    "Detected potential state-changing command: \"$cleaned\"",
                    "Zero records were created, updated, or deleted."
                ),
                safetyStatus = VoiceSafetyStatus.BLOCKED_TRANSACTION,
                quickAction = actionHint
            )
        }

        // 2. Today's sales
        if (("today" in q || "day" in q) && ("sale" in q || "revenue" in q || "earning" in q || "sold" in q)) {
            if (!checkPermission(userRole, ErpPermission.VIEW_DASHBOARD)) {
                return deniedResponse(cleaned, userRole, ErpPermission.VIEW_DASHBOARD, "today's sales")
            }
            val analytics = DashboardAnalyticsEngine.compute(
                invoices = snapshot.invoices,
                expenses = snapshot.expenses,
                products = snapshot.products,
                parties = snapshot.parties,
                filter = DashboardDateFilter.TODAY,
                nowMillis = nowMillis
            )
            val salesStr = FinancialCalculator.formatInrPaise(analytics.todaySalesPaise)
            val profitStr = FinancialCalculator.formatInrPaise(analytics.todayGrossProfitPaise)
            val expStr = FinancialCalculator.formatInrPaise(analytics.todayExpensesPaise)
            val spoken = "Today's taxable sales for $businessName are $salesStr, with gross profit of $profitStr and expenses of $expStr."
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Today's Sales",
                title = "Today's Sales Snapshot",
                summaryText = spoken,
                spokenText = spoken,
                metrics = listOf(
                    VoiceMetricChip("Today Sales", FinancialCalculator.formatInrCompact(analytics.todaySalesPaise)),
                    VoiceMetricChip("Gross Profit", FinancialCalculator.formatInrCompact(analytics.todayGrossProfitPaise)),
                    VoiceMetricChip("Expenses", FinancialCalculator.formatInrCompact(analytics.todayExpensesPaise))
                ),
                quickAction = VoiceQuickActionTarget.OPEN_SALES,
                requiredPermission = ErpPermission.VIEW_DASHBOARD
            )
        }

        // 3. Low stock / out of stock / expiring inventory
        if ("low" in q && "stock" in q || "out of stock" in q || "reorder" in q || "shortage" in q || "expir" in q) {
            if (!checkPermission(userRole, ErpPermission.VIEW_DASHBOARD)) {
                return deniedResponse(cleaned, userRole, ErpPermission.VIEW_DASHBOARD, "inventory alerts")
            }
            val smart = SmartInventoryEngine.analyze(
                products = snapshot.products,
                invoices = snapshot.invoices,
                stockMovements = snapshot.stockMovements,
                nowMillis = nowMillis
            )
            val lowList = smart.lowStock
            val outList = smart.outOfStock
            val expList = smart.expiring
            val topNames = (outList + lowList).distinctBy { it.product.id }.take(5).map { entry ->
                val qty = formatQty(entry.product.stockQuantityMillis)
                "${entry.product.name}: $qty ${entry.product.unit} (${entry.statusBadge})"
            }
            val spoken = when {
                lowList.isEmpty() && outList.isEmpty() ->
                    "All active products are currently above their reorder levels."
                else ->
                    "You have ${lowList.size} low-stock products and ${outList.size} out-of-stock products. Top alerts include ${
                        (outList + lowList).distinctBy { it.product.id }.take(3).joinToString(", ") { it.product.name }
                    }."
            }
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Inventory Alerts",
                title = "Low & Out-of-Stock Products",
                summaryText = spoken,
                spokenText = spoken,
                bulletPoints = topNames,
                metrics = listOf(
                    VoiceMetricChip("Low Stock", "${lowList.size}"),
                    VoiceMetricChip("Out of Stock", "${outList.size}"),
                    VoiceMetricChip("Expiring", "${expList.size}")
                ),
                quickAction = VoiceQuickActionTarget.OPEN_LOW_STOCK,
                requiredPermission = ErpPermission.VIEW_DASHBOARD
            )
        }

        // 4. Customer receivables ("How much money do customers owe me?")
        if ("owe" in q || "receivable" in q || "pending" in q && "customer" in q || "due" in q && "customer" in q || "collect" in q) {
            val allowed = checkPermission(userRole, ErpPermission.VIEW_FINANCIAL_REPORTS) ||
                checkPermission(userRole, ErpPermission.MANAGE_CUSTOMERS)
            if (!allowed) {
                return deniedResponse(cleaned, userRole, ErpPermission.MANAGE_CUSTOMERS, "customer receivables")
            }
            val summary = FinancialCalculator.computeSummary(
                invoices = snapshot.invoices,
                expenses = snapshot.expenses,
                products = snapshot.products,
                parties = snapshot.parties,
                paymentTransactions = snapshot.paymentTransactions
            )
            val totalDueStr = FinancialCalculator.formatInrPaise(summary.receivablesPaise)
            val topDebtors = snapshot.parties
                .filter { it.isCustomerAccount && it.currentBalancePaise > 0L }
                .sortedByDescending { it.currentBalancePaise }
                .take(4)
            val bullets = topDebtors.map {
                "${it.name}: ${FinancialCalculator.formatInrPaise(it.currentBalancePaise)}"
            }
            val spoken = if (summary.receivablesPaise <= 0L) {
                "Customers do not owe any pending balance right now."
            } else {
                "Customers currently owe you $totalDueStr." +
                    (topDebtors.firstOrNull()?.let { " Highest due is ${it.name} at ${FinancialCalculator.formatInrPaise(it.currentBalancePaise)}." } ?: "")
            }
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Receivables",
                title = "Customer Outstanding Balance",
                summaryText = spoken,
                spokenText = spoken,
                bulletPoints = bullets,
                metrics = listOf(
                    VoiceMetricChip("Total Due", FinancialCalculator.formatInrCompact(summary.receivablesPaise)),
                    VoiceMetricChip("Parties w/ Due", "${topDebtors.size}")
                ),
                quickAction = VoiceQuickActionTarget.OPEN_RECEIVABLES,
                requiredPermission = ErpPermission.MANAGE_CUSTOMERS
            )
        }

        // 5. This month's sales report / monthly revenue / P&L report
        if (("month" in q && ("report" in q || "sale" in q || "revenue" in q || "summary" in q)) ||
            ("report" in q && "sale" in q)
        ) {
            if (!checkPermission(userRole, ErpPermission.VIEW_FINANCIAL_REPORTS)) {
                return deniedResponse(cleaned, userRole, ErpPermission.VIEW_FINANCIAL_REPORTS, "the monthly sales report")
            }
            val window = FinancialReportEngine.resolvePresetWindow(
                preset = ReportDatePreset.THIS_MONTH,
                nowMillis = nowMillis
            )
            val pnl = FinancialReportEngine.computeProfitAndLoss(
                snapshot = snapshot,
                filters = ReportFilterState(accountingBasis = AccountingBasis.ACCRUAL),
                dateWindow = window,
                basis = AccountingBasis.ACCRUAL
            )
            val report = FinancialReportEngine.generateReport(
                reportType = FinancialReportType.MONTHLY_SALES,
                snapshot = snapshot,
                filters = ReportFilterState(accountingBasis = AccountingBasis.ACCRUAL),
                dateWindow = window
            )
            val netRev = FinancialCalculator.formatInrPaise(pnl.netRevenuePaise)
            val grossProfit = FinancialCalculator.formatInrPaise(pnl.grossProfitPaise)
            val netProfit = FinancialCalculator.formatInrPaise(pnl.netProfitPaise)
            val spoken = "This month's accrual sales report shows net revenue of $netRev, gross profit of $grossProfit, and net profit of $netProfit across ${report.rows.size} monthly period rows."
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Monthly Sales Report",
                title = "This Month's Sales Report",
                summaryText = spoken,
                spokenText = spoken,
                bulletPoints = listOf(
                    "Gross Revenue: ${FinancialCalculator.formatInrPaise(pnl.grossRevenuePaise)}",
                    "Sales Returns: ${FinancialCalculator.formatInrPaise(pnl.salesReturnsPaise)}",
                    "COGS: ${FinancialCalculator.formatInrPaise(pnl.costOfGoodsSoldPaise)}",
                    "Operating Expenses: ${FinancialCalculator.formatInrPaise(pnl.operatingExpensesPaise)}",
                    "Tap 'Open Financial Reports' to export PDF or CSV."
                ),
                metrics = listOf(
                    VoiceMetricChip("Net Rev", FinancialCalculator.formatInrCompact(pnl.netRevenuePaise)),
                    VoiceMetricChip("Gross Margin", String.format(Locale.US, "%.1f%%", pnl.grossMarginPercent)),
                    VoiceMetricChip("Net Profit", FinancialCalculator.formatInrCompact(pnl.netProfitPaise))
                ),
                quickAction = VoiceQuickActionTarget.OPEN_REPORTS,
                requiredPermission = ErpPermission.VIEW_FINANCIAL_REPORTS
            )
        }

        // 6. Supplier payables
        if (("supplier" in q || "vendor" in q || "payable" in q) && ("owe" in q || "due" in q || "pending" in q || "balance" in q || "payable" in q)) {
            if (!checkPermission(userRole, ErpPermission.VIEW_FINANCIAL_REPORTS) &&
                !checkPermission(userRole, ErpPermission.MANAGE_SUPPLIERS)
            ) {
                return deniedResponse(cleaned, userRole, ErpPermission.MANAGE_SUPPLIERS, "supplier payables")
            }
            val summary = FinancialCalculator.computeSummary(
                snapshot.invoices, snapshot.expenses, snapshot.products, snapshot.parties, snapshot.paymentTransactions
            )
            val dueStr = FinancialCalculator.formatInrPaise(summary.payablesPaise)
            val spoken = "Total outstanding supplier payables are $dueStr."
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Payables",
                title = "Supplier Outstanding Payables",
                summaryText = spoken,
                spokenText = spoken,
                metrics = listOf(
                    VoiceMetricChip("Payables", FinancialCalculator.formatInrCompact(summary.payablesPaise)),
                    VoiceMetricChip("Suppliers", "${summary.suppliersCount}")
                ),
                quickAction = VoiceQuickActionTarget.OPEN_PURCHASES,
                requiredPermission = ErpPermission.MANAGE_SUPPLIERS
            )
        }

        // 7. GST tax payable / ITC
        if ("gst" in q || "tax" in q || "itc" in q) {
            if (!checkPermission(userRole, ErpPermission.VIEW_FINANCIAL_REPORTS)) {
                return deniedResponse(cleaned, userRole, ErpPermission.VIEW_FINANCIAL_REPORTS, "GST summary")
            }
            val summary = FinancialCalculator.computeSummary(
                snapshot.invoices, snapshot.expenses, snapshot.products, snapshot.parties, snapshot.paymentTransactions
            )
            val spoken = "Output GST liability is ${FinancialCalculator.formatInrPaise(summary.outputGstPaise)}, input tax credit is ${FinancialCalculator.formatInrPaise(summary.inputGstCreditPaise)}, and net GST payable is ${FinancialCalculator.formatInrPaise(summary.netGstPayablePaise)}."
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "GST Summary",
                title = "GST Liability & Input Credit",
                summaryText = spoken,
                spokenText = spoken,
                metrics = listOf(
                    VoiceMetricChip("Output GST", FinancialCalculator.formatInrCompact(summary.outputGstPaise)),
                    VoiceMetricChip("ITC Credit", FinancialCalculator.formatInrCompact(summary.inputGstCreditPaise)),
                    VoiceMetricChip("Net Payable", FinancialCalculator.formatInrCompact(summary.netGstPayablePaise))
                ),
                quickAction = VoiceQuickActionTarget.OPEN_REPORTS,
                requiredPermission = ErpPermission.VIEW_FINANCIAL_REPORTS
            )
        }

        // 8. Expenses overview
        if ("expense" in q || "spend" in q || "cost" in q) {
            if (!checkPermission(userRole, ErpPermission.MANAGE_EXPENSES) &&
                !checkPermission(userRole, ErpPermission.VIEW_FINANCIAL_REPORTS)
            ) {
                return deniedResponse(cleaned, userRole, ErpPermission.MANAGE_EXPENSES, "operating expenses")
            }
            val analytics = DashboardAnalyticsEngine.compute(
                snapshot.invoices, snapshot.expenses, snapshot.products, snapshot.parties,
                DashboardDateFilter.THIS_MONTH, nowMillis = nowMillis
            )
            val expStr = FinancialCalculator.formatInrPaise(analytics.mtdExpensesPaise)
            val spoken = "Month-to-date operating expenses are $expStr (net of GST ITC)."
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Expenses",
                title = "Operating Expenses (MTD)",
                summaryText = spoken,
                spokenText = spoken,
                bulletPoints = analytics.expenseBreakdown.take(4).map {
                    "${it.category.label}: ${FinancialCalculator.formatInrPaise(it.amountPaise)} (${it.sharePercent.toInt()}%)"
                },
                metrics = listOf(
                    VoiceMetricChip("MTD OpEx", FinancialCalculator.formatInrCompact(analytics.mtdExpensesPaise)),
                    VoiceMetricChip("Today", FinancialCalculator.formatInrCompact(analytics.todayExpensesPaise))
                ),
                quickAction = VoiceQuickActionTarget.OPEN_EXPENSES,
                requiredPermission = ErpPermission.MANAGE_EXPENSES
            )
        }

        // 9. Business health / forecast
        if ("health" in q || "forecast" in q || "predict" in q) {
            if (!checkPermission(userRole, ErpPermission.VIEW_FINANCIAL_REPORTS)) {
                return deniedResponse(cleaned, userRole, ErpPermission.VIEW_FINANCIAL_REPORTS, "business health & forecasts")
            }
            val pred = LocalPredictiveEngine.analyze(snapshot, nowMillis)
            val score = pred.healthScore.overallScore
            val spoken = "Your on-device Business Health Score is $score out of 100 (${pred.healthScore.gradeLabel}). Next 30-day sales forecast is ${FinancialCalculator.formatInrCompact(pred.salesForecast.nextMonthForecast.pointEstimatePaise)}."
            return VoiceQueryResponse(
                query = cleaned,
                intentLabel = "Health & Forecast",
                title = "On-Device Business Health",
                summaryText = spoken,
                spokenText = spoken,
                metrics = listOf(
                    VoiceMetricChip("Health Score", "$score/100"),
                    VoiceMetricChip("30d Est.", FinancialCalculator.formatInrCompact(pred.salesForecast.nextMonthForecast.pointEstimatePaise))
                ),
                quickAction = VoiceQuickActionTarget.OPEN_PREDICTIVE_ANALYTICS,
                requiredPermission = ErpPermission.VIEW_FINANCIAL_REPORTS
            )
        }

        // 10. Open-ended query -> delegate to AI Analyst if role has USE_AI_ANALYST
        val canUseAi = checkPermission(userRole, ErpPermission.USE_AI_ANALYST)
        return VoiceQueryResponse(
            query = cleaned,
            intentLabel = if (canUseAi) "AI Analyst Query" else "Unrecognized Command",
            title = if (canUseAi) "Routing to Grounded AI Analyst" else "Try a Supported Question",
            summaryText = if (canUseAi) {
                "Asking VyaparOS AI Analyst using your verified financial snapshot..."
            } else {
                "Ask about today's sales, low-stock items, customer balances, or this month's sales report."
            },
            spokenText = if (canUseAi) {
                "Let me check your verified business summary for that."
            } else {
                "Try asking: show today's sales, which products are low in stock, or how much money do customers owe me."
            },
            safetyStatus = VoiceSafetyStatus.SAFE_READ_ONLY,
            shouldDelegateToAiAnalyst = canUseAi,
            requiredPermission = if (canUseAi) ErpPermission.USE_AI_ANALYST else null
        )
    }

    fun isMutatingCommand(lowerQuery: String): Boolean {
        // Explicit read/generate-report queries are read-only, never financial mutations.
        if (lowerQuery.contains("report") &&
            (lowerQuery.contains("generate") || lowerQuery.contains("show") || lowerQuery.contains("get") || lowerQuery.contains("give")) &&
            !listOf("delete", "cancel", "pay", "transfer", "post", "create invoice", "create bill", "add expense").any { it in lowerQuery }
        ) {
            return false
        }
        val words = lowerQuery.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()
        val hasVerb = MUTATION_VERBS.any { verb ->
            if (" " in verb) lowerQuery.contains(verb) else verb in words
        }
        val hasTarget = TRANSACTION_NOUNS.any { noun -> lowerQuery.contains(noun) }
        return hasVerb && hasTarget
    }

    private fun checkPermission(role: UserRole, permission: ErpPermission): Boolean =
        RolePermissionMatrix.hasPermission(role, permission)

    private fun deniedResponse(
        query: String,
        role: UserRole,
        permission: ErpPermission,
        featureLabel: String
    ): VoiceQueryResponse {
        val msg = "Your current role (${role.label}) does not have permission to access $featureLabel."
        return VoiceQueryResponse(
            query = query,
            intentLabel = "Access Restricted",
            title = "Role Authorization Required",
            summaryText = msg,
            spokenText = msg,
            bulletPoints = listOf("Required permission: ${permission.name}"),
            safetyStatus = VoiceSafetyStatus.ACCESS_DENIED,
            requiredPermission = permission
        )
    }

    private fun formatQty(millis: Long): String {
        val d = millis / 1000.0
        return if (d == d.toLong().toDouble()) "${d.toLong()}" else String.format(Locale.US, "%.1f", d)
    }
}
