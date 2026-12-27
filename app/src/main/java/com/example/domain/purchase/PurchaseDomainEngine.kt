package com.example.domain.purchase

import com.example.data.model.InputTaxCreditRecord
import com.example.data.model.Invoice
import com.example.data.model.InvoiceAuditLog
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentTransaction
import com.example.data.model.StockLockRecord

data class PurchaseRegisterSummary(
    val totalPurchasesPaise: Long = 0L,
    val totalReturnsPaise: Long = 0L,
    val netPurchasesPaise: Long = 0L,
    val supplierPayablesPaise: Long = 0L,
    val totalPaidOutflowPaise: Long = 0L,
    val openOrdersCount: Int = 0,
    val openOrdersValuePaise: Long = 0L,
    val billsCount: Int = 0,
    val returnsCount: Int = 0,
    val itcCgstPaise: Long = 0L,
    val itcSgstPaise: Long = 0L,
    val itcUtgstPaise: Long = 0L,
    val itcIgstPaise: Long = 0L,
    val itcCessPaise: Long = 0L,
    val netItcTotalPaise: Long = 0L
)

enum class SupplierTxKind(val label: String) {
    PURCHASE_ORDER("Purchase Order"),
    PURCHASE_BILL("Purchase Bill"),
    DEBIT_NOTE("Purchase Return"),
    PAYMENT("Supplier Payment"),
    AUDIT("Audit Event")
}

data class SupplierTransactionItem(
    val id: String,
    val kind: SupplierTxKind,
    val referenceNumber: String,
    val secondaryRef: String? = null,
    val statusLabel: String,
    val amountPaise: Long,
    val balanceImpactPaise: Long,
    val timestampMillis: Long,
    val notes: String? = null,
    val linkedInvoiceId: String? = null
)

data class SupplierLedgerSummary(
    val supplier: Party,
    val totalBilledPaise: Long = 0L,
    val totalReturnsPaise: Long = 0L,
    val totalPaidPaise: Long = 0L,
    val computedOutstandingPaise: Long = 0L,
    val openBillsCount: Int = 0,
    val openOrdersCount: Int = 0,
    val totalItcPaise: Long = 0L,
    val transactions: List<SupplierTransactionItem> = emptyList()
)

object PurchaseDomainEngine {

    /**
     * Normalizes supplier invoice numbers for reliable duplicate detection across casing,
     * spaces, slashes, and hyphens (e.g. "INV / 26-27 / 042" -> "INV2627042").
     */
    fun normalizeSupplierInvoiceNumber(raw: String): String =
        raw.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")

    fun purchaseTxLockId(idempotencyKey: String): String =
        StockLockRecord.sanitizeLockId("pur_tx_${idempotencyKey.trim()}")

    fun supplierInvoiceLockId(supplierId: String, supplierInvoiceNumber: String): String {
        val safeParty = StockLockRecord.sanitizeLockId(supplierId.ifBlank { "generic" }).take(40)
        val normInv = normalizeSupplierInvoiceNumber(supplierInvoiceNumber).take(48)
        return StockLockRecord.sanitizeLockId("pur_inv_${safeParty}_$normInv")
    }

    fun paymentTxLockId(paymentIdempotencyKey: String): String =
        StockLockRecord.sanitizeLockId("pur_pay_${paymentIdempotencyKey.trim()}")

    fun findDuplicateSupplierInvoice(
        supplierId: String,
        supplierInvoiceNumber: String,
        existingInvoices: List<Invoice>,
        ignoreInvoiceId: String = ""
    ): Invoice? {
        val normalized = normalizeSupplierInvoiceNumber(supplierInvoiceNumber)
        if (normalized.isEmpty() || supplierId.isBlank()) return null
        return existingInvoices.firstOrNull { inv ->
            inv.id != ignoreInvoiceId &&
                inv.parsedType == InvoiceType.PURCHASE_BILL &&
                inv.parsedStatus != InvoiceStatus.CANCELLED &&
                inv.partyId == supplierId &&
                normalizeSupplierInvoiceNumber(inv.supplierInvoiceNumber ?: inv.invoiceNumber) == normalized
        }
    }

    fun computeRegisterSummary(
        invoices: List<Invoice>,
        paymentTransactions: List<PaymentTransaction>,
        inputTaxRecords: List<InputTaxCreditRecord>
    ): PurchaseRegisterSummary {
        val activeBills = invoices.filter {
            it.parsedType == InvoiceType.PURCHASE_BILL &&
                it.parsedStatus != InvoiceStatus.CANCELLED &&
                it.parsedStatus != InvoiceStatus.DRAFT
        }
        val activeReturns = invoices.filter {
            it.parsedType == InvoiceType.DEBIT_NOTE &&
                it.parsedStatus != InvoiceStatus.CANCELLED &&
                it.parsedStatus != InvoiceStatus.DRAFT
        }
        val openOrders = invoices.filter {
            it.parsedType == InvoiceType.PURCHASE_ORDER &&
                it.parsedStatus != InvoiceStatus.CANCELLED &&
                it.parsedStatus != InvoiceStatus.PAID
        }

        val totalPurchases = activeBills.sumOf { it.grandTotalPaise }
        val totalReturns = activeReturns.sumOf { it.grandTotalPaise }
        val payables = (activeBills.sumOf { it.outstandingPaise } - activeReturns.sumOf { it.outstandingPaise })
            .coerceAtLeast(0L)

        val supplierPayments = paymentTransactions.filter {
            it.parsedDirection == PaymentDirection.OUTFLOW &&
                (InvoiceType.fromRaw(it.invoiceType) == InvoiceType.PURCHASE_BILL)
        }.sumOf { it.amountPaise }

        var itcCgst = 0L
        var itcSgst = 0L
        var itcUtgst = 0L
        var itcIgst = 0L
        var itcCess = 0L

        if (inputTaxRecords.isNotEmpty()) {
            inputTaxRecords.filter { it.itcEligible }.forEach { rec ->
                val sign = if (rec.parsedRecordType == com.example.data.model.ItcRecordType.DEBIT_NOTE_REVERSAL) -1L else 1L
                itcCgst += sign * rec.cgstPaise
                itcSgst += sign * rec.sgstPaise
                itcUtgst += sign * rec.utgstPaise
                itcIgst += sign * rec.igstPaise
                itcCess += sign * rec.cessPaise
            }
        } else {
            activeBills.filter { it.itcEligible }.forEach { bill ->
                itcCgst += if (bill.itcCgstPaise > 0L) bill.itcCgstPaise else bill.cgstTotalPaise
                itcSgst += if (bill.itcSgstPaise > 0L) bill.itcSgstPaise else bill.sgstTotalPaise
                itcUtgst += if (bill.itcUtgstPaise > 0L) bill.itcUtgstPaise else bill.utgstTotalPaise
                itcIgst += if (bill.itcIgstPaise > 0L) bill.itcIgstPaise else bill.igstTotalPaise
                itcCess += if (bill.itcCessPaise > 0L) bill.itcCessPaise else bill.cessTotalPaise
            }
            activeReturns.filter { it.itcEligible }.forEach { dn ->
                itcCgst -= if (dn.itcCgstPaise > 0L) dn.itcCgstPaise else dn.cgstTotalPaise
                itcSgst -= if (dn.itcSgstPaise > 0L) dn.itcSgstPaise else dn.sgstTotalPaise
                itcUtgst -= if (dn.itcUtgstPaise > 0L) dn.itcUtgstPaise else dn.utgstTotalPaise
                itcIgst -= if (dn.itcIgstPaise > 0L) dn.itcIgstPaise else dn.igstTotalPaise
                itcCess -= if (dn.itcCessPaise > 0L) dn.itcCessPaise else dn.cessTotalPaise
            }
        }

        val c = itcCgst.coerceAtLeast(0L)
        val s = itcSgst.coerceAtLeast(0L)
        val u = itcUtgst.coerceAtLeast(0L)
        val i = itcIgst.coerceAtLeast(0L)
        val ce = itcCess.coerceAtLeast(0L)

        return PurchaseRegisterSummary(
            totalPurchasesPaise = totalPurchases,
            totalReturnsPaise = totalReturns,
            netPurchasesPaise = (totalPurchases - totalReturns).coerceAtLeast(0L),
            supplierPayablesPaise = payables,
            totalPaidOutflowPaise = supplierPayments,
            openOrdersCount = openOrders.size,
            openOrdersValuePaise = openOrders.sumOf { it.grandTotalPaise },
            billsCount = activeBills.size,
            returnsCount = activeReturns.size,
            itcCgstPaise = c,
            itcSgstPaise = s,
            itcUtgstPaise = u,
            itcIgstPaise = i,
            itcCessPaise = ce,
            netItcTotalPaise = c + s + u + i + ce
        )
    }

    fun buildSupplierLedger(
        supplier: Party,
        invoices: List<Invoice>,
        paymentTransactions: List<PaymentTransaction>,
        inputTaxRecords: List<InputTaxCreditRecord>,
        auditLogs: List<InvoiceAuditLog> = emptyList()
    ): SupplierLedgerSummary {
        val partyInvoices = invoices.filter {
            it.partyId == supplier.id &&
                (it.parsedType == InvoiceType.PURCHASE_ORDER ||
                    it.parsedType == InvoiceType.PURCHASE_BILL ||
                    it.parsedType == InvoiceType.DEBIT_NOTE)
        }
        val activeBills = partyInvoices.filter {
            it.parsedType == InvoiceType.PURCHASE_BILL && it.parsedStatus != InvoiceStatus.CANCELLED && it.parsedStatus != InvoiceStatus.DRAFT
        }
        val activeReturns = partyInvoices.filter {
            it.parsedType == InvoiceType.DEBIT_NOTE && it.parsedStatus != InvoiceStatus.CANCELLED && it.parsedStatus != InvoiceStatus.DRAFT
        }
        val openOrders = partyInvoices.filter {
            it.parsedType == InvoiceType.PURCHASE_ORDER && it.parsedStatus != InvoiceStatus.CANCELLED && it.parsedStatus != InvoiceStatus.PAID
        }
        val partyPayments = paymentTransactions.filter {
            it.partyId == supplier.id &&
                (InvoiceType.fromRaw(it.invoiceType) == InvoiceType.PURCHASE_BILL ||
                    InvoiceType.fromRaw(it.invoiceType) == InvoiceType.DEBIT_NOTE)
        }

        val totalBilled = activeBills.sumOf { it.grandTotalPaise }
        val totalReturns = activeReturns.sumOf { it.grandTotalPaise }
        val totalPaid = partyPayments.filter { it.parsedDirection == PaymentDirection.OUTFLOW }.sumOf { it.amountPaise }
        val totalRefundsIn = partyPayments.filter { it.parsedDirection == PaymentDirection.INFLOW }.sumOf { it.amountPaise }

        val computedOutstanding = (supplier.openingBalancePaise + totalBilled - totalReturns - totalPaid + totalRefundsIn)
            .coerceAtLeast(0L)

        val itcSum = if (inputTaxRecords.isNotEmpty()) {
            inputTaxRecords.filter { it.supplierId == supplier.id }.sumOf { it.signedItcPaise }.coerceAtLeast(0L)
        } else {
            (activeBills.sumOf { it.totalItcPaise } - activeReturns.sumOf { it.totalItcPaise }).coerceAtLeast(0L)
        }

        val timeline = mutableListOf<SupplierTransactionItem>()
        partyInvoices.forEach { inv ->
            val kind = when (inv.parsedType) {
                InvoiceType.PURCHASE_ORDER -> SupplierTxKind.PURCHASE_ORDER
                InvoiceType.DEBIT_NOTE -> SupplierTxKind.DEBIT_NOTE
                else -> SupplierTxKind.PURCHASE_BILL
            }
            val impact = when {
                inv.parsedStatus == InvoiceStatus.CANCELLED || inv.parsedStatus == InvoiceStatus.DRAFT -> 0L
                kind == SupplierTxKind.PURCHASE_ORDER -> 0L
                kind == SupplierTxKind.DEBIT_NOTE -> -inv.grandTotalPaise
                else -> inv.grandTotalPaise
            }
            timeline.add(
                SupplierTransactionItem(
                    id = "inv_${inv.id}",
                    kind = kind,
                    referenceNumber = inv.invoiceNumber,
                    secondaryRef = inv.supplierInvoiceNumber?.takeIf { it.isNotBlank() }?.let { "Sup Inv: $it" }
                        ?: inv.originalInvoiceNumber?.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                    statusLabel = inv.parsedStatus.label,
                    amountPaise = inv.grandTotalPaise,
                    balanceImpactPaise = impact,
                    timestampMillis = inv.effectiveDateMillis,
                    notes = inv.notes,
                    linkedInvoiceId = inv.id
                )
            )
        }
        partyPayments.forEach { pay ->
            val isOutflow = pay.parsedDirection == PaymentDirection.OUTFLOW
            timeline.add(
                SupplierTransactionItem(
                    id = "pay_${pay.id}",
                    kind = SupplierTxKind.PAYMENT,
                    referenceNumber = pay.referenceNumber?.ifBlank { null } ?: pay.parsedPaymentMode.label,
                    secondaryRef = "Against ${pay.invoiceNumber}",
                    statusLabel = if (isOutflow) "PAID (${pay.parsedPaymentMode.label})" else "REFUND (${pay.parsedPaymentMode.label})",
                    amountPaise = pay.amountPaise,
                    balanceImpactPaise = if (isOutflow) -pay.amountPaise else pay.amountPaise,
                    timestampMillis = pay.effectiveDateMillis,
                    notes = pay.notes,
                    linkedInvoiceId = pay.invoiceId
                )
            )
        }

        val invoiceIds = partyInvoices.map { it.id }.toSet()
        auditLogs.filter { it.invoiceId in invoiceIds }.take(15).forEach { aud ->
            timeline.add(
                SupplierTransactionItem(
                    id = "aud_${aud.id}",
                    kind = SupplierTxKind.AUDIT,
                    referenceNumber = aud.invoiceNumber,
                    secondaryRef = aud.actorName,
                    statusLabel = aud.parsedAction.label,
                    amountPaise = 0L,
                    balanceImpactPaise = 0L,
                    timestampMillis = aud.effectiveDateMillis,
                    notes = aud.summary,
                    linkedInvoiceId = aud.invoiceId
                )
            )
        }

        return SupplierLedgerSummary(
            supplier = supplier,
            totalBilledPaise = totalBilled,
            totalReturnsPaise = totalReturns,
            totalPaidPaise = totalPaid,
            computedOutstandingPaise = computedOutstanding,
            openBillsCount = activeBills.count { it.outstandingPaise > 0L },
            openOrdersCount = openOrders.size,
            totalItcPaise = itcSum,
            transactions = timeline.sortedByDescending { it.timestampMillis }
        )
    }

    /**
     * Checks whether a PO is ready to be converted to a finalized purchase bill.
     */
    fun canConvertPurchaseOrder(invoice: Invoice): Boolean =
        invoice.parsedType == InvoiceType.PURCHASE_ORDER &&
            invoice.parsedStatus != InvoiceStatus.CANCELLED &&
            invoice.parsedStatus != InvoiceStatus.PAID
}
