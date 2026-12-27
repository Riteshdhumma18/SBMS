package com.example.domain.crm

import com.example.data.model.CustomerNote
import com.example.data.model.Invoice
import com.example.data.model.InvoiceAuditLog
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentTransaction
import java.util.Locale
import kotlin.math.max

enum class CustomerSegment(val label: String, val shortLabel: String) {
    NEW("New Customers", "New"),
    REGULAR("Regular Customers", "Regular"),
    HIGH_VALUE("High-Value", "High-Value"),
    INACTIVE("Inactive (60d+)", "Inactive"),
    OUTSTANDING("Outstanding Due", "Due")
}

data class FrequentProductMetric(
    val productId: String,
    val productName: String,
    val sku: String = "",
    val unit: String = "PCS",
    val totalQuantityMillis: Long = 0L,
    val orderCount: Int = 0,
    val totalSpendPaise: Long = 0L
)

enum class CustomerTxKind {
    SALE_INVOICE,
    CREDIT_NOTE,
    DRAFT_QUOTE,
    PAYMENT,
    AUDIT
}

data class CustomerTransactionItem(
    val id: String,
    val kind: CustomerTxKind,
    val title: String,
    val subtitle: String,
    val amountPaise: Long,
    val isPositiveForCustomerBalance: Boolean,
    val dateMillis: Long,
    val statusLabel: String,
    val invoiceRef: Invoice? = null
)

data class CustomerProfileMetrics(
    val businessId: String,
    val customer: Party,
    val totalPurchasesPaise: Long = 0L,
    val totalReturnsPaise: Long = 0L,
    val netPurchasesPaise: Long = 0L,
    val totalPaymentsPaise: Long = 0L,
    val computedOutstandingPaise: Long = 0L,
    val effectiveOutstandingPaise: Long = 0L,
    val openInvoicesCount: Int = 0,
    val finalizedOrdersCount: Int = 0,
    val draftOrdersCount: Int = 0,
    val averageOrderValuePaise: Long = 0L,
    val lastPurchaseDateMillis: Long? = null,
    val daysSinceLastPurchase: Long? = null,
    val ordersPerMonth: Double = 0.0,
    val purchaseFrequencyLabel: String = "No orders",
    val frequentProducts: List<FrequentProductMetric> = emptyList(),
    val openInvoices: List<Invoice> = emptyList(),
    val notes: List<CustomerNote> = emptyList(),
    val segments: Set<CustomerSegment> = emptySet(),
    val transactions: List<CustomerTransactionItem> = emptyList()
)

data class CustomerCrmSummary(
    val businessId: String = "",
    val totalCustomers: Int = 0,
    val archivedCustomers: Int = 0,
    val totalOutstandingPaise: Long = 0L,
    val segmentCounts: Map<CustomerSegment, Int> = emptyMap(),
    val availableGroups: List<String> = emptyList(),
    val availableCategories: List<String> = emptyList()
)

/**
 * Strictly business-scoped, PII-minimized snapshot contract for future AI customer pattern analysis.
 */
data class CustomerPatternRecord(
    val customerId: String,
    val customerCategory: String,
    val customerGroup: String,
    val netPurchasesPaise: Long,
    val outstandingPaise: Long,
    val finalizedOrdersCount: Int,
    val ordersPerMonth: Double,
    val daysSinceLastPurchase: Long?,
    val segments: List<String>,
    val topProductNames: List<String>
)

data class CustomerPatternSnapshot(
    val businessId: String,
    val generatedAtMillis: Long,
    val segmentCounts: Map<String, Int>,
    val totalActiveCustomers: Int,
    val totalNetPurchasesPaise: Long,
    val totalOutstandingPaise: Long,
    val customerRecords: List<CustomerPatternRecord>
)

/**
 * Port interface for a future AI service to analyze one business's customer purchasing patterns.
 * Implementations MUST reject cross-business snapshots (`snapshot.businessId != businessId`).
 */
interface CustomerPatternInsightsPort {
    suspend fun analyzeCustomerPatterns(
        businessId: String,
        snapshot: CustomerPatternSnapshot
    ): Result<String>
}

object CustomerCrmEngine {
    const val DAY_MS: Long = 86_400_000L
    const val NEW_CUSTOMER_WINDOW_DAYS: Long = 30L
    const val REGULAR_WINDOW_DAYS: Long = 60L
    const val INACTIVE_WINDOW_DAYS: Long = 60L
    const val HIGH_VALUE_THRESHOLD_PAISE: Long = 5_000_000L // ₹50,000

    private val finalizedSaleTypes = setOf(
        InvoiceType.TAX_INVOICE,
        InvoiceType.BILL_OF_SUPPLY,
        InvoiceType.POS_RECEIPT
    )

    private val finalizedStatuses = setOf(
        InvoiceStatus.ISSUED,
        InvoiceStatus.PARTIALLY_PAID,
        InvoiceStatus.PAID
    )

    fun computeCustomerMetrics(
        businessId: String,
        customer: Party,
        invoices: List<Invoice>,
        paymentTransactions: List<PaymentTransaction>,
        auditLogs: List<InvoiceAuditLog>,
        customerNotes: List<CustomerNote>,
        nowMillis: Long = System.currentTimeMillis()
    ): CustomerProfileMetrics {
        require(businessId.isNotBlank()) { "Business ID must not be blank." }
        if (customer.businessId.isNotBlank() && customer.businessId != businessId) {
            throw IllegalArgumentException(
                "Cross-business customer access denied for customer '${customer.id}'."
            )
        }

        // Strict single-business isolation on every linked record
        val scopedInvoices = invoices.filter {
            (it.businessId.isBlank() || it.businessId == businessId) &&
                it.partyId == customer.id
        }
        val scopedInvoiceIds = scopedInvoices.map { it.id }.filter { it.isNotBlank() }.toSet()

        val finalizedSales = scopedInvoices.filter {
            it.parsedType in finalizedSaleTypes && it.parsedStatus in finalizedStatuses
        }
        val creditNotes = scopedInvoices.filter {
            it.parsedType == InvoiceType.CREDIT_NOTE && it.parsedStatus != InvoiceStatus.CANCELLED
        }
        val draftSales = scopedInvoices.filter {
            it.parsedType in finalizedSaleTypes && it.parsedStatus == InvoiceStatus.DRAFT
        }

        val totalPurchasesPaise = finalizedSales.sumOf { it.grandTotalPaise }
        val totalReturnsPaise = creditNotes.sumOf { it.grandTotalPaise }
        val netPurchasesPaise = (totalPurchasesPaise - totalReturnsPaise).coerceAtLeast(0L)

        val scopedPayments = paymentTransactions.filter {
            (it.businessId.isBlank() || it.businessId == businessId) &&
                it.parsedDirection == PaymentDirection.INFLOW &&
                (it.partyId == customer.id || (it.invoiceId.isNotBlank() && it.invoiceId in scopedInvoiceIds))
        }

        val paymentsFromLedgerPaise = scopedPayments.sumOf { it.amountPaise }
        val paymentsFromInvoicesPaise = finalizedSales.sumOf { it.paidAmountPaise.coerceAtMost(it.grandTotalPaise) }
        val totalPaymentsPaise = max(paymentsFromLedgerPaise, paymentsFromInvoicesPaise)

        val openInvoices = finalizedSales
            .filter { it.outstandingPaise > 0L }
            .sortedByDescending { it.effectiveDateMillis }

        val computedOutstandingPaise = openInvoices.sumOf { it.outstandingPaise }
        val effectiveOutstandingPaise = if (finalizedSales.isEmpty()) {
            customer.currentBalancePaise.coerceAtLeast(0L)
        } else {
            computedOutstandingPaise.coerceAtLeast(0L)
        }

        val finalizedOrdersCount = finalizedSales.size
        val averageOrderValuePaise = if (finalizedOrdersCount > 0) {
            totalPurchasesPaise / finalizedOrdersCount
        } else {
            0L
        }

        val lastPurchaseDateMillis = finalizedSales.maxOfOrNull { it.effectiveDateMillis }
        val firstPurchaseDateMillis = finalizedSales.minOfOrNull { it.effectiveDateMillis }
        val daysSinceLastPurchase = lastPurchaseDateMillis?.let {
            ((nowMillis - it) / DAY_MS).coerceAtLeast(0L)
        }

        val registrationMillis = customer.effectiveRegistrationDateMillis
        val anchorStartMillis = listOfNotNull(
            registrationMillis.takeIf { it > 0L },
            firstPurchaseDateMillis?.takeIf { it > 0L }
        ).minOrNull() ?: nowMillis
        val tenureDays = ((nowMillis - anchorStartMillis) / DAY_MS).coerceAtLeast(1L)

        val ordersPerMonth = if (finalizedOrdersCount > 0) {
            val effectiveMonths = (tenureDays.toDouble() / 30.0).coerceAtLeast(1.0)
            finalizedOrdersCount.toDouble() / effectiveMonths
        } else {
            0.0
        }

        val purchaseFrequencyLabel = formatFrequencyLabel(
            ordersCount = finalizedOrdersCount,
            tenureDays = tenureDays,
            ordersPerMonth = ordersPerMonth
        )

        val frequentProducts = aggregateFrequentProducts(finalizedSales)

        val scopedNotes = customerNotes
            .filter {
                (it.businessId.isBlank() || it.businessId == businessId) &&
                    it.customerId == customer.id
            }
            .sortedByDescending { it.effectiveDateMillis }

        val recentOrdersCount = finalizedSales.count { inv ->
            val ageDays = ((nowMillis - inv.effectiveDateMillis) / DAY_MS).coerceAtLeast(0L)
            ageDays <= REGULAR_WINDOW_DAYS
        }

        val segments = classifySegments(
            registrationMillis = registrationMillis.takeIf { it > 0L } ?: anchorStartMillis,
            finalizedOrdersCount = finalizedOrdersCount,
            recentOrdersCount = recentOrdersCount,
            netPurchasesPaise = netPurchasesPaise,
            daysSinceLastPurchase = daysSinceLastPurchase,
            effectiveOutstandingPaise = effectiveOutstandingPaise,
            nowMillis = nowMillis
        )

        val transactions = buildTransactionTimeline(
            sales = finalizedSales,
            creditNotes = creditNotes,
            drafts = draftSales,
            payments = scopedPayments,
            auditLogs = auditLogs.filter {
                (it.businessId.isBlank() || it.businessId == businessId) &&
                    it.invoiceId in scopedInvoiceIds
            }
        )

        return CustomerProfileMetrics(
            businessId = businessId,
            customer = customer,
            totalPurchasesPaise = totalPurchasesPaise,
            totalReturnsPaise = totalReturnsPaise,
            netPurchasesPaise = netPurchasesPaise,
            totalPaymentsPaise = totalPaymentsPaise,
            computedOutstandingPaise = computedOutstandingPaise,
            effectiveOutstandingPaise = effectiveOutstandingPaise,
            openInvoicesCount = openInvoices.size,
            finalizedOrdersCount = finalizedOrdersCount,
            draftOrdersCount = draftSales.size,
            averageOrderValuePaise = averageOrderValuePaise,
            lastPurchaseDateMillis = lastPurchaseDateMillis,
            daysSinceLastPurchase = daysSinceLastPurchase,
            ordersPerMonth = ordersPerMonth,
            purchaseFrequencyLabel = purchaseFrequencyLabel,
            frequentProducts = frequentProducts,
            openInvoices = openInvoices,
            notes = scopedNotes,
            segments = segments,
            transactions = transactions
        )
    }

    fun computeAllCustomerMetrics(
        businessId: String,
        parties: List<Party>,
        invoices: List<Invoice>,
        paymentTransactions: List<PaymentTransaction>,
        auditLogs: List<InvoiceAuditLog>,
        customerNotes: List<CustomerNote>,
        includeArchived: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CustomerProfileMetrics> {
        require(businessId.isNotBlank()) { "Business ID must not be blank." }
        return parties
            .asSequence()
            .filter { it.businessId.isBlank() || it.businessId == businessId }
            .filter { it.isCustomerAccount }
            .filter { includeArchived || !it.archived }
            .map { customer ->
                computeCustomerMetrics(
                    businessId = businessId,
                    customer = customer,
                    invoices = invoices,
                    paymentTransactions = paymentTransactions,
                    auditLogs = auditLogs,
                    customerNotes = customerNotes,
                    nowMillis = nowMillis
                )
            }
            .sortedWith(
                compareBy<CustomerProfileMetrics> { it.customer.archived }
                    .thenByDescending { it.effectiveOutstandingPaise }
                    .thenByDescending { it.netPurchasesPaise }
                    .thenBy { it.customer.name.lowercase(Locale.ROOT) }
            )
            .toList()
    }

    fun computeCrmSummary(
        businessId: String,
        allMetrics: List<CustomerProfileMetrics>
    ): CustomerCrmSummary {
        val scoped = allMetrics.filter { it.businessId == businessId }
        val active = scoped.filter { !it.customer.archived }
        val archivedCount = scoped.count { it.customer.archived }
        val counts = CustomerSegment.entries.associateWith { segment ->
            active.count { segment in it.segments }
        }
        val groups = (Party.CUSTOMER_GROUPS + active.mapNotNull {
            it.customer.customerGroup?.trim()?.takeIf { s -> s.isNotEmpty() }
        }).distinct().sorted()
        val categories = (Party.CUSTOMER_CATEGORIES + active.mapNotNull {
            it.customer.customerCategory?.trim()?.takeIf { s -> s.isNotEmpty() }
        }).distinct().sorted()

        return CustomerCrmSummary(
            businessId = businessId,
            totalCustomers = active.size,
            archivedCustomers = archivedCount,
            totalOutstandingPaise = active.sumOf { it.effectiveOutstandingPaise },
            segmentCounts = counts,
            availableGroups = groups,
            availableCategories = categories
        )
    }

    fun buildPatternSnapshot(
        businessId: String,
        metrics: List<CustomerProfileMetrics>,
        generatedAtMillis: Long = System.currentTimeMillis()
    ): CustomerPatternSnapshot {
        require(businessId.isNotBlank()) { "Business ID must not be blank." }
        val foreign = metrics.firstOrNull { it.businessId != businessId }
        if (foreign != null) {
            throw IllegalArgumentException(
                "Cross-business snapshot denied: expected '$businessId', found '${foreign.businessId}'."
            )
        }
        val active = metrics.filter { !it.customer.archived }
        val segmentCounts = CustomerSegment.entries.associate { seg ->
            seg.name to active.count { seg in it.segments }
        }
        return CustomerPatternSnapshot(
            businessId = businessId,
            generatedAtMillis = generatedAtMillis,
            segmentCounts = segmentCounts,
            totalActiveCustomers = active.size,
            totalNetPurchasesPaise = active.sumOf { it.netPurchasesPaise },
            totalOutstandingPaise = active.sumOf { it.effectiveOutstandingPaise },
            customerRecords = active.map { m ->
                CustomerPatternRecord(
                    customerId = m.customer.id,
                    customerCategory = m.customer.customerCategory.orEmpty().ifBlank { "Uncategorized" },
                    customerGroup = m.customer.customerGroup.orEmpty().ifBlank { "General" },
                    netPurchasesPaise = m.netPurchasesPaise,
                    outstandingPaise = m.effectiveOutstandingPaise,
                    finalizedOrdersCount = m.finalizedOrdersCount,
                    ordersPerMonth = m.ordersPerMonth,
                    daysSinceLastPurchase = m.daysSinceLastPurchase,
                    segments = m.segments.map { it.name }.sorted(),
                    topProductNames = m.frequentProducts.take(5).map { it.productName }
                )
            }
        )
    }

    private fun classifySegments(
        registrationMillis: Long,
        finalizedOrdersCount: Int,
        recentOrdersCount: Int,
        netPurchasesPaise: Long,
        daysSinceLastPurchase: Long?,
        effectiveOutstandingPaise: Long,
        nowMillis: Long
    ): Set<CustomerSegment> = buildSet {
        val ageSinceRegistrationDays = ((nowMillis - registrationMillis) / DAY_MS).coerceAtLeast(0L)

        if (effectiveOutstandingPaise > 0L) {
            add(CustomerSegment.OUTSTANDING)
        }
        if (netPurchasesPaise >= HIGH_VALUE_THRESHOLD_PAISE) {
            add(CustomerSegment.HIGH_VALUE)
        }
        if (ageSinceRegistrationDays <= NEW_CUSTOMER_WINDOW_DAYS && finalizedOrdersCount <= 1) {
            add(CustomerSegment.NEW)
        }
        if (recentOrdersCount >= 2 || (finalizedOrdersCount >= 3 && (daysSinceLastPurchase ?: Long.MAX_VALUE) <= REGULAR_WINDOW_DAYS)) {
            add(CustomerSegment.REGULAR)
        }
        val isInactiveAfterOrder = daysSinceLastPurchase != null && daysSinceLastPurchase > INACTIVE_WINDOW_DAYS
        val isDormantLead = finalizedOrdersCount == 0 && ageSinceRegistrationDays > NEW_CUSTOMER_WINDOW_DAYS
        if (isInactiveAfterOrder || isDormantLead) {
            add(CustomerSegment.INACTIVE)
        }
    }

    private fun aggregateFrequentProducts(finalizedSales: List<Invoice>): List<FrequentProductMetric> {
        data class Acc(
            val productId: String,
            val productName: String,
            val sku: String,
            val unit: String,
            var qtyMillis: Long = 0L,
            var spendPaise: Long = 0L,
            val orderIds: MutableSet<String> = mutableSetOf()
        )
        val map = linkedMapOf<String, Acc>()
        finalizedSales.forEach { inv ->
            val orderKey = inv.id.ifBlank { inv.invoiceNumber }
            inv.lineItems.forEach { line ->
                val key = line.productId.ifBlank { line.productName.trim().lowercase(Locale.ROOT) }
                if (key.isBlank()) return@forEach
                val acc = map.getOrPut(key) {
                    Acc(
                        productId = line.productId,
                        productName = line.productName.ifBlank { "Item" },
                        sku = line.sku,
                        unit = line.unit.ifBlank { "PCS" }
                    )
                }
                acc.qtyMillis += line.quantityMillis.coerceAtLeast(0L)
                acc.spendPaise += if (line.lineTotalPaise > 0L) {
                    line.lineTotalPaise
                } else {
                    line.taxablePaise + line.gstPaise
                }
                acc.orderIds.add(orderKey)
            }
        }
        return map.values
            .map { acc ->
                FrequentProductMetric(
                    productId = acc.productId,
                    productName = acc.productName,
                    sku = acc.sku,
                    unit = acc.unit,
                    totalQuantityMillis = acc.qtyMillis,
                    orderCount = acc.orderIds.size,
                    totalSpendPaise = acc.spendPaise
                )
            }
            .sortedWith(
                compareByDescending<FrequentProductMetric> { it.orderCount }
                    .thenByDescending { it.totalSpendPaise }
                    .thenByDescending { it.totalQuantityMillis }
            )
    }

    private fun formatFrequencyLabel(
        ordersCount: Int,
        tenureDays: Long,
        ordersPerMonth: Double
    ): String = when {
        ordersCount == 0 -> "No orders"
        ordersCount == 1 -> "1st order"
        else -> {
            val avgDaysBetween = (tenureDays.toDouble() / ordersCount.toDouble()).coerceAtLeast(1.0)
            if (avgDaysBetween <= 45.0) {
                "Every ${avgDaysBetween.toInt().coerceAtLeast(1)} days"
            } else {
                String.format(Locale.US, "%.1f / month", ordersPerMonth)
            }
        }
    }

    private fun buildTransactionTimeline(
        sales: List<Invoice>,
        creditNotes: List<Invoice>,
        drafts: List<Invoice>,
        payments: List<PaymentTransaction>,
        auditLogs: List<InvoiceAuditLog>
    ): List<CustomerTransactionItem> = buildList {
        sales.forEach { inv ->
            add(
                CustomerTransactionItem(
                    id = "inv_${inv.id.ifBlank { inv.invoiceNumber }}",
                    kind = CustomerTxKind.SALE_INVOICE,
                    title = inv.invoiceNumber,
                    subtitle = "${inv.parsedType.label} • ${inv.itemCount} item(s)",
                    amountPaise = inv.grandTotalPaise,
                    isPositiveForCustomerBalance = true,
                    dateMillis = inv.effectiveDateMillis,
                    statusLabel = inv.parsedStatus.label,
                    invoiceRef = inv
                )
            )
        }
        creditNotes.forEach { cn ->
            add(
                CustomerTransactionItem(
                    id = "cn_${cn.id.ifBlank { cn.invoiceNumber }}",
                    kind = CustomerTxKind.CREDIT_NOTE,
                    title = cn.invoiceNumber,
                    subtitle = "Sales Return / Credit Note",
                    amountPaise = cn.grandTotalPaise,
                    isPositiveForCustomerBalance = false,
                    dateMillis = cn.effectiveDateMillis,
                    statusLabel = cn.parsedStatus.label,
                    invoiceRef = cn
                )
            )
        }
        drafts.forEach { drf ->
            add(
                CustomerTransactionItem(
                    id = "drf_${drf.id.ifBlank { drf.invoiceNumber }}",
                    kind = CustomerTxKind.DRAFT_QUOTE,
                    title = drf.invoiceNumber,
                    subtitle = "Draft Invoice • ${drf.itemCount} item(s)",
                    amountPaise = drf.grandTotalPaise,
                    isPositiveForCustomerBalance = false,
                    dateMillis = drf.effectiveDateMillis,
                    statusLabel = "Draft",
                    invoiceRef = drf
                )
            )
        }
        payments.forEach { pay ->
            add(
                CustomerTransactionItem(
                    id = "pay_${pay.id.ifBlank { "${pay.invoiceNumber}_${pay.effectiveDateMillis}" }}",
                    kind = CustomerTxKind.PAYMENT,
                    title = "Payment (${pay.parsedPaymentMode.label})",
                    subtitle = buildString {
                        if (pay.invoiceNumber.isNotBlank()) append("Against ${pay.invoiceNumber}")
                        if (!pay.referenceNumber.isNullOrBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append("Ref ${pay.referenceNumber}")
                        }
                    }.ifBlank { "Customer receipt" },
                    amountPaise = pay.amountPaise,
                    isPositiveForCustomerBalance = false,
                    dateMillis = pay.effectiveDateMillis,
                    statusLabel = "Received"
                )
            )
        }
        auditLogs.take(20).forEach { log ->
            add(
                CustomerTransactionItem(
                    id = "aud_${log.id.ifBlank { "${log.invoiceId}_${log.eventDateMillis}" }}",
                    kind = CustomerTxKind.AUDIT,
                    title = log.parsedAction.label,
                    subtitle = "${log.invoiceNumber} — ${log.summary}",
                    amountPaise = 0L,
                    isPositiveForCustomerBalance = false,
                    dateMillis = log.effectiveDateMillis,
                    statusLabel = log.actorName.ifBlank { "System" }
                )
            )
        }
    }.sortedByDescending { it.dateMillis }
}
