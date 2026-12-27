package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class InvoiceType(val label: String) {
    TAX_INVOICE("Tax Invoice"),
    BILL_OF_SUPPLY("Bill of Supply"),
    POS_RECEIPT("POS Receipt"),
    PURCHASE_ORDER("Purchase Order"),
    PURCHASE_BILL("Purchase Bill"),
    CREDIT_NOTE("Credit Note"),
    DEBIT_NOTE("Debit Note");

    companion object {
        fun fromRaw(raw: String?): InvoiceType =
            entries.firstOrNull { it.name == raw } ?: TAX_INVOICE
    }
}

enum class InvoiceStatus(val label: String) {
    DRAFT("Draft"),
    ISSUED("Issued"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): InvoiceStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class SupplyType(val label: String) {
    INTRA_STATE("Intra-State (CGST + SGST)"),
    INTRA_UT("Intra-UT (CGST + UTGST)"),
    INTER_STATE("Inter-State (IGST)"),
    EXEMPT_ZERO("Exempt / Zero-Rated");

    companion object {
        fun fromRaw(raw: String?): SupplyType =
            entries.firstOrNull { it.name == raw } ?: INTRA_STATE
    }
}

enum class TaxSupplyCategory(val label: String) {
    TAXABLE("Taxable"),
    EXEMPT("Exempt"),
    NIL_RATED("Nil-Rated"),
    ZERO_RATED("Zero-Rated");

    companion object {
        fun fromRaw(raw: String?): TaxSupplyCategory =
            entries.firstOrNull { it.name == raw } ?: TAXABLE
    }
}

@Keep
@IgnoreExtraProperties
data class InvoiceLineRecord(
    val productId: String = "",
    val productName: String = "",
    val quantityMillis: Long = 1000L,
    val taxablePaise: Long = 0L,
    val gstPaise: Long = 0L,
    val sku: String = "",
    val hsnSacCode: String = "",
    val unit: String = "PCS",
    val unitPricePaise: Long = 0L,
    val discountPercent: Double = 0.0,
    val discountPaise: Long = 0L,
    val gstRatePercent: Int = 0,
    val cgstPaise: Long = 0L,
    val sgstPaise: Long = 0L,
    val utgstPaise: Long = 0L,
    val igstPaise: Long = 0L,
    val cessPaise: Long = 0L,
    val lineTotalPaise: Long = 0L,
    val taxInclusive: Boolean = false,
    val supplyCategory: String = TaxSupplyCategory.TAXABLE.name
) {
    val parsedSupplyCategory: TaxSupplyCategory
        get() = TaxSupplyCategory.fromRaw(supplyCategory)

    val effectiveLineTotalPaise: Long
        get() = if (lineTotalPaise > 0L) lineTotalPaise else (taxablePaise + gstPaise)

    fun toMap(): Map<String, Any> = buildMap {
        put("productId", productId.take(128))
        put("productName", productName.trim().ifBlank { "Item" }.take(150))
        put("quantityMillis", quantityMillis.coerceAtLeast(0L))
        put("taxablePaise", taxablePaise.coerceAtLeast(0L))
        put("gstPaise", gstPaise.coerceAtLeast(0L))
        if (sku.isNotBlank()) put("sku", sku.trim().take(64))
        if (hsnSacCode.isNotBlank()) put("hsnSacCode", hsnSacCode.trim().take(16))
        if (unit.isNotBlank()) put("unit", unit.trim().take(20))
        put("unitPricePaise", unitPricePaise.coerceAtLeast(0L))
        put("discountPercent", discountPercent.coerceIn(0.0, 100.0))
        put("discountPaise", discountPaise.coerceAtLeast(0L))
        put("gstRatePercent", gstRatePercent.coerceIn(0, 100))
        put("cgstPaise", cgstPaise.coerceAtLeast(0L))
        put("sgstPaise", sgstPaise.coerceAtLeast(0L))
        put("utgstPaise", utgstPaise.coerceAtLeast(0L))
        put("igstPaise", igstPaise.coerceAtLeast(0L))
        put("cessPaise", cessPaise.coerceAtLeast(0L))
        put("lineTotalPaise", effectiveLineTotalPaise.coerceAtLeast(0L))
        put("taxInclusive", taxInclusive)
        put("supplyCategory", parsedSupplyCategory.name)
    }
}

@Keep
@IgnoreExtraProperties
data class Invoice(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceNumber: String = "",
    val invoiceType: String = InvoiceType.TAX_INVOICE.name,
    val partyId: String = "",
    val partyName: String = "",
    val placeOfSupplyStateCode: String = "27",
    val supplyType: String = SupplyType.INTRA_STATE.name,
    val status: String = InvoiceStatus.ISSUED.name,
    val taxableTotalPaise: Long = 0L,
    val cgstTotalPaise: Long = 0L,
    val sgstTotalPaise: Long = 0L,
    val igstTotalPaise: Long = 0L,
    val cessTotalPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val paidAmountPaise: Long = 0L,
    val itemCount: Long = 0L,
    val invoiceDateMillis: Long? = null,
    val lineItems: List<InvoiceLineRecord> = emptyList(),
    val notes: String? = null,
    val businessName: String = "",
    val businessAddress: String = "",
    val businessGstin: String? = null,
    val customerGstin: String? = null,
    val utgstTotalPaise: Long = 0L,
    val discountTotalPaise: Long = 0L,
    val invoiceDiscountPaise: Long = 0L,
    val roundOffPaise: Long = 0L,
    val paymentMethod: String = PaymentMode.CASH.name,
    val originalInvoiceId: String? = null,
    val originalInvoiceNumber: String? = null,
    val supplierInvoiceNumber: String? = null,
    val purchaseOrderId: String? = null,
    val purchaseOrderNumber: String? = null,
    val paymentTerms: String? = null,
    val dueDateMillis: Long? = null,
    val itcEligible: Boolean = true,
    val itcCgstPaise: Long = 0L,
    val itcSgstPaise: Long = 0L,
    val itcUtgstPaise: Long = 0L,
    val itcIgstPaise: Long = 0L,
    val itcCessPaise: Long = 0L,
    val idempotencyKey: String? = null,
    val taxEngineVersion: String = "2026.1-IN-GST",
    val financialYearCode: String = "",
    val branchId: String? = null,
    val branchName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: InvoiceType get() = InvoiceType.fromRaw(invoiceType)
    val parsedStatus: InvoiceStatus get() = InvoiceStatus.fromRaw(status)
    val parsedSupplyType: SupplyType get() = SupplyType.fromRaw(supplyType)
    val parsedPaymentMethod: PaymentMode get() = PaymentMode.fromRaw(paymentMethod)
    val totalGstPaise: Long
        get() = cgstTotalPaise + sgstTotalPaise + utgstTotalPaise + igstTotalPaise + cessTotalPaise
    val totalItcPaise: Long
        get() = if (!itcEligible) 0L else {
            val explicit = itcCgstPaise + itcSgstPaise + itcUtgstPaise + itcIgstPaise + itcCessPaise
            if (explicit > 0L) explicit else totalGstPaise
        }
    val outstandingPaise: Long get() = (grandTotalPaise - paidAmountPaise).coerceAtLeast(0L)
    val effectiveDateMillis: Long get() = invoiceDateMillis ?: createdAt?.toDate()?.time ?: 0L
    val isFinalized: Boolean
        get() = parsedStatus == InvoiceStatus.ISSUED ||
            parsedStatus == InvoiceStatus.PARTIALLY_PAID ||
            parsedStatus == InvoiceStatus.PAID

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String> = listOf(ownerUid)
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("invoiceNumber", invoiceNumber.trim().take(40))
        put("invoiceType", InvoiceType.fromRaw(invoiceType).name)
        put("partyId", partyId.take(128))
        put("partyName", partyName.trim().take(150))
        put("placeOfSupplyStateCode", placeOfSupplyStateCode)
        put("supplyType", SupplyType.fromRaw(supplyType).name)
        put("status", InvoiceStatus.fromRaw(status).name)
        put("taxableTotalPaise", taxableTotalPaise.coerceAtLeast(0L))
        put("cgstTotalPaise", cgstTotalPaise.coerceAtLeast(0L))
        put("sgstTotalPaise", sgstTotalPaise.coerceAtLeast(0L))
        put("utgstTotalPaise", utgstTotalPaise.coerceAtLeast(0L))
        put("igstTotalPaise", igstTotalPaise.coerceAtLeast(0L))
        put("cessTotalPaise", cessTotalPaise.coerceAtLeast(0L))
        put("discountTotalPaise", discountTotalPaise.coerceAtLeast(0L))
        put("invoiceDiscountPaise", invoiceDiscountPaise.coerceAtLeast(0L))
        put("roundOffPaise", roundOffPaise.coerceIn(-99L, 99L))
        put("grandTotalPaise", grandTotalPaise.coerceAtLeast(0L))
        put("paidAmountPaise", paidAmountPaise.coerceAtLeast(0L))
        put("itemCount", itemCount.coerceAtLeast(0L))
        put("paymentMethod", PaymentMode.fromRaw(paymentMethod).name)
        put("taxEngineVersion", taxEngineVersion.ifBlank { "2026.1-IN-GST" }.take(32))
        if (financialYearCode.isNotBlank()) put("financialYearCode", financialYearCode.take(16))
        if (businessName.isNotBlank()) put("businessName", businessName.trim().take(150))
        if (businessAddress.isNotBlank()) put("businessAddress", businessAddress.trim().take(320))
        businessGstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("businessGstin", it.take(15)) }
        customerGstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("customerGstin", it.take(15)) }
        originalInvoiceId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("originalInvoiceId", it.take(128)) }
        originalInvoiceNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("originalInvoiceNumber", it.take(40)) }
        supplierInvoiceNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("supplierInvoiceNumber", it.take(40)) }
        purchaseOrderId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("purchaseOrderId", it.take(128)) }
        purchaseOrderNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("purchaseOrderNumber", it.take(40)) }
        paymentTerms?.trim()?.takeIf { it.isNotEmpty() }?.let { put("paymentTerms", it.take(64)) }
        dueDateMillis?.takeIf { it > 0L }?.let { put("dueDateMillis", it) }
        put("itcEligible", itcEligible)
        put("itcCgstPaise", itcCgstPaise.coerceAtLeast(0L))
        put("itcSgstPaise", itcSgstPaise.coerceAtLeast(0L))
        put("itcUtgstPaise", itcUtgstPaise.coerceAtLeast(0L))
        put("itcIgstPaise", itcIgstPaise.coerceAtLeast(0L))
        put("itcCessPaise", itcCessPaise.coerceAtLeast(0L))
        idempotencyKey?.trim()?.takeIf { it.isNotEmpty() }?.let { put("idempotencyKey", it.take(128)) }
        invoiceDateMillis?.takeIf { it > 0L }?.let { put("invoiceDateMillis", it) }
        if (lineItems.isNotEmpty()) {
            put("lineItems", lineItems.take(50).map { it.toMap() })
        }
        notes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it.take(500)) }
        branchId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchId", it.take(64)) }
        branchName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchName", it.take(100)) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toDraftUpdateMap(members: List<String>): Map<String, Any> = buildMap {
        put("memberUids", members.distinct().take(50))
        put("invoiceNumber", invoiceNumber.trim().take(40))
        put("invoiceType", InvoiceType.fromRaw(invoiceType).name)
        put("partyId", partyId.take(128))
        put("partyName", partyName.trim().take(150))
        put("placeOfSupplyStateCode", placeOfSupplyStateCode)
        put("supplyType", SupplyType.fromRaw(supplyType).name)
        put("status", InvoiceStatus.fromRaw(status).name)
        put("taxableTotalPaise", taxableTotalPaise.coerceAtLeast(0L))
        put("cgstTotalPaise", cgstTotalPaise.coerceAtLeast(0L))
        put("sgstTotalPaise", sgstTotalPaise.coerceAtLeast(0L))
        put("utgstTotalPaise", utgstTotalPaise.coerceAtLeast(0L))
        put("igstTotalPaise", igstTotalPaise.coerceAtLeast(0L))
        put("cessTotalPaise", cessTotalPaise.coerceAtLeast(0L))
        put("discountTotalPaise", discountTotalPaise.coerceAtLeast(0L))
        put("invoiceDiscountPaise", invoiceDiscountPaise.coerceAtLeast(0L))
        put("roundOffPaise", roundOffPaise.coerceIn(-99L, 99L))
        put("grandTotalPaise", grandTotalPaise.coerceAtLeast(0L))
        put("paidAmountPaise", paidAmountPaise.coerceAtLeast(0L))
        put("itemCount", itemCount.coerceAtLeast(0L))
        put("paymentMethod", PaymentMode.fromRaw(paymentMethod).name)
        put("taxEngineVersion", taxEngineVersion.ifBlank { "2026.1-IN-GST" }.take(32))
        put("financialYearCode", financialYearCode.take(16))
        put("businessName", businessName.trim().take(150))
        put("businessAddress", businessAddress.trim().take(320))
        put("businessGstin", businessGstin?.trim()?.uppercase().orEmpty().take(15))
        put("customerGstin", customerGstin?.trim()?.uppercase().orEmpty().take(15))
        supplierInvoiceNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("supplierInvoiceNumber", it.take(40)) }
        paymentTerms?.trim()?.takeIf { it.isNotEmpty() }?.let { put("paymentTerms", it.take(64)) }
        dueDateMillis?.takeIf { it > 0L }?.let { put("dueDateMillis", it) }
        put("itcEligible", itcEligible)
        put("itcCgstPaise", itcCgstPaise.coerceAtLeast(0L))
        put("itcSgstPaise", itcSgstPaise.coerceAtLeast(0L))
        put("itcUtgstPaise", itcUtgstPaise.coerceAtLeast(0L))
        put("itcIgstPaise", itcIgstPaise.coerceAtLeast(0L))
        put("itcCessPaise", itcCessPaise.coerceAtLeast(0L))
        invoiceDateMillis?.takeIf { it > 0L }?.let { put("invoiceDateMillis", it) }
        put("lineItems", lineItems.take(50).map { it.toMap() })
        put("notes", notes?.trim().orEmpty().take(500))
        branchId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchId", it.take(64)) }
        branchName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchName", it.take(100)) }
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
