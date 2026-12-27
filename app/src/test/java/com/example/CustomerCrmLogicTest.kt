package com.example

import com.example.data.model.CustomerNote
import com.example.data.model.CustomerNoteType
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.domain.crm.CustomerCrmEngine
import com.example.domain.crm.CustomerSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerCrmLogicTest {

    private val dayMs = CustomerCrmEngine.DAY_MS
    private val nowMs = 1_750_000_000_000L
    private val bizA = "biz_alpha"
    private val bizB = "biz_beta"

    @Test
    fun classifiesAllFiveSegmentsAndMultiSegmentOverlap() {
        val highValueDue = Party(
            id = "c_hv",
            businessId = bizA,
            name = "Apex Traders",
            partyType = PartyType.CUSTOMER.name,
            customerCategory = "Wholesale",
            customerGroup = "Key Accounts",
            registrationDateMillis = nowMs - 120L * dayMs
        )
        val regular = Party(
            id = "c_reg",
            businessId = bizA,
            name = "Metro Hardware",
            partyType = PartyType.CUSTOMER.name,
            registrationDateMillis = nowMs - 90L * dayMs
        )
        val newCust = Party(
            id = "c_new",
            businessId = bizA,
            name = "Fresh Mart",
            partyType = PartyType.CUSTOMER.name,
            registrationDateMillis = nowMs - 5L * dayMs
        )
        val inactive = Party(
            id = "c_inact",
            businessId = bizA,
            name = "Old Corner Shop",
            partyType = PartyType.CUSTOMER.name,
            registrationDateMillis = nowMs - 180L * dayMs
        )
        val supplierOnly = Party(
            id = "s_only",
            businessId = bizA,
            name = "Supplier Co",
            partyType = PartyType.SUPPLIER.name
        )

        val invoices = listOf(
            // c_hv: 2 recent orders totaling ₹80,000, ₹20,000 open -> HIGH_VALUE + REGULAR + OUTSTANDING
            Invoice(
                id = "i1", businessId = bizA, invoiceNumber = "INV-1",
                invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c_hv", partyName = "Apex Traders",
                status = InvoiceStatus.PARTIALLY_PAID.name, grandTotalPaise = 5_000_000L, paidAmountPaise = 3_000_000L,
                invoiceDateMillis = nowMs - 2L * dayMs
            ),
            Invoice(
                id = "i2", businessId = bizA, invoiceNumber = "INV-2",
                invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c_hv", partyName = "Apex Traders",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 3_000_000L, paidAmountPaise = 3_000_000L,
                invoiceDateMillis = nowMs - 20L * dayMs
            ),
            // c_reg: 2 recent small orders paid -> REGULAR only
            Invoice(
                id = "i3", businessId = bizA, invoiceNumber = "INV-3",
                invoiceType = InvoiceType.POS_RECEIPT.name, partyId = "c_reg", partyName = "Metro Hardware",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 1_000_000L, paidAmountPaise = 1_000_000L,
                invoiceDateMillis = nowMs - 4L * dayMs
            ),
            Invoice(
                id = "i4", businessId = bizA, invoiceNumber = "INV-4",
                invoiceType = InvoiceType.POS_RECEIPT.name, partyId = "c_reg", partyName = "Metro Hardware",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 1_200_000L, paidAmountPaise = 1_200_000L,
                invoiceDateMillis = nowMs - 30L * dayMs
            ),
            // c_new: 1 order 3 days ago -> NEW
            Invoice(
                id = "i5", businessId = bizA, invoiceNumber = "INV-5",
                invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c_new", partyName = "Fresh Mart",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 500_000L, paidAmountPaise = 500_000L,
                invoiceDateMillis = nowMs - 3L * dayMs
            ),
            // c_inact: 1 order 90 days ago -> INACTIVE
            Invoice(
                id = "i6", businessId = bizA, invoiceNumber = "INV-6",
                invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c_inact", partyName = "Old Corner Shop",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 800_000L, paidAmountPaise = 800_000L,
                invoiceDateMillis = nowMs - 90L * dayMs
            )
        )

        val all = CustomerCrmEngine.computeAllCustomerMetrics(
            businessId = bizA,
            parties = listOf(highValueDue, regular, newCust, inactive, supplierOnly),
            invoices = invoices,
            paymentTransactions = emptyList(),
            auditLogs = emptyList(),
            customerNotes = emptyList(),
            nowMillis = nowMs
        )

        assertEquals(4, all.size) // supplierOnly excluded
        val byId = all.associateBy { it.customer.id }

        val hvSegs = byId["c_hv"]!!.segments
        assertTrue(CustomerSegment.HIGH_VALUE in hvSegs)
        assertTrue(CustomerSegment.REGULAR in hvSegs)
        assertTrue(CustomerSegment.OUTSTANDING in hvSegs)
        assertFalse(CustomerSegment.INACTIVE in hvSegs)
        assertEquals(2_000_000L, byId["c_hv"]!!.effectiveOutstandingPaise)

        assertTrue(CustomerSegment.REGULAR in byId["c_reg"]!!.segments)
        assertFalse(CustomerSegment.HIGH_VALUE in byId["c_reg"]!!.segments)

        assertTrue(CustomerSegment.NEW in byId["c_new"]!!.segments)
        assertTrue(CustomerSegment.INACTIVE in byId["c_inact"]!!.segments)

        val summary = CustomerCrmEngine.computeCrmSummary(bizA, all)
        assertEquals(4, summary.totalCustomers)
        assertEquals(2_000_000L, summary.totalOutstandingPaise)
        assertEquals(1, summary.segmentCounts[CustomerSegment.HIGH_VALUE])
        assertEquals(1, summary.segmentCounts[CustomerSegment.OUTSTANDING])
        assertEquals(1, summary.segmentCounts[CustomerSegment.NEW])
        assertEquals(1, summary.segmentCounts[CustomerSegment.INACTIVE])
    }

    @Test
    fun aggregatesFrequentProductsPaymentsAndCreditNotes() {
        val cust = Party(
            id = "c1", businessId = bizA, name = "Patel Mart",
            partyType = PartyType.CUSTOMER.name,
            registrationDateMillis = nowMs - 60L * dayMs
        )
        val invoices = listOf(
            Invoice(
                id = "s1", businessId = bizA, invoiceNumber = "INV-10",
                invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c1", partyName = "Patel Mart",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 2_000_000L, paidAmountPaise = 2_000_000L,
                invoiceDateMillis = nowMs - 10L * dayMs,
                lineItems = listOf(
                    InvoiceLineRecord("p1", "LED Bulb", 10_000L, 1_000_000L, 180_000L, unit = "BOX", lineTotalPaise = 1_180_000L),
                    InvoiceLineRecord("p2", "Switch 6A", 50_000L, 700_000L, 120_000L, unit = "PCS", lineTotalPaise = 820_000L)
                )
            ),
            Invoice(
                id = "s2", businessId = bizA, invoiceNumber = "INV-11",
                invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c1", partyName = "Patel Mart",
                status = InvoiceStatus.PAID.name, grandTotalPaise = 1_180_000L, paidAmountPaise = 1_180_000L,
                invoiceDateMillis = nowMs - 2L * dayMs,
                lineItems = listOf(
                    InvoiceLineRecord("p1", "LED Bulb", 10_000L, 1_000_000L, 180_000L, unit = "BOX", lineTotalPaise = 1_180_000L)
                )
            ),
            Invoice(
                id = "cn1", businessId = bizA, invoiceNumber = "CN-1",
                invoiceType = InvoiceType.CREDIT_NOTE.name, partyId = "c1", partyName = "Patel Mart",
                status = InvoiceStatus.ISSUED.name, grandTotalPaise = 180_000L,
                invoiceDateMillis = nowMs - 1L * dayMs
            )
        )
        val payments = listOf(
            PaymentTransaction(
                id = "pay1", businessId = bizA, invoiceId = "s1", invoiceNumber = "INV-10",
                partyId = "c1", direction = PaymentDirection.INFLOW.name,
                paymentMode = PaymentMode.UPI.name, amountPaise = 2_000_000L, paymentDateMillis = nowMs - 10L * dayMs
            )
        )
        val metrics = CustomerCrmEngine.computeCustomerMetrics(
            businessId = bizA,
            customer = cust,
            invoices = invoices,
            paymentTransactions = payments,
            auditLogs = emptyList(),
            customerNotes = emptyList(),
            nowMillis = nowMs
        )

        assertEquals(3_180_000L, metrics.totalPurchasesPaise)
        assertEquals(180_000L, metrics.totalReturnsPaise)
        assertEquals(3_000_000L, metrics.netPurchasesPaise)
        assertEquals(3_180_000L, metrics.totalPaymentsPaise)
        assertEquals(2, metrics.frequentProducts.size)
        assertEquals("p1", metrics.frequentProducts.first().productId)
        assertEquals(2, metrics.frequentProducts.first().orderCount)
        assertEquals(20_000L, metrics.frequentProducts.first().totalQuantityMillis)
        assertEquals(2, metrics.finalizedOrdersCount)
        assertTrue(metrics.ordersPerMonth > 0.0)
        assertNotNull(metrics.lastPurchaseDateMillis)
    }

    @Test
    fun enforcesStrictCrossBusinessIsolationAndAiPatternSnapshotGuard() {
        val foreignCust = Party(id = "c_b", businessId = bizB, name = "Foreign Corp", partyType = PartyType.CUSTOMER.name)
        var threw = false
        try {
            CustomerCrmEngine.computeCustomerMetrics(
                businessId = bizA,
                customer = foreignCust,
                invoices = emptyList(),
                paymentTransactions = emptyList(),
                auditLogs = emptyList(),
                customerNotes = emptyList(),
                nowMillis = nowMs
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected cross-business customer check to throw", threw)

        // Foreign invoices and notes injected into computeCustomerMetrics are stripped out
        val custA = Party(id = "c_a", businessId = bizA, name = "Local Corp", partyType = PartyType.CUSTOMER.name)
        val foreignInv = Invoice(
            id = "inv_b", businessId = bizB, invoiceNumber = "B-1",
            invoiceType = InvoiceType.TAX_INVOICE.name, partyId = "c_a", partyName = "Local Corp",
            status = InvoiceStatus.PAID.name, grandTotalPaise = 9_999_999L, paidAmountPaise = 9_999_999L
        )
        val foreignNote = CustomerNote(
            id = "note_b", businessId = bizB, customerId = "c_a", customerName = "Local Corp",
            noteType = CustomerNoteType.CALL.name, content = "Secret foreign note"
        )
        val m = CustomerCrmEngine.computeCustomerMetrics(
            businessId = bizA,
            customer = custA,
            invoices = listOf(foreignInv),
            paymentTransactions = emptyList(),
            auditLogs = emptyList(),
            customerNotes = listOf(foreignNote),
            nowMillis = nowMs
        )
        assertEquals(0L, m.totalPurchasesPaise)
        assertTrue(m.notes.isEmpty())

        // buildPatternSnapshot rejects mismatched businessId metrics
        val metricsB = CustomerCrmEngine.computeCustomerMetrics(
            businessId = bizB,
            customer = foreignCust,
            invoices = emptyList(),
            paymentTransactions = emptyList(),
            auditLogs = emptyList(),
            customerNotes = emptyList(),
            nowMillis = nowMs
        )
        var snapshotThrew = false
        try {
            CustomerCrmEngine.buildPatternSnapshot(bizA, listOf(m, metricsB), nowMs)
        } catch (_: IllegalArgumentException) {
            snapshotThrew = true
        }
        assertTrue("Expected cross-business AI pattern snapshot to throw", snapshotThrew)

        val validSnapshot = CustomerCrmEngine.buildPatternSnapshot(bizA, listOf(m), nowMs)
        assertEquals(bizA, validSnapshot.businessId)
        assertEquals(1, validSnapshot.totalActiveCustomers)
    }

    @Test
    fun partyAndCustomerNoteCreateMapsExcludeIdAndKeepFields() {
        val party = Party(
            id = "doc_1",
            name = "Shree Ganesh",
            partyType = PartyType.CUSTOMER.name,
            customerCategory = "Wholesale",
            customerGroup = "Key Accounts",
            notes = "VIP buyer",
            registrationDateMillis = nowMs
        )
        val pMap = party.toCreateMap("u1", bizA, listOf("u1"))
        assertFalse(pMap.containsKey("id"))
        assertEquals("Wholesale", pMap["customerCategory"])
        assertEquals("Key Accounts", pMap["customerGroup"])
        assertEquals("VIP buyer", pMap["notes"])
        assertEquals(nowMs, pMap["registrationDateMillis"])

        val note = CustomerNote(
            id = "n_1",
            customerId = "doc_1",
            customerName = "Shree Ganesh",
            noteType = CustomerNoteType.PAYMENT.name,
            content = "Paid ₹5000 cash",
            noteDateMillis = nowMs
        )
        val nMap = note.toCreateMap("u1", bizA, listOf("u1"), "Ritesh")
        assertFalse(nMap.containsKey("id"))
        assertEquals(bizA, nMap["businessId"])
        assertEquals("u1", nMap["actorUid"])
        assertEquals("PAYMENT", nMap["noteType"])
        assertEquals("Ritesh", nMap["actorName"])
    }
}
