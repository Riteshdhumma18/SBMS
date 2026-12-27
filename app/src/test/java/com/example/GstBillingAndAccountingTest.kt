package com.example

import com.example.data.model.BusinessProfile
import com.example.data.model.IndianStates
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.SupplyType
import com.example.data.model.TaxSupplyCategory
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstLineInput
import com.example.domain.tax.GstRuleConfig
import com.example.domain.tax.InvoiceNumberGenerator
import com.example.domain.tax.ManualGstComplianceGateway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

class GstBillingAndAccountingTest {

    @Test
    fun intraUtSupply_splitsCgstAndUtgstEvenlyForUtWithoutLegislature() {
        assertTrue(IndianStates.usesUtgst("04")) // Chandigarh
        assertTrue(IndianStates.usesUtgst("38")) // Ladakh
        assertFalse(IndianStates.usesUtgst("07")) // Delhi has legislature -> SGST

        val result = GstCalculator.calculateLineItem(
            input = GstLineInput(
                description = "Hardware Kit",
                quantity = BigDecimal("1"),
                unitPriceRupees = BigDecimal("1000"),
                gstRatePercent = 18
            ),
            supplierStateCode = "04",
            placeOfSupplyStateCode = "04"
        )
        assertEquals(SupplyType.INTRA_UT, result.supplyType)
        assertEquals(100_000L, result.taxableAmountPaise)
        assertEquals(9_000L, result.cgstPaise)
        assertEquals(0L, result.sgstPaise)
        assertEquals(9_000L, result.utgstPaise)
        assertEquals(0L, result.igstPaise)
        assertEquals(118_000L, result.lineTotalPaise)
    }

    @Test
    fun exemptNilAndZeroRated_applyZeroTaxAcrossStates() {
        listOf(TaxSupplyCategory.EXEMPT, TaxSupplyCategory.NIL_RATED, TaxSupplyCategory.ZERO_RATED).forEach { cat ->
            val result = GstCalculator.calculateLineItem(
                input = GstLineInput(
                    description = "Fresh Milk",
                    quantity = BigDecimal("2"),
                    unitPriceRupees = BigDecimal("100"),
                    gstRatePercent = 18,
                    supplyCategory = cat
                ),
                supplierStateCode = "27",
                placeOfSupplyStateCode = "24"
            )
            assertEquals(SupplyType.EXEMPT_ZERO, result.supplyType)
            assertEquals(20_000L, result.taxableAmountPaise)
            assertEquals(0L, result.totalGstPaise)
            assertEquals(20_000L, result.lineTotalPaise)
        }
    }

    @Test
    fun cessAndInclusivePricing_splitTaxableGstAndCessDeterministically() {
        // 28% GST + 12% Cess = 40% total tax on inclusive Rs. 1400 -> Taxable Rs. 1000, GST Rs. 280, Cess Rs. 120
        val result = GstCalculator.calculateLineItem(
            input = GstLineInput(
                description = "Aerated Beverage",
                quantity = BigDecimal("1"),
                unitPriceRupees = BigDecimal("1400"),
                gstRatePercent = 28,
                cessPercent = BigDecimal("12"),
                taxInclusive = true
            ),
            supplierStateCode = "27",
            placeOfSupplyStateCode = "29"
        )
        assertEquals(SupplyType.INTER_STATE, result.supplyType)
        assertEquals(100_000L, result.taxableAmountPaise)
        assertEquals(28_000L, result.igstPaise)
        assertEquals(12_000L, result.cessPaise)
        assertEquals(40_000L, result.totalGstPaise)
        assertEquals(140_000L, result.lineTotalPaise)
    }

    @Test
    fun itemAndInvoiceLevelDiscounts_allocateProRataAcrossMultiSlabCartWithRoundOff() {
        val computation = GstCalculator.summarizeInvoice(
            lines = listOf(
                GstLineInput(
                    description = "5% Grocery Item",
                    quantity = BigDecimal("2"),
                    unitPriceRupees = BigDecimal("500"), // Gross 1000
                    discountPercent = BigDecimal("10"), // -100 -> Net 900
                    gstRatePercent = 5
                ),
                GstLineInput(
                    description = "18% Electronics Item",
                    quantity = BigDecimal("1"),
                    unitPriceRupees = BigDecimal("1200"), // Gross 1200
                    discountRupees = BigDecimal("100"), // -100 -> Net 1100
                    gstRatePercent = 18
                )
            ),
            supplierStateCode = "27",
            placeOfSupplyStateCode = "27",
            invoiceDiscountRupees = BigDecimal("200"), // 10% of 2000 net -> 90 off line 1 (810), 110 off line 2 (990)
            config = GstRuleConfig(enableRoundOff = true)
        )

        // Line 1 taxable 81,000p -> GST 5% = 4,050p (CGST 2,025 + SGST 2,025)
        // Line 2 taxable 99,000p -> GST 18% = 17,820p (CGST 8,910 + SGST 8,910)
        // Total taxable = 180,000p; Total GST = 21,870p; Raw grand = 201,870p -> Round off +30p -> 201,900p
        assertEquals(180_000L, computation.taxableTotalPaise)
        assertEquals(10_935L, computation.cgstTotalPaise)
        assertEquals(10_935L, computation.sgstTotalPaise)
        assertEquals(21_870L, computation.totalGstPaise)
        assertEquals(20_000L, computation.itemDiscountTotalPaise)
        assertEquals(20_000L, computation.invoiceDiscountPaise)
        assertEquals(30L, computation.roundOffPaise)
        assertEquals(201_900L, computation.grandTotalPaise)
        assertEquals(2, computation.slabSummaries.size)
    }

    @Test
    fun gstinChecksumValidation_enforcesMod36WhenStrict() {
        val base14 = "27AABCU9603R1Z"
        val checkDigit = GstCalculator.computeGstinCheckDigit(base14)!!
        val validGstin = base14 + checkDigit
        val badGstin = base14 + (if (checkDigit == '0') '1' else '0')

        val ok = GstCalculator.validateGstin(validGstin, strictChecksum = true)
        assertTrue(ok.isValid)
        assertTrue(ok.isChecksumValid)

        val strictFail = GstCalculator.validateGstin(badGstin, strictChecksum = true)
        assertFalse(strictFail.isValid)
        assertFalse(strictFail.isChecksumValid)

        val lenientWarn = GstCalculator.validateGstin(badGstin, strictChecksum = false)
        assertTrue(lenientWarn.isValid)
        assertFalse(lenientWarn.isChecksumValid)
    }

    @Test
    fun invoiceNumberGenerator_computesIndianFinancialYearRolloverAndSeries() {
        val calMar31 = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.MARCH, 31, 23, 50, 0)
        }
        val calApr01 = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.APRIL, 1, 0, 10, 0)
        }
        assertEquals("25-26", InvoiceNumberGenerator.computeFinancialYearCode(calMar31.timeInMillis, 4))
        assertEquals("26-27", InvoiceNumberGenerator.computeFinancialYearCode(calApr01.timeInMillis, 4))
        assertEquals("26", InvoiceNumberGenerator.computeFinancialYearCode(calMar31.timeInMillis, 1))

        assertEquals("BKE/26-27/0001", InvoiceNumberGenerator.formatInvoiceNumber("bke", "26-27", 1L, InvoiceType.TAX_INVOICE))
        assertEquals("BKECN/26-27/0012", InvoiceNumberGenerator.formatInvoiceNumber("BKE", "26-27", 12L, InvoiceType.CREDIT_NOTE))
        assertEquals("BKEB/26-27/0005", InvoiceNumberGenerator.formatInvoiceNumber("BKE", "26-27", 5L, InvoiceType.BILL_OF_SUPPLY))
        assertEquals("BKE_2627", InvoiceNumberGenerator.counterDocumentId("BKE", "26-27", InvoiceType.POS_RECEIPT))
    }

    @Test
    fun financialCalculator_excludesDraftAndCancelled_handlesCreditNotesAndRealPaymentInflows() {
        val invoices = listOf(
            // Finalized Credit Sale (paid 0 -> MUST NOT count as cash collected!)
            Invoice(
                id = "inv1",
                invoiceNumber = "BKE/26-27/0001",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.ISSUED.name,
                taxableTotalPaise = 100_000L,
                cgstTotalPaise = 9_000L,
                sgstTotalPaise = 9_000L,
                grandTotalPaise = 118_000L,
                paidAmountPaise = 0L,
                paymentMethod = PaymentMode.CREDIT.name
            ),
            // Partial paid sale
            Invoice(
                id = "inv2",
                invoiceNumber = "BKE/26-27/0002",
                invoiceType = InvoiceType.POS_RECEIPT.name,
                status = InvoiceStatus.PARTIALLY_PAID.name,
                taxableTotalPaise = 50_000L,
                cgstTotalPaise = 4_500L,
                sgstTotalPaise = 4_500L,
                grandTotalPaise = 59_000L,
                paidAmountPaise = 20_000L,
                paymentMethod = PaymentMode.UPI.name
            ),
            // Draft invoice -> MUST be completely excluded
            Invoice(
                id = "inv_draft",
                invoiceNumber = "DRF-BKE-00001",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.DRAFT.name,
                taxableTotalPaise = 999_900L,
                cgstTotalPaise = 89_991L,
                sgstTotalPaise = 89_991L,
                grandTotalPaise = 1_179_882L,
                paidAmountPaise = 0L
            ),
            // Cancelled invoice -> MUST be completely excluded
            Invoice(
                id = "inv_cancel",
                invoiceNumber = "BKE/26-27/0003",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.CANCELLED.name,
                taxableTotalPaise = 800_000L,
                igstTotalPaise = 144_000L,
                grandTotalPaise = 944_000L,
                paidAmountPaise = 0L
            ),
            // Credit note return reversing 20,000 taxable + 3,600 GST = 23,600
            Invoice(
                id = "cn1",
                invoiceNumber = "BKECN/26-27/0001",
                invoiceType = InvoiceType.CREDIT_NOTE.name,
                status = InvoiceStatus.PAID.name,
                taxableTotalPaise = 20_000L,
                cgstTotalPaise = 1_800L,
                sgstTotalPaise = 1_800L,
                grandTotalPaise = 23_600L,
                paidAmountPaise = 23_600L
            )
        )

        val payments = listOf(
            PaymentTransaction(
                id = "pay1",
                invoiceId = "inv2",
                direction = PaymentDirection.INFLOW.name,
                paymentMode = PaymentMode.UPI.name,
                amountPaise = 20_000L
            ),
            // Credit placeholder or zero payment doesn't appear, and outflow isn't counted as cash inflow
            PaymentTransaction(
                id = "pay_refund",
                invoiceId = "cn1",
                direction = PaymentDirection.OUTFLOW.name,
                paymentMode = PaymentMode.CASH.name,
                amountPaise = 23_600L
            )
        )

        val summary = FinancialCalculator.computeSummary(
            invoices = invoices,
            expenses = emptyList(),
            products = emptyList(),
            parties = emptyList(),
            paymentTransactions = payments
        )

        // Sales = (100,000 + 50,000) - 20,000 = 130,000
        assertEquals(130_000L, summary.totalSalesPaise)
        // Output GST = (18,000 + 9,000) - 3,600 = 23,400
        assertEquals(23_400L, summary.outputGstPaise)
        // Receivables = 118,000 (inv1) + 39,000 (inv2) = 157,000 (Draft & Cancelled excluded)
        assertEquals(157_000L, summary.receivablesPaise)
        // Real collected cash inflow = only pay1 (20,000)
        assertEquals(20_000L, summary.collectedCashInflowPaise)
    }

    @Test
    fun manualGstComplianceGateway_producesEinvoiceDraftWithoutClaimingLiveFiling() {
        val biz = BusinessProfile(
            name = "Bharat Traders",
            stateCode = "27",
            gstin = "27AABCB1234D1Z5"
        )
        val inv = Invoice(
            invoiceNumber = "BKE/26-27/0001",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            partyName = "Patel Supermart",
            placeOfSupplyStateCode = "24",
            supplyType = SupplyType.INTER_STATE.name,
            customerGstin = "24AAACP8821K1Z9",
            taxableTotalPaise = 100_000L,
            igstTotalPaise = 18_000L,
            grandTotalPaise = 118_000L
        )
        val report = ManualGstComplianceGateway.buildEinvoiceDraft(biz, inv)
        assertTrue(report.isB2BEligible)
        assertFalse(report.irpIntegrationConfigured)
        assertEquals("NOT_GENERATED_LOCAL_APP", report.payload.irnStatus)
        assertEquals("INTER", report.payload.supplyTypeCode)
    }
}
