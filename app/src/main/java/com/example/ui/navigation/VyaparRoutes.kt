package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface VyaparRoute {
    @Serializable
    data object Dashboard : VyaparRoute

    @Serializable
    data class Sales(val initialFilter: String = "ALL") : VyaparRoute

    @Serializable
    data class PosBilling(val draftInvoiceId: String? = null) : VyaparRoute

    @Serializable
    data class Inventory(val initialFilter: String = "ALL") : VyaparRoute

    @Serializable
    data class SmartInventory(val initialBucket: String = "LOW_STOCK") : VyaparRoute

    @Serializable
    data object StockHistory : VyaparRoute

    @Serializable
    data object Reports : VyaparRoute

    @Serializable
    data object More : VyaparRoute

    @Serializable
    data object Expenses : VyaparRoute

    @Serializable
    data class Accounting(val initialTab: String = "TRIAL_BALANCE") : VyaparRoute

    @Serializable
    data class Purchases(val initialTab: String = "ALL") : VyaparRoute

    @Serializable
    data class PurchaseEntry(
        val mode: String = "PURCHASE_BILL",
        val convertFromPoId: String? = null,
        val preselectedSupplierId: String? = null
    ) : VyaparRoute

    @Serializable
    data class SupplierDetail(val supplierId: String) : VyaparRoute

    @Serializable
    data class Customers(val initialSegment: String = "ALL") : VyaparRoute

    @Serializable
    data class CustomerDetail(val customerId: String) : VyaparRoute

    @Serializable
    data object Parties : VyaparRoute

    @Serializable
    data object Operations : VyaparRoute

    @Serializable
    data object Modules : VyaparRoute

    @Serializable
    data object DocumentScanner : VyaparRoute

    @Serializable
    data object VoiceAssistant : VyaparRoute

    @Serializable
    data object PredictiveAnalytics : VyaparRoute

    @Serializable
    data object AiAnalyst : VyaparRoute

    @Serializable
    data object Employees : VyaparRoute

    @Serializable
    data object Branches : VyaparRoute

    @Serializable
    data object BusinessSettings : VyaparRoute

    @Serializable
    data object BusinessOnboarding : VyaparRoute
}
