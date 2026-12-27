package com.example

import com.example.data.model.InputTaxCreditRecord
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.ItcRecordType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.purchase.PurchaseDomainEngine
import com.example.domain.tax.InvoiceNumberGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseAndSupplierLogicTest {

    @Test
    fun normalizeAndDetectDuplicateSupplierInvoice() {
        assertEquals("INV2627042", PurchaseDomainEngine.normalizeSupplierInvoiceNumber(" inv / 26-27 - 042 "))

        val existing = listOf(
            Invoice(
                id = "bill_1",
                invoiceType = InvoiceType.PURCHASE_BILL.name,
                status = InvoiceStatus.ISSUED.name,
                partyId = "sup_1",
                invoiceNumber = "PUR/26-27/0001",
                supplierInvoiceNumber = "SED-810"
            ),
            Invoice(
                id = "bill_cancelled",
                invoiceType = InvoiceType.PURCHASE_BILL.name,
                status = InvoiceStatus.CANCELLED.name,
                partyId = "sup_1",
                invoiceNumber = "PUR/26-27/0002",
                supplierInvoiceNumber = "SED-999"
            )
        )

        val dup = PurchaseDomainEngine.findDuplicateSupplierInvoice("sup_1", "sed / 810", existing)
        assertNotNull(dup)
        assertEquals("bill_1", dup?.id)

        // Different supplier can reuse the same invoice number
        assertNull(PurchaseDomainEngine.findDuplicateSupplierInvoice("sup_2", "SED-810", existing))
        // Cancelled bill does not block re-recording
        assertNull(PurchaseDomainEngine.findDuplicateSupplierInvoice("sup_1", "SED-999", existing))
    }

    @Test
    fun purchaseOrdersExcludedFromFinancialSummaryAndItc() {
        val po = Invoice(
            id = "po_1",
            invoiceType = InvoiceType.PURCHASE_ORDER.name,
            status = InvoiceStatus.ISSUED.name,
            partyId = "sup_1",
            grandTotalPaise = 50_000_00L,
            taxableTotalPaise = 42_372_88L,
            igstTotalPaise = 7_627_12L,
            paidAmountPaise = 0L
        )
        val billEligible = Invoice(
            id = "bill_1",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            status = InvoiceStatus.PARTIALLY_PAID.name,
            partyId = "sup_1",
            grandTotalPaise = 11_800_00L,
            taxableTotalPaise = 10_000_00L,
            cgstTotalPaise = 900_00L,
            sgstTotalPaise = 900_00L,
            paidAmountPaise = 4_000_00L,
            itcEligible = true
        )
        val billIneligible = Invoice(
            id = "bill_2",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            status = InvoiceStatus.PAID.name,
            partyId = "sup_1",
            grandTotalPaise = 1_180_00L,
            taxableTotalPaise = 1_000_00L,
            cgstTotalPaise = 90_00L,
            sgstTotalPaise = 90_00L,
            paidAmountPaise = 1_180_00L,
            itcEligible = false
        )
        val archivedSupplier = Party(id = "sup_old", partyType = PartyType.SUPPLIER.name, archived = true)
        val activeSupplier = Party(id = "sup_1", partyType = PartyType.SUPPLIER.name, archived = false)

        val summary = FinancialCalculator.computeSummary(
            invoices = listOf(po, billEligible, billIneligible),
            expenses = emptyList(),
            products = emptyList(),
            parties = listOf(activeSupplier, archivedSupplier)
        )

        // FinancialCalculator tracks taxable value (excl. GST) for P&L purchases
        assertEquals(11_000_00L, summary.totalPurchasesPaise)
        assertEquals(7_800_00L, summary.payablesPaise)
        assertEquals(1_800_00L, summary.purchaseItcPaise)
        assertEquals(1, summary.suppliersCount)
    }

    @Test
    fun registerSummarySeparatesItcReversalsAndOpenOrders() {
        val invoices = listOf(
            Invoice(
                id = "po_1",
                invoiceType = InvoiceType.PURCHASE_ORDER.name,
                status = InvoiceStatus.ISSUED.name,
                grandTotalPaise = 20_000_00L
            ),
            Invoice(
                id = "bill_1",
                invoiceType = InvoiceType.PURCHASE_BILL.name,
                status = InvoiceStatus.PARTIALLY_PAID.name,
                grandTotalPaise = 11_800_00L,
                paidAmountPaise = 5_000_00L
            ),
            Invoice(
                id = "dn_1",
                invoiceType = InvoiceType.DEBIT_NOTE.name,
                status = InvoiceStatus.ISSUED.name,
                grandTotalPaise = 1_180_00L,
                paidAmountPaise = 0L
            )
        )
        val payments = listOf(
            PaymentTransaction(
                id = "p_1",
                invoiceType = InvoiceType.PURCHASE_BILL.name,
                direction = PaymentDirection.OUTFLOW.name,
                paymentMode = PaymentMode.BANK_TRANSFER.name,
                amountPaise = 5_000_00L
            )
        )
        val itcRecords = listOf(
            InputTaxCreditRecord(
                id = "itc_1",
                recordType = ItcRecordType.PURCHASE_ITC.name,
                cgstPaise = 900_00L,
                sgstPaise = 900_00L,
                totalItcPaise = 1_800_00L,
                itcEligible = true
            ),
            InputTaxCreditRecord(
                id = "itc_2",
                recordType = ItcRecordType.DEBIT_NOTE_REVERSAL.name,
                cgstPaise = 90_00L,
                sgstPaise = 90_00L,
                totalItcPaise = 180_00L,
                itcEligible = true
            ),
            InputTaxCreditRecord(
                id = "itc_3",
                recordType = ItcRecordType.INELIGIBLE.name,
                igstPaise = 500_00L,
                totalItcPaise = 500_00L,
                itcEligible = false
            )
        )

        val reg = PurchaseDomainEngine.computeRegisterSummary(invoices, payments, itcRecords)
        assertEquals(10_620_00L, reg.netPurchasesPaise)
        assertEquals(5_620_00L, reg.supplierPayablesPaise)
        assertEquals(1, reg.openOrdersCount)
        assertEquals(1_620_00L, reg.netItcTotalPaise)
        assertEquals(810_00L, reg.itcCgstPaise)
        assertEquals(810_00L, reg.itcSgstPaise)
    }

    @Test
    fun supplierLedgerAndPoSeriesAndConversionRules() {
        val supplier = Party(
            id = "sup_1",
            name = "Surat Distributors",
            partyType = PartyType.SUPPLIER.name,
            openingBalancePaise = 1_000_00L
        )
        val poOpen = Invoice(
            id = "po_open",
            partyId = "sup_1",
            invoiceType = InvoiceType.PURCHASE_ORDER.name,
            status = InvoiceStatus.ISSUED.name,
            grandTotalPaise = 5_000_00L
        )
        val poConverted = poOpen.copy(id = "po_done", status = InvoiceStatus.PAID.name)
        val bill = Invoice(
            id = "bill_1",
            partyId = "sup_1",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            status = InvoiceStatus.PARTIALLY_PAID.name,
            grandTotalPaise = 10_000_00L,
            paidAmountPaise = 3_000_00L
        )
        val dn = Invoice(
            id = "dn_1",
            partyId = "sup_1",
            invoiceType = InvoiceType.DEBIT_NOTE.name,
            status = InvoiceStatus.ISSUED.name,
            grandTotalPaise = 2_000_00L
        )
        val pay = PaymentTransaction(
            id = "pay_1",
            partyId = "sup_1",
            invoiceId = "bill_1",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            direction = PaymentDirection.OUTFLOW.name,
            amountPaise = 3_000_00L
        )

        val ledger = PurchaseDomainEngine.buildSupplierLedger(supplier, listOf(poOpen, poConverted, bill, dn), listOf(pay), emptyList())
        // 1,000 opening + 10,000 billed - 2,000 return - 3,000 paid = 6,000
        assertEquals(6_000_00L, ledger.computedOutstandingPaise)
        assertEquals(1, ledger.openOrdersCount)
        assertEquals(1, ledger.openBillsCount)

        assertTrue(PurchaseDomainEngine.canConvertPurchaseOrder(poOpen))
        assertFalse(PurchaseDomainEngine.canConvertPurchaseOrder(poConverted))
        assertEquals("PO", InvoiceNumberGenerator.resolveSeriesPrefix("BKE", InvoiceType.PURCHASE_ORDER))
    }
}
