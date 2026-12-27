package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PaymentDirection(val label: String) {
    INFLOW("Receipt (Inflow)"),
    OUTFLOW("Payout / Refund (Outflow)");

    companion object {
        fun fromRaw(raw: String?): PaymentDirection =
            entries.firstOrNull { it.name == raw } ?: INFLOW
    }
}

/**
 * Separate immutable financial settlement record.
 * Never generated for unpaid/CREDIT invoices so cash collected stays strictly accurate.
 */
@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceId: String = "",
    val invoiceNumber: String = "",
    val invoiceType: String = InvoiceType.TAX_INVOICE.name,
    val partyId: String = "",
    val partyName: String = "",
    val direction: String = PaymentDirection.INFLOW.name,
    val paymentMode: String = PaymentMode.CASH.name,
    val amountPaise: Long = 0L,
    val referenceNumber: String? = null,
    val notes: String? = null,
    val actorUid: String = "",
    val paymentDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedDirection: PaymentDirection get() = PaymentDirection.fromRaw(direction)
    val parsedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
    val effectiveDateMillis: Long
        get() = if (paymentDateMillis > 0L) paymentDateMillis else createdAt?.toDate()?.time ?: 0L

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        actor: String
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("invoiceId", invoiceId.take(128))
        put("invoiceNumber", invoiceNumber.trim().take(40))
        put("invoiceType", InvoiceType.fromRaw(invoiceType).name)
        put("partyId", partyId.take(128))
        put("partyName", partyName.trim().take(150))
        put("direction", PaymentDirection.fromRaw(direction).name)
        put("paymentMode", PaymentMode.fromRaw(paymentMode).name)
        put("amountPaise", amountPaise.coerceAtLeast(1L))
        referenceNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("referenceNumber", it.take(64)) }
        notes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it.take(500)) }
        put("actorUid", actor)
        put("paymentDateMillis", if (paymentDateMillis > 0L) paymentDateMillis else System.currentTimeMillis())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

enum class InvoiceAuditAction(val label: String) {
    CREATED_DRAFT("Draft Created"),
    UPDATED_DRAFT("Draft Updated"),
    FINALIZED("Invoice Finalized"),
    PAYMENT_RECORDED("Payment Recorded"),
    RETURN_ISSUED("Sales Return / Credit Note"),
    CANCELLED("Document Cancelled"),
    PO_CREATED("Purchase Order Created"),
    PO_CONVERTED("PO Converted to Bill"),
    PURCHASE_FINALIZED("Purchase Finalized"),
    PURCHASE_RETURN_ISSUED("Purchase Return / Debit Note"),
    SUPPLIER_PAYMENT_RECORDED("Supplier Payment Recorded");

    companion object {
        fun fromRaw(raw: String?): InvoiceAuditAction =
            entries.firstOrNull { it.name == raw } ?: FINALIZED
    }
}

/**
 * Immutable invoice lifecycle audit trail. Finalized documents are never silently altered.
 */
@Keep
@IgnoreExtraProperties
data class InvoiceAuditLog(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceId: String = "",
    val invoiceNumber: String = "",
    val action: String = InvoiceAuditAction.FINALIZED.name,
    val summary: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val eventDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedAction: InvoiceAuditAction get() = InvoiceAuditAction.fromRaw(action)
    val effectiveDateMillis: Long
        get() = if (eventDateMillis > 0L) eventDateMillis else createdAt?.toDate()?.time ?: 0L

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        actor: String
    ): Map<String, Any> = mapOf(
        "ownerId" to ownerUid,
        "businessId" to targetBusinessId,
        "memberUids" to members.distinct().take(50),
        "invoiceId" to invoiceId.take(128),
        "invoiceNumber" to invoiceNumber.trim().take(40),
        "action" to InvoiceAuditAction.fromRaw(action).name,
        "summary" to summary.trim().ifBlank { "Lifecycle event" }.take(400),
        "actorUid" to actor,
        "actorName" to actorName.trim().ifBlank { "Staff" }.take(100),
        "eventDateMillis" to if (eventDateMillis > 0L) eventDateMillis else System.currentTimeMillis(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class InvoiceCounter(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val prefix: String = "INV",
    val financialYearCode: String = "26-27",
    val nextSeq: Long = 1L,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun buildCounterMap(
            businessId: String,
            members: List<String>,
            prefix: String,
            financialYearCode: String,
            nextSeq: Long,
            actorUid: String
        ): Map<String, Any> = mapOf(
            "businessId" to businessId,
            "memberUids" to members.distinct().take(50),
            "prefix" to prefix.trim().uppercase().ifBlank { "INV" }.take(16),
            "financialYearCode" to financialYearCode.trim().take(16),
            "nextSeq" to nextSeq.coerceAtLeast(1L),
            "updatedByUid" to actorUid,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}

enum class ItcRecordType(val label: String) {
    PURCHASE_ITC("Purchase Input Tax Credit"),
    DEBIT_NOTE_REVERSAL("Debit Note ITC Reversal"),
    INELIGIBLE("Ineligible Input Tax");

    companion object {
        fun fromRaw(raw: String?): ItcRecordType =
            entries.firstOrNull { it.name == raw } ?: PURCHASE_ITC
    }
}

/**
 * Separate immutable Input Tax Credit (ITC) ledger entry recorded when finalizing
 * a purchase bill or issuing a purchase return (debit note).
 */
@Keep
@IgnoreExtraProperties
data class InputTaxCreditRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceId: String = "",
    val invoiceNumber: String = "",
    val supplierInvoiceNumber: String? = null,
    val supplierId: String = "",
    val supplierName: String = "",
    val supplierGstin: String? = null,
    val recordType: String = ItcRecordType.PURCHASE_ITC.name,
    val supplyType: String = SupplyType.INTRA_STATE.name,
    val taxableValuePaise: Long = 0L,
    val cgstPaise: Long = 0L,
    val sgstPaise: Long = 0L,
    val utgstPaise: Long = 0L,
    val igstPaise: Long = 0L,
    val cessPaise: Long = 0L,
    val totalItcPaise: Long = 0L,
    val itcEligible: Boolean = true,
    val financialYearCode: String = "",
    val invoiceDateMillis: Long = 0L,
    val actorUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRecordType: ItcRecordType get() = ItcRecordType.fromRaw(recordType)
    val effectiveDateMillis: Long
        get() = if (invoiceDateMillis > 0L) invoiceDateMillis else createdAt?.toDate()?.time ?: 0L

    val signedItcPaise: Long
        get() = when {
            !itcEligible || parsedRecordType == ItcRecordType.INELIGIBLE -> 0L
            parsedRecordType == ItcRecordType.DEBIT_NOTE_REVERSAL -> -totalItcPaise.coerceAtLeast(0L)
            else -> totalItcPaise.coerceAtLeast(0L)
        }

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        actor: String
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("invoiceId", invoiceId.take(128))
        put("invoiceNumber", invoiceNumber.trim().take(40))
        supplierInvoiceNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("supplierInvoiceNumber", it.take(40)) }
        put("supplierId", supplierId.take(128))
        put("supplierName", supplierName.trim().ifBlank { "Supplier" }.take(150))
        supplierGstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("supplierGstin", it.take(15)) }
        put("recordType", ItcRecordType.fromRaw(recordType).name)
        put("supplyType", SupplyType.fromRaw(supplyType).name)
        put("taxableValuePaise", taxableValuePaise.coerceAtLeast(0L))
        put("cgstPaise", cgstPaise.coerceAtLeast(0L))
        put("sgstPaise", sgstPaise.coerceAtLeast(0L))
        put("utgstPaise", utgstPaise.coerceAtLeast(0L))
        put("igstPaise", igstPaise.coerceAtLeast(0L))
        put("cessPaise", cessPaise.coerceAtLeast(0L))
        put("totalItcPaise", totalItcPaise.coerceAtLeast(0L))
        put("itcEligible", itcEligible)
        if (financialYearCode.isNotBlank()) put("financialYearCode", financialYearCode.take(16))
        put("invoiceDateMillis", if (invoiceDateMillis > 0L) invoiceDateMillis else System.currentTimeMillis())
        put("actorUid", actor)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

