package com.example

import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Product
import com.example.data.model.SupplyType
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstLineInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class GstAndFinancialCalculatorTest {
    @Test
    fun gstinValidation_detectsValidAndInvalidGstins() {
        val valid = GstCalculator.validateGstin("27aabcs1429b1zs")
        assertTrue(valid.isValid)
        assertEquals("27", valid.stateCode)
        assertEquals("Maharashtra", valid.state?.name)

        val invalidLength = GstCalculator.validateGstin("27AABCS")
        assertFalse(invalidLength.isValid)

        val invalidState = GstCalculator.validateGstin("99AABCS1429B1ZS")
        assertFalse(invalidState.isValid)
    }

    @Test
    fun intraStateExclusiveGst_splitsCgstAndSgstEvenly() {
        val result = GstCalculator.calculateLineItem(
            input = GstLineInput(
                description = "Modular Switch",
                quantity = BigDecimal("2"),
                unitPriceRupees = BigDecimal("1000"),
                gstRatePercent = 18,
                taxInclusive = false
            ),
            supplierStateCode = "27",
            placeOfSupplyStateCode = "27"
        )
        assertEquals(SupplyType.INTRA_STATE, result.supplyType)
        assertEquals(200_000L, result.taxableAmountPaise)
        assertEquals(18_000L, result.cgstPaise)
        assertEquals(18_000L, result.sgstPaise)
        assertEquals(0L, result.igstPaise)
        assertEquals(236_000L, result.lineTotalPaise)
    }

    @Test
    fun interStateInclusiveGst_extractsTaxableAndIgstDeterministically() {
        val result = GstCalculator.calculateLineItem(
            input = GstLineInput(
                description = "LED Pack",
                quantity = BigDecimal("1"),
                unitPriceRupees = BigDecimal("1180"),
                gstRatePercent = 18,
                taxInclusive = true
            ),
            supplierStateCode = "27",
            placeOfSupplyStateCode = "24"
        )
        assertEquals(SupplyType.INTER_STATE, result.supplyType)
        assertEquals(100_000L, result.taxableAmountPaise)
        assertEquals(0L, result.cgstPaise)
        assertEquals(0L, result.sgstPaise)
        assertEquals(18_000L, result.igstPaise)
        assertEquals(118_000L, result.lineTotalPaise)
    }

    @Test
    fun financialCalculator_computesDeterministicProfitAndGstNet() {
        val invoices = listOf(
            Invoice(
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PAID.name,
                taxableTotalPaise = 500_000L,
                cgstTotalPaise = 45_000L,
                sgstTotalPaise = 45_000L,
                grandTotalPaise = 590_000L,
                paidAmountPaise = 590_000L
            ),
            Invoice(
                invoiceType = InvoiceType.PURCHASE_BILL.name,
                status = InvoiceStatus.ISSUED.name,
                taxableTotalPaise = 300_000L,
                igstTotalPaise = 54_000L,
                grandTotalPaise = 354_000L,
                paidAmountPaise = 100_000L
            )
        )
        val expenses = listOf(
            Expense(amountPaise = 50_000L, gstInputCreditPaise = 9_000L)
        )
        val products = listOf(
            Product(
                active = true,
                stockQuantityMillis = 10_000L,
                reorderLevelMillis = 15_000L,
                purchasePricePaise = 1_000L
            )
        )

        val summary = FinancialCalculator.computeSummary(invoices, expenses, products, emptyList())
        assertEquals(500_000L, summary.totalSalesPaise)
        assertEquals(300_000L, summary.totalPurchasesPaise)
        assertEquals(200_000L, summary.grossProfitPaise)
        assertEquals(150_000L, summary.netProfitPaise)
        assertEquals(90_000L, summary.outputGstPaise)
        assertEquals(63_000L, summary.inputGstCreditPaise)
        assertEquals(27_000L, summary.netGstPayablePaise)
        assertEquals(1, summary.lowStockCount)
        assertEquals(10_000L, summary.inventoryValuationPaise)
    }
}
