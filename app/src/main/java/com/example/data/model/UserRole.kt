package com.example.data.model

enum class UserRole(val label: String, val summary: String) {
    OWNER("Owner", "Full business ownership, billing, RBAC & deletion"),
    ADMIN("Admin", "Manage settings, team roles, accounting & operations"),
    MANAGER("Manager", "Oversee billing, purchases, inventory & expenses"),
    ACCOUNTANT("Accountant", "Manage GST invoices, expenses, ledger & P&L"),
    SALESPERSON("Salesperson", "Create POS bills, invoices & customer records"),
    INVENTORY_MANAGER("Inventory Manager", "Manage products, stock, suppliers & purchases");

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: SALESPERSON
    }
}

enum class MembershipStatus(val label: String) {
    ACTIVE("Active"),
    INVITED("Invited"),
    SUSPENDED("Suspended");

    companion object {
        fun fromRaw(raw: String?): MembershipStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}
