package com.example.data.model

enum class ErpModuleCategory(val title: String) {
    COMMERCE("Billing, Sales & Purchases"),
    INVENTORY("Catalog & Stock Control"),
    FINANCE("Accounting, GST & Reports"),
    INTELLIGENCE("AI & Team Administration")
}

enum class ModuleReadiness(val label: String) {
    FOUNDATION_ACTIVE("Foundation Live"),
    ARCHITECTURE_READY("Schema & Rules Ready")
}

enum class ErpModuleId {
    DASHBOARD,
    BILLING_POS,
    GST_INVOICING,
    SALES_MANAGEMENT,
    PURCHASE_MANAGEMENT,
    PRODUCT_MANAGEMENT,
    INVENTORY_MANAGEMENT,
    CUSTOMER_MANAGEMENT,
    SUPPLIER_MANAGEMENT,
    EXPENSE_MANAGEMENT,
    ACCOUNTING,
    PROFIT_AND_LOSS,
    FINANCIAL_REPORTS,
    AI_BUSINESS_ANALYST,
    EMPLOYEE_MANAGEMENT,
    BUSINESS_SETTINGS
}

data class ErpModuleSpec(
    val id: ErpModuleId,
    val title: String,
    val subtitle: String,
    val category: ErpModuleCategory,
    val readiness: ModuleReadiness,
    val firestorePathPattern: String,
    val deterministicEngine: String,
    val capabilities: List<String>
)

object ErpModuleRegistry {
    val allModules: List<ErpModuleSpec> = listOf(
        ErpModuleSpec(
            id = ErpModuleId.DASHBOARD,
            title = "Dashboard",
            subtitle = "Live business KPIs, cash flow, GST summary, and AI pulse",
            category = ErpModuleCategory.COMMERCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/*",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Multi-business workspace switcher", "Deterministic P&L KPIs", "Low-stock alerts", "Offline-cached streams")
        ),
        ErpModuleSpec(
            id = ErpModuleId.BILLING_POS,
            title = "Billing & POS",
            subtitle = "Fast counter billing, UPI/cash tender, thermal receipts",
            category = ErpModuleCategory.COMMERCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/invoices",
            deterministicEngine = "GstCalculator",
            capabilities = listOf("Interactive GST sandbox in Operations Hub", "Tax-inclusive & exclusive modes", "POS receipt numbering")
        ),
        ErpModuleSpec(
            id = ErpModuleId.GST_INVOICING,
            title = "GST Invoicing",
            subtitle = "HSN/SAC tax invoices, CGST/SGST vs IGST, GSTR-ready data",
            category = ErpModuleCategory.COMMERCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/invoices",
            deterministicEngine = "GstCalculator",
            capabilities = listOf("15-digit GSTIN validation", "Intra-state vs Inter-state split", "Slab-wise cess & tax totals")
        ),
        ErpModuleSpec(
            id = ErpModuleId.SALES_MANAGEMENT,
            title = "Sales Management",
            subtitle = "Sales register, payment status tracking, credit notes",
            category = ErpModuleCategory.COMMERCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/invoices",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Draft to Paid lifecycle", "Terminal Cancelled lock", "Receivables aging")
        ),
        ErpModuleSpec(
            id = ErpModuleId.PURCHASE_MANAGEMENT,
            title = "Purchase Management",
            subtitle = "Vendor purchase bills, ITC eligibility, stock inward",
            category = ErpModuleCategory.COMMERCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/invoices",
            deterministicEngine = "GstCalculator",
            capabilities = listOf("Supplier bill entry", "Input Tax Credit tracking", "Payables reconciliation")
        ),
        ErpModuleSpec(
            id = ErpModuleId.PRODUCT_MANAGEMENT,
            title = "Product Management",
            subtitle = "SKU catalog, HSN/SAC codes, GST slabs, MRP & pricing",
            category = ErpModuleCategory.INVENTORY,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/products",
            deterministicEngine = "BusinessValidators",
            capabilities = listOf("0/5/12/18/28% GST slabs", "Integer paise pricing", "Tax-inclusive flag")
        ),
        ErpModuleSpec(
            id = ErpModuleId.INVENTORY_MANAGEMENT,
            title = "Inventory Management",
            subtitle = "Real-time stock levels, reorder alerts, valuation",
            category = ErpModuleCategory.INVENTORY,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/products",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Milli-unit precision stock", "Reorder threshold alerts", "Stock value computation")
        ),
        ErpModuleSpec(
            id = ErpModuleId.CUSTOMER_MANAGEMENT,
            title = "Customer Management",
            subtitle = "B2B/B2C customer directory, GSTIN, credit limits",
            category = ErpModuleCategory.INVENTORY,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/parties",
            deterministicEngine = "GstCalculator",
            capabilities = listOf("Party ledger balance", "Place-of-supply state code", "Credit limit guardrails")
        ),
        ErpModuleSpec(
            id = ErpModuleId.SUPPLIER_MANAGEMENT,
            title = "Supplier Management",
            subtitle = "Vendor accounts, payable balances, GST compliance",
            category = ErpModuleCategory.INVENTORY,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/parties",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Vendor GSTIN verification", "Outstanding payables", "Purchase history link")
        ),
        ErpModuleSpec(
            id = ErpModuleId.EXPENSE_MANAGEMENT,
            title = "Expense Management",
            subtitle = "Operating expenses, payment modes, GST input credit",
            category = ErpModuleCategory.FINANCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/expenses",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Categorized opex", "UPI/Cash/Bank tracking", "Input tax credit separation")
        ),
        ErpModuleSpec(
            id = ErpModuleId.ACCOUNTING,
            title = "Accounting",
            subtitle = "Double-entry journal ledger, chart of accounts, audit lock",
            category = ErpModuleCategory.FINANCE,
            readiness = ModuleReadiness.ARCHITECTURE_READY,
            firestorePathPattern = "businesses/{bizId}/ledger",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Immutable audit-safe postings", "Debit/Credit balance in paise", "Voucher cross-reference")
        ),
        ErpModuleSpec(
            id = ErpModuleId.PROFIT_AND_LOSS,
            title = "Profit & Loss",
            subtitle = "Deterministic gross margin, operating expenses, net profit",
            category = ErpModuleCategory.FINANCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/invoices & expenses",
            deterministicEngine = "FinancialCalculator",
            capabilities = listOf("Zero-AI deterministic P&L math", "Net GST liability calculation", "Indian Rupee Lakh/Crore formatting")
        ),
        ErpModuleSpec(
            id = ErpModuleId.FINANCIAL_REPORTS,
            title = "Financial Reports",
            subtitle = "GSTR-1/3B summaries, trial balance, cash flow statements",
            category = ErpModuleCategory.FINANCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/ledger & invoices",
            deterministicEngine = "GstCalculator & FinancialCalculator",
            capabilities = listOf("Tax slab aggregation", "Receivables & payables report", "Financial year period filter")
        ),
        ErpModuleSpec(
            id = ErpModuleId.AI_BUSINESS_ANALYST,
            title = "AI Business Analyst",
            subtitle = "Gemini-powered executive insights grounded in deterministic KPIs",
            category = ErpModuleCategory.INTELLIGENCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "Firebase AI Logic (App Check attested)",
            deterministicEngine = "FirebaseBusinessAiService",
            capabilities = listOf("gemini-4-hydrogen + flash-lite failover", "Streaming executive briefs", "Never fabricates accounting math")
        ),
        ErpModuleSpec(
            id = ErpModuleId.EMPLOYEE_MANAGEMENT,
            title = "Employee Management",
            subtitle = "Staff roles, payroll baseline, branch permissions",
            category = ErpModuleCategory.INTELLIGENCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}/memberships",
            deterministicEngine = "BusinessValidators",
            capabilities = listOf("6-role RBAC (Owner/Admin/Manager/Accountant/Salesperson/Inventory)", "Team invite & status control", "Firestore rule enforcement")
        ),
        ErpModuleSpec(
            id = ErpModuleId.BUSINESS_SETTINGS,
            title = "Business Settings",
            subtitle = "Multi-business profiles, GSTIN, state code, Demo Mode, sign-out",
            category = ErpModuleCategory.INTELLIGENCE,
            readiness = ModuleReadiness.FOUNDATION_ACTIVE,
            firestorePathPattern = "businesses/{bizId}",
            deterministicEngine = "BusinessValidators",
            capabilities = listOf("Strict business-level isolation", "GSTIN & state code validation", "Isolated Demo Mode toggle")
        )
    )
}
