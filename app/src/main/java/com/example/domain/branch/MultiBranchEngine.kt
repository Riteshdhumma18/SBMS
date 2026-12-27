package com.example.domain.branch

import com.example.data.model.BranchLocation
import com.example.data.model.BusinessMembership
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Product
import com.example.data.model.StockTransferRecord
import com.example.data.model.UserRole
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import java.math.BigDecimal
import java.math.RoundingMode

data class BranchSummaryMetrics(
    val branch: BranchLocation,
    val skuCount: Int = 0,
    val totalStockUnitsMillis: Long = 0L,
    val inventoryValuationPaise: Long = 0L,
    val lowStockCount: Int = 0,
    val salesCount: Int = 0,
    val salesRevenuePaise: Long = 0L,
    val salesReturnsPaise: Long = 0L,
    val purchaseCount: Int = 0,
    val purchaseTotalPaise: Long = 0L,
    val expenseTotalPaise: Long = 0L,
    val activeEmployeeCount: Int = 0,
    val incomingTransfersCount: Int = 0,
    val outgoingTransfersCount: Int = 0
) {
    val netSalesPaise: Long get() = (salesRevenuePaise - salesReturnsPaise).coerceAtLeast(0L)
    val netContributionPaise: Long get() = netSalesPaise - purchaseTotalPaise - expenseTotalPaise
}

data class ConsolidatedBranchReport(
    val branches: List<BranchSummaryMetrics> = emptyList(),
    val isConsolidatedAllBranches: Boolean = true,
    val restrictedNotice: String? = null,
    val totalSkuCount: Int = 0,
    val totalInventoryValuationPaise: Long = 0L,
    val totalSalesRevenuePaise: Long = 0L,
    val totalSalesReturnsPaise: Long = 0L,
    val totalPurchasePaise: Long = 0L,
    val totalExpensePaise: Long = 0L,
    val totalActiveEmployees: Int = 0,
    val totalTransfersCount: Int = 0
) {
    val totalNetSalesPaise: Long get() = (totalSalesRevenuePaise - totalSalesReturnsPaise).coerceAtLeast(0L)
    val totalNetContributionPaise: Long get() = totalNetSalesPaise - totalPurchasePaise - totalExpensePaise

    fun salesSharePercent(branch: BranchSummaryMetrics): Double {
        if (totalNetSalesPaise <= 0L) return 0.0
        return BigDecimal(branch.netSalesPaise)
            .multiply(BigDecimal(100))
            .divide(BigDecimal(totalNetSalesPaise), 1, RoundingMode.HALF_UP)
            .toDouble()
    }
}

sealed interface StockTransferValidation {
    data object Valid : StockTransferValidation
    data class Invalid(val reason: String) : StockTransferValidation
}

/**
 * Deterministic multi-branch analytics, access-scoping, and inter-branch stock transfer validator.
 *
 * Guarantees:
 * - Inter-branch stock transfers NEVER inflate sales revenue, COGS, purchases, or expenses.
 * - Legacy records without an explicit branchId map deterministically to [BranchLocation.DEFAULT_MAIN_BRANCH_ID].
 * - Branch-restricted employees are strictly scoped to their assigned branches; they never receive
 *   other branches' financial summaries or records.
 */
object MultiBranchEngine {
    private val SALES_TYPES = setOf(
        InvoiceType.TAX_INVOICE,
        InvoiceType.BILL_OF_SUPPLY,
        InvoiceType.POS_RECEIPT
    )

    fun effectiveBranchId(invoice: Invoice): String =
        invoice.branchId?.takeIf { it.isNotBlank() } ?: BranchLocation.DEFAULT_MAIN_BRANCH_ID

    fun effectiveBranchId(expense: Expense): String =
        expense.branchId?.takeIf { it.isNotBlank() } ?: BranchLocation.DEFAULT_MAIN_BRANCH_ID

    fun effectiveBranches(snapshot: WorkspaceSnapshot): List<BranchLocation> {
        val active = snapshot.branches.filter { it.active }
        return if (active.isNotEmpty()) {
            active.sortedByDescending { it.isPrimary }
        } else {
            listOf(BranchLocation.defaultMainBranch())
        }
    }

    /**
     * Filters a WorkspaceSnapshot so that branch-restricted employees only see records
     * belonging to their assigned branch(es). Owners/Admins and members with explicit
     * [BusinessMembership.allBranchesAccess] == true see all branches (or [selectedBranchId] if narrowed).
     */
    fun filterSnapshotForAccess(
        snapshot: WorkspaceSnapshot,
        membership: BusinessMembership?,
        role: UserRole,
        selectedBranchId: String? = null
    ): WorkspaceSnapshot {
        val allBranches = effectiveBranches(snapshot)
        val hasAllAccess = RolePermissionMatrix.canAccessAllBranches(membership, role)
        val allowedIds: Set<String> = if (hasAllAccess) {
            if (!selectedBranchId.isNullOrBlank()) setOf(selectedBranchId)
            else allBranches.map { it.id }.toSet()
        } else {
            val assigned = RolePermissionMatrix.accessibleBranchIds(
                membership = membership,
                role = role,
                allBranchIds = allBranches.map { it.id }
            )
            if (!selectedBranchId.isNullOrBlank() && selectedBranchId in assigned) {
                setOf(selectedBranchId)
            } else {
                assigned
            }
        }

        if (hasAllAccess && selectedBranchId.isNullOrBlank()) return snapshot

        return snapshot.copy(
            branches = allBranches.filter { it.id in allowedIds },
            invoices = snapshot.invoices.filter { effectiveBranchId(it) in allowedIds },
            expenses = snapshot.expenses.filter { effectiveBranchId(it) in allowedIds },
            stockMovements = snapshot.stockMovements.filter {
                it.branchId in allowedIds || (it.counterpartyBranchId != null && it.counterpartyBranchId in allowedIds)
            },
            stockTransfers = snapshot.stockTransfers.filter {
                it.sourceBranchId in allowedIds || it.targetBranchId in allowedIds
            },
            employees = snapshot.employees.filter { emp ->
                emp.allBranchesAccess || emp.effectiveBranchIds.any { it in allowedIds }
            },
            products = snapshot.products.map { product ->
                val scopedMap = product.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID)
                    .filterKeys { it in allowedIds }
                product.copy(
                    branchStockMillis = scopedMap,
                    stockQuantityMillis = scopedMap.values.sum()
                )
            }
        )
    }

    /**
     * Generates branch-level metrics and consolidated business totals strictly scoped
     * to the caller's authorized branches.
     */
    fun buildBranchReport(
        snapshot: WorkspaceSnapshot,
        membership: BusinessMembership?,
        role: UserRole
    ): ConsolidatedBranchReport {
        val allBranches = effectiveBranches(snapshot)
        val hasAllAccess = RolePermissionMatrix.canAccessAllBranches(membership, role)
        val allowedIds = if (hasAllAccess) {
            allBranches.map { it.id }.toSet()
        } else {
            RolePermissionMatrix.accessibleBranchIds(membership, role, allBranches.map { it.id })
        }

        val visibleBranches = allBranches.filter { it.id in allowedIds }
        val activeProducts = snapshot.products.filter { !it.archived }
        val finalizedInvoices = snapshot.invoices.filter {
            it.parsedStatus != InvoiceStatus.DRAFT &&
                it.parsedStatus != InvoiceStatus.CANCELLED &&
                it.parsedType != InvoiceType.PURCHASE_ORDER
        }
        val activeExpenses = snapshot.expenses.filter { !it.isReversed }

        val metricsList = visibleBranches.map { branch ->
            val bid = branch.id
            var skuCount = 0
            var totalUnits = 0L
            var totalValuation = 0L
            var lowStock = 0

            activeProducts.forEach { product ->
                val qty = product.stockForBranch(bid)
                if (qty > 0L) {
                    skuCount++
                    totalUnits += qty
                    totalValuation += qtyTimesUnitPaise(qty, product.purchasePricePaise)
                }
                if (product.reorderLevelMillis > 0L && qty <= product.reorderLevelMillis) {
                    lowStock++
                }
            }

            val branchInvoices = finalizedInvoices.filter { effectiveBranchId(it) == bid }
            val salesInvoices = branchInvoices.filter { it.parsedType in SALES_TYPES }
            val creditNotes = branchInvoices.filter { it.parsedType == InvoiceType.CREDIT_NOTE }
            val purchaseBills = branchInvoices.filter { it.parsedType == InvoiceType.PURCHASE_BILL }
            val debitNotes = branchInvoices.filter { it.parsedType == InvoiceType.DEBIT_NOTE }

            val branchExpenses = activeExpenses.filter { effectiveBranchId(it) == bid }
            val activeStaffCount = snapshot.employees.count { emp ->
                emp.active && (bid in emp.effectiveBranchIds || (emp.effectiveBranchIds.isEmpty() && branch.isPrimary))
            }
            val transfersIn = snapshot.stockTransfers.count { it.targetBranchId == bid }
            val transfersOut = snapshot.stockTransfers.count { it.sourceBranchId == bid }

            BranchSummaryMetrics(
                branch = branch,
                skuCount = skuCount,
                totalStockUnitsMillis = totalUnits,
                inventoryValuationPaise = totalValuation,
                lowStockCount = lowStock,
                salesCount = salesInvoices.size,
                salesRevenuePaise = salesInvoices.sumOf { it.taxableTotalPaise.coerceAtLeast(0L) },
                salesReturnsPaise = creditNotes.sumOf { it.taxableTotalPaise.coerceAtLeast(0L) },
                purchaseCount = purchaseBills.size,
                purchaseTotalPaise = (purchaseBills.sumOf { it.taxableTotalPaise.coerceAtLeast(0L) } -
                    debitNotes.sumOf { it.taxableTotalPaise.coerceAtLeast(0L) }).coerceAtLeast(0L),
                expenseTotalPaise = branchExpenses.sumOf { it.amountPaise.coerceAtLeast(0L) },
                activeEmployeeCount = activeStaffCount,
                incomingTransfersCount = transfersIn,
                outgoingTransfersCount = transfersOut
            )
        }

        val restrictionMsg = if (hasAllAccess) {
            null
        } else if (visibleBranches.isEmpty()) {
            "No branches assigned to your account yet. Contact the business owner for branch access."
        } else {
            "Branch-scoped access: showing ${visibleBranches.size} assigned ${if (visibleBranches.size == 1) "branch" else "branches"}. Other branches' financial data is hidden."
        }

        val visibleTransferCount = snapshot.stockTransfers.count {
            it.sourceBranchId in allowedIds || it.targetBranchId in allowedIds
        }

        return ConsolidatedBranchReport(
            branches = metricsList,
            isConsolidatedAllBranches = hasAllAccess,
            restrictedNotice = restrictionMsg,
            totalSkuCount = activeProducts.count { p -> allowedIds.any { p.stockForBranch(it) > 0L } },
            totalInventoryValuationPaise = metricsList.sumOf { it.inventoryValuationPaise },
            totalSalesRevenuePaise = metricsList.sumOf { it.salesRevenuePaise },
            totalSalesReturnsPaise = metricsList.sumOf { it.salesReturnsPaise },
            totalPurchasePaise = metricsList.sumOf { it.purchaseTotalPaise },
            totalExpensePaise = metricsList.sumOf { it.expenseTotalPaise },
            totalActiveEmployees = snapshot.employees.count { emp ->
                emp.active && (hasAllAccess || emp.effectiveBranchIds.any { it in allowedIds })
            },
            totalTransfersCount = visibleTransferCount
        )
    }

    fun validateStockTransfer(
        product: Product,
        sourceBranchId: String,
        targetBranchId: String,
        quantityMillis: Long,
        membership: BusinessMembership?,
        role: UserRole
    ): StockTransferValidation {
        if (!RolePermissionMatrix.hasEffectivePermission(membership, role, ErpPermission.MANAGE_INVENTORY)) {
            return StockTransferValidation.Invalid("Inventory permission is required to transfer stock.")
        }
        if (!RolePermissionMatrix.canAccessBranch(membership, role, sourceBranchId)) {
            return StockTransferValidation.Invalid("You do not have access to transfer stock out of the selected source branch.")
        }
        if (sourceBranchId.isBlank() || targetBranchId.isBlank()) {
            return StockTransferValidation.Invalid("Select both source and destination branches.")
        }
        if (sourceBranchId == targetBranchId) {
            return StockTransferValidation.Invalid("Source and destination branches must be different.")
        }
        if (quantityMillis <= 0L) {
            return StockTransferValidation.Invalid("Transfer quantity must be greater than zero.")
        }
        val available = product.stockForBranch(sourceBranchId)
        if (available < quantityMillis) {
            val availStr = BigDecimal(available).divide(BigDecimal(1000), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            return StockTransferValidation.Invalid("Insufficient stock at source branch ($availStr ${product.unit} available).")
        }
        return StockTransferValidation.Valid
    }

    private fun qtyTimesUnitPaise(qtyMillis: Long, unitPaise: Long): Long {
        if (qtyMillis <= 0L || unitPaise <= 0L) return 0L
        return BigDecimal(qtyMillis)
            .multiply(BigDecimal(unitPaise))
            .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }
}
