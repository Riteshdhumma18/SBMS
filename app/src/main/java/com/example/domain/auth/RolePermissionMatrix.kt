package com.example.domain.auth

import com.example.data.model.BusinessMembership
import com.example.data.model.MembershipStatus
import com.example.data.model.UserRole

enum class ErpPermission {
    VIEW_DASHBOARD,
    EDIT_BUSINESS_SETTINGS,
    MANAGE_TEAM_MEMBERS,
    DELETE_BUSINESS,
    MANAGE_PRODUCTS,
    MANAGE_INVENTORY,
    CREATE_SALES_INVOICE,
    CREATE_PURCHASE_BILL,
    MANAGE_CUSTOMERS,
    MANAGE_SUPPLIERS,
    MANAGE_EXPENSES,
    MANAGE_ACCOUNTING_LEDGER,
    VIEW_FINANCIAL_REPORTS,
    USE_AI_ANALYST,
    VIEW_SALES,
    VIEW_ALL_BRANCHES
}

/**
 * The 8 granular business permission domains configurable per employee.
 */
enum class PermissionModule(
    val label: String,
    val description: String,
    val mappedPermissions: Set<ErpPermission>
) {
    BILLING(
        label = "Billing",
        description = "POS checkout, create GST invoices, receipts & collect payments",
        mappedPermissions = setOf(ErpPermission.CREATE_SALES_INVOICE)
    ),
    SALES(
        label = "Sales",
        description = "View sales history, invoice records, returns & credit notes",
        mappedPermissions = setOf(ErpPermission.VIEW_SALES, ErpPermission.VIEW_DASHBOARD)
    ),
    INVENTORY(
        label = "Inventory",
        description = "Manage products, stock counts, adjustments & inter-branch transfers",
        mappedPermissions = setOf(ErpPermission.MANAGE_PRODUCTS, ErpPermission.MANAGE_INVENTORY)
    ),
    PURCHASES(
        label = "Purchases",
        description = "Manage suppliers, purchase orders, bills & input tax records",
        mappedPermissions = setOf(ErpPermission.CREATE_PURCHASE_BILL, ErpPermission.MANAGE_SUPPLIERS)
    ),
    EXPENSES(
        label = "Expenses",
        description = "Record operating expenses, scan receipts & manage categories",
        mappedPermissions = setOf(ErpPermission.MANAGE_EXPENSES)
    ),
    FINANCIAL_REPORTS(
        label = "Financial Reports",
        description = "Access Profit & Loss, accounting ledger, GST summaries & exports",
        mappedPermissions = setOf(ErpPermission.VIEW_FINANCIAL_REPORTS, ErpPermission.MANAGE_ACCOUNTING_LEDGER)
    ),
    CUSTOMERS(
        label = "Customer Information",
        description = "View and edit customer profiles, CRM notes & receivables",
        mappedPermissions = setOf(ErpPermission.MANAGE_CUSTOMERS)
    ),
    BUSINESS_SETTINGS(
        label = "Business Settings",
        description = "Edit company profile, FY settings, branches & team permissions",
        mappedPermissions = setOf(ErpPermission.EDIT_BUSINESS_SETTINGS, ErpPermission.MANAGE_TEAM_MEMBERS)
    );

    companion object {
        fun fromRaw(raw: String?): PermissionModule? =
            entries.firstOrNull { it.name == raw }

        fun defaultModulesFor(role: UserRole): Set<PermissionModule> {
            val perms = RolePermissionMatrix.permissionsFor(role)
            return entries.filter { mod -> mod.mappedPermissions.any { it in perms } }.toSet()
        }
    }
}

/**
 * Deterministic Role-Based Access Control matrix mirroring firestore.rules permissions,
 * with per-employee granular module overrides and strict multi-branch scoping.
 */
object RolePermissionMatrix {
    private val matrix: Map<UserRole, Set<ErpPermission>> = mapOf(
        UserRole.OWNER to ErpPermission.entries.toSet(),
        UserRole.ADMIN to (ErpPermission.entries.toSet() - ErpPermission.DELETE_BUSINESS),
        UserRole.MANAGER to setOf(
            ErpPermission.VIEW_DASHBOARD,
            ErpPermission.VIEW_SALES,
            ErpPermission.MANAGE_PRODUCTS,
            ErpPermission.MANAGE_INVENTORY,
            ErpPermission.CREATE_SALES_INVOICE,
            ErpPermission.CREATE_PURCHASE_BILL,
            ErpPermission.MANAGE_CUSTOMERS,
            ErpPermission.MANAGE_SUPPLIERS,
            ErpPermission.MANAGE_EXPENSES,
            ErpPermission.VIEW_FINANCIAL_REPORTS,
            ErpPermission.USE_AI_ANALYST
        ),
        UserRole.ACCOUNTANT to setOf(
            ErpPermission.VIEW_DASHBOARD,
            ErpPermission.VIEW_SALES,
            ErpPermission.CREATE_SALES_INVOICE,
            ErpPermission.CREATE_PURCHASE_BILL,
            ErpPermission.MANAGE_EXPENSES,
            ErpPermission.MANAGE_ACCOUNTING_LEDGER,
            ErpPermission.VIEW_FINANCIAL_REPORTS,
            ErpPermission.USE_AI_ANALYST
        ),
        UserRole.SALESPERSON to setOf(
            ErpPermission.VIEW_DASHBOARD,
            ErpPermission.VIEW_SALES,
            ErpPermission.CREATE_SALES_INVOICE,
            ErpPermission.MANAGE_CUSTOMERS
        ),
        UserRole.INVENTORY_MANAGER to setOf(
            ErpPermission.VIEW_DASHBOARD,
            ErpPermission.MANAGE_PRODUCTS,
            ErpPermission.MANAGE_INVENTORY,
            ErpPermission.CREATE_PURCHASE_BILL,
            ErpPermission.MANAGE_SUPPLIERS
        )
    )

    fun hasPermission(role: UserRole, permission: ErpPermission): Boolean =
        matrix[role]?.contains(permission) == true

    fun permissionsFor(role: UserRole): Set<ErpPermission> =
        matrix[role].orEmpty()

    /**
     * Resolves the effective permission set for a signed-in member.
     * Disabled/suspended members receive zero permissions.
     * Owners always receive full permissions.
     */
    fun resolveEffectivePermissions(
        membership: BusinessMembership?,
        role: UserRole
    ): Set<ErpPermission> {
        if (role == UserRole.OWNER) return ErpPermission.entries.toSet()
        if (membership != null && membership.parsedStatus == MembershipStatus.SUSPENDED) {
            return emptySet()
        }
        val base = if (membership != null && membership.permissionOverridesEnabled) {
            buildSet {
                membership.grantedPermissions.forEach { raw ->
                    PermissionModule.fromRaw(raw)?.let { addAll(it.mappedPermissions) }
                    ErpPermission.entries.firstOrNull { it.name == raw }?.let { add(it) }
                }
            }
        } else {
            permissionsFor(role)
        }
        val withBranchScope = if (canAccessAllBranches(membership, role)) {
            base + ErpPermission.VIEW_ALL_BRANCHES
        } else {
            base - ErpPermission.VIEW_ALL_BRANCHES
        }
        return withBranchScope - ErpPermission.DELETE_BUSINESS
    }

    fun hasEffectivePermission(
        membership: BusinessMembership?,
        role: UserRole,
        permission: ErpPermission
    ): Boolean = permission in resolveEffectivePermissions(membership, role)

    fun hasModuleAccess(
        membership: BusinessMembership?,
        role: UserRole,
        module: PermissionModule
    ): Boolean {
        val effective = resolveEffectivePermissions(membership, role)
        return module.mappedPermissions.any { it in effective }
    }

    /**
     * Strict multi-branch access control:
     * Only OWNER/ADMIN (unless explicitly restricted) or members with explicit
     * [BusinessMembership.allBranchesAccess] == true receive consolidated all-branch financial access.
     * A branch employee MUST NOT automatically receive access to every branch's financial data.
     */
    fun canAccessAllBranches(
        membership: BusinessMembership?,
        role: UserRole
    ): Boolean {
        if (role == UserRole.OWNER) return true
        if (membership != null && membership.parsedStatus == MembershipStatus.SUSPENDED) return false
        if (membership == null) return role == UserRole.ADMIN
        if (role == UserRole.ADMIN && membership.assignedBranchIds.isEmpty()) return true
        return membership.allBranchesAccess
    }

    fun canAccessBranch(
        membership: BusinessMembership?,
        role: UserRole,
        branchId: String
    ): Boolean {
        if (canAccessAllBranches(membership, role)) return true
        if (membership == null) return false
        if (membership.parsedStatus == MembershipStatus.SUSPENDED) return false
        return branchId in membership.assignedBranchIds
    }

    fun accessibleBranchIds(
        membership: BusinessMembership?,
        role: UserRole,
        allBranchIds: List<String>
    ): Set<String> {
        if (canAccessAllBranches(membership, role)) return allBranchIds.toSet()
        if (membership == null || membership.parsedStatus == MembershipStatus.SUSPENDED) return emptySet()
        val assigned = membership.assignedBranchIds.toSet()
        return allBranchIds.filter { it in assigned }.toSet()
    }
}
