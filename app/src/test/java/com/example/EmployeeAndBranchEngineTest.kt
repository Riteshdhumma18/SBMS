package com.example

import com.example.data.model.BranchLocation
import com.example.data.model.BusinessMembership
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.MembershipStatus
import com.example.data.model.Product
import com.example.data.model.StockTransferRecord
import com.example.data.model.StockTransferStatus
import com.example.data.model.UserRole
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.PermissionModule
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.branch.MultiBranchEngine
import com.example.domain.branch.StockTransferValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmployeeAndBranchEngineTest {

    private val branchMain = BranchLocation(
        id = "branch_main",
        name = "Mumbai HQ",
        code = "MUM-01",
        isPrimary = true,
        active = true
    )

    private val branchPune = BranchLocation(
        id = "branch_pune",
        name = "Pune Showroom",
        code = "PNQ-01",
        isPrimary = false,
        active = true
    )

    private fun buildSampleSnapshot(): WorkspaceSnapshot {
        val tv = Product(
            id = "p_tv",
            name = "LED TV 43",
            sku = "TV-43",
            purchasePricePaise = 2_000_000L,
            sellingPricePaise = 2_600_000L,
            stockQuantityMillis = 15_000L,
            reorderLevelMillis = 3_000L,
            branchStockMillis = mapOf(
                "branch_main" to 10_000L,
                "branch_pune" to 5_000L
            )
        )
        val invMain = Invoice(
            id = "inv_m",
            invoiceNumber = "SE/001",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.PAID.name,
            taxableTotalPaise = 500_000L,
            grandTotalPaise = 590_000L,
            paidAmountPaise = 590_000L,
            branchId = "branch_main",
            branchName = "Mumbai HQ"
        )
        val invPune = Invoice(
            id = "inv_p",
            invoiceNumber = "SE/002",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.PAID.name,
            taxableTotalPaise = 300_000L,
            grandTotalPaise = 354_000L,
            paidAmountPaise = 354_000L,
            branchId = "branch_pune",
            branchName = "Pune Showroom"
        )
        val expMain = Expense(
            id = "exp_m",
            title = "Mumbai Rent",
            amountPaise = 100_000L,
            branchId = "branch_main",
            branchName = "Mumbai HQ"
        )
        val expPune = Expense(
            id = "exp_p",
            title = "Pune Rent",
            amountPaise = 60_000L,
            branchId = "branch_pune",
            branchName = "Pune Showroom"
        )
        val transfer = StockTransferRecord(
            id = "trf_1",
            transferNumber = "TRF-001",
            productId = "p_tv",
            productName = "LED TV 43",
            sourceBranchId = "branch_main",
            targetBranchId = "branch_pune",
            quantityMillis = 2_000L,
            unitCostPaise = 2_000_000L,
            totalValuePaise = 4_000_000L,
            status = StockTransferStatus.COMPLETED.name
        )
        val empMain = Employee(
            id = "e1",
            fullName = "Rohan Kulkarni",
            role = "MANAGER",
            active = true,
            assignedBranchIds = listOf("branch_main"),
            allBranchesAccess = false
        )
        val empDisabled = Employee(
            id = "e2",
            fullName = "Inactive Staff",
            role = "CASHIER",
            active = false,
            assignedBranchIds = listOf("branch_pune")
        )
        return WorkspaceSnapshot(
            branches = listOf(branchMain, branchPune),
            products = listOf(tv),
            invoices = listOf(invMain, invPune),
            expenses = listOf(expMain, expPune),
            stockTransfers = listOf(transfer),
            employees = listOf(empMain, empDisabled)
        )
    }

    @Test
    fun rolePermissionMatrix_disabledMembershipGetsZeroPermissions() {
        val suspended = BusinessMembership(
            businessId = "biz_1",
            userId = "u_1",
            role = UserRole.MANAGER.name,
            status = MembershipStatus.SUSPENDED.name,
            allBranchesAccess = true,
            assignedBranchIds = listOf("branch_main")
        )
        assertTrue(RolePermissionMatrix.resolveEffectivePermissions(suspended, UserRole.MANAGER).isEmpty())
        assertFalse(RolePermissionMatrix.hasEffectivePermission(suspended, UserRole.MANAGER, ErpPermission.VIEW_SALES))
        assertFalse(RolePermissionMatrix.canAccessAllBranches(suspended, UserRole.MANAGER))
        assertFalse(RolePermissionMatrix.canAccessBranch(suspended, UserRole.MANAGER, "branch_main"))
    }

    @Test
    fun rolePermissionMatrix_granularEightModuleOverridesEnforced() {
        val customMember = BusinessMembership(
            businessId = "biz_1",
            userId = "u_2",
            role = UserRole.SALESPERSON.name,
            status = MembershipStatus.ACTIVE.name,
            permissionOverridesEnabled = true,
            grantedPermissions = listOf(
                ErpPermission.VIEW_SALES.name,
                ErpPermission.MANAGE_EXPENSES.name
            ),
            allBranchesAccess = false,
            assignedBranchIds = listOf("branch_pune")
        )

        assertTrue(RolePermissionMatrix.hasModuleAccess(customMember, UserRole.SALESPERSON, PermissionModule.SALES))
        assertTrue(RolePermissionMatrix.hasModuleAccess(customMember, UserRole.SALESPERSON, PermissionModule.EXPENSES))
        assertFalse(RolePermissionMatrix.hasModuleAccess(customMember, UserRole.SALESPERSON, PermissionModule.BILLING))
        assertFalse(RolePermissionMatrix.hasModuleAccess(customMember, UserRole.SALESPERSON, PermissionModule.BUSINESS_SETTINGS))
        assertFalse(RolePermissionMatrix.hasModuleAccess(customMember, UserRole.SALESPERSON, PermissionModule.FINANCIAL_REPORTS))
    }

    @Test
    fun multiBranchEngine_strictlyIsolatesBranchEmployeeFromOtherBranchFinancials() {
        val snapshot = buildSampleSnapshot()
        val mainOnlyManager = BusinessMembership(
            businessId = "biz_1",
            userId = "u_mgr",
            role = UserRole.MANAGER.name,
            status = MembershipStatus.ACTIVE.name,
            allBranchesAccess = false,
            assignedBranchIds = listOf("branch_main")
        )

        val scoped = MultiBranchEngine.filterSnapshotForAccess(snapshot, mainOnlyManager, UserRole.MANAGER)
        assertEquals(listOf("branch_main"), scoped.branches.map { it.id })
        assertEquals(listOf("inv_m"), scoped.invoices.map { it.id })
        assertEquals(listOf("exp_m"), scoped.expenses.map { it.id })
        assertEquals(10_000L, scoped.products.first().stockQuantityMillis)

        val report = MultiBranchEngine.buildBranchReport(snapshot, mainOnlyManager, UserRole.MANAGER)
        assertFalse(report.isConsolidatedAllBranches)
        assertNotNull(report.restrictedNotice)
        assertEquals(1, report.branches.size)
        assertEquals(500_000L, report.totalNetSalesPaise)
        assertEquals(100_000L, report.totalExpensePaise)
    }

    @Test
    fun multiBranchEngine_consolidatedReportDoesNotDoubleCountStockTransfers() {
        val snapshot = buildSampleSnapshot()
        val owner = BusinessMembership(
            businessId = "biz_1",
            userId = "u_owner",
            role = UserRole.OWNER.name,
            status = MembershipStatus.ACTIVE.name
        )

        val report = MultiBranchEngine.buildBranchReport(snapshot, owner, UserRole.OWNER)
        assertTrue(report.isConsolidatedAllBranches)
        assertNull(report.restrictedNotice)
        assertEquals(2, report.branches.size)
        // Only actual sales invoices counted (500k + 300k = 800k); 4M stock transfer excluded!
        assertEquals(800_000L, report.totalNetSalesPaise)
        assertEquals(0L, report.totalPurchasePaise)
        assertEquals(160_000L, report.totalExpensePaise)
        assertEquals(1, report.totalTransfersCount)
        assertEquals(62.5, report.salesSharePercent(report.branches.first { it.branch.id == "branch_main" }), 0.1)
    }

    @Test
    fun multiBranchEngine_validateStockTransferEnforcesAccessSameBranchAndStock() {
        val tv = buildSampleSnapshot().products.first()
        val mainOnly = BusinessMembership(
            businessId = "biz_1",
            userId = "u_inv",
            role = UserRole.INVENTORY_MANAGER.name,
            status = MembershipStatus.ACTIVE.name,
            allBranchesAccess = false,
            assignedBranchIds = listOf("branch_main")
        )

        // Valid transfer from assigned branch_main to branch_pune
        assertEquals(
            StockTransferValidation.Valid,
            MultiBranchEngine.validateStockTransfer(tv, "branch_main", "branch_pune", 5_000L, mainOnly, UserRole.INVENTORY_MANAGER)
        )
        // Blocked transfer out of unassigned branch_pune
        assertTrue(
            MultiBranchEngine.validateStockTransfer(tv, "branch_pune", "branch_main", 1_000L, mainOnly, UserRole.INVENTORY_MANAGER)
                is StockTransferValidation.Invalid
        )
        // Blocked same-branch transfer
        assertTrue(
            MultiBranchEngine.validateStockTransfer(tv, "branch_main", "branch_main", 1_000L, mainOnly, UserRole.INVENTORY_MANAGER)
                is StockTransferValidation.Invalid
        )
        // Blocked over-stock transfer
        assertTrue(
            MultiBranchEngine.validateStockTransfer(tv, "branch_main", "branch_pune", 50_000L, mainOnly, UserRole.INVENTORY_MANAGER)
                is StockTransferValidation.Invalid
        )
    }
}
