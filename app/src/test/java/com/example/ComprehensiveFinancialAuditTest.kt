package com.example

import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseStatus
import com.example.data.model.FifoCostLot
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalStatus
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.StandardChartOfAccounts
import com.example.data.model.StockCostingMethod
import com.example.data.model.SupplyType
import com.example.data.model.TaxSupplyCategory
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.accounting.AccountingBasis
import com.example.domain.accounting.DateRangeWindow
import com.example.domain.accounting.DoubleEntryEngine
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.accounting.FinancialReportEngine
import com.example.domain.accounting.ReportFilterState
import com.example.domain.inventory.InventoryCostingEngine
import com.example.domain.purchase.PurchaseDomainEngine
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstLineInput
import com.example.domain.tax.GstRuleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * End-to-end financial audit suite verifying all 10 mandated calculation categories:
 * GST, discounts, invoice totals, sales returns, purchase returns, inventory adjustments,
 * payment allocation, outstanding balances, double-entry accounting, and P&L statements.
 */
class ComprehensiveFinancialAuditTest {

    // 1. GST calculations
    @Test
    fun gst_intraStateInterStateUtAndTaxInclusive_areExact() {
        val line = GstLineInput(
            description = "Laptop",
            hsnSacCode = "8471",
            quantity = BigDecimal("1"),
            unitPriceRupees = BigDecimal("1000"),
            gstRatePercent = 18
        )
        // Intra-state (27 -> 27): CGST 9% + SGST 9%
        val intra = GstCalculator.calculateLineItem(line, "27", "27")
        assertEquals(SupplyType.INTRA_STATE, intra.supplyType)
        assertEquals(100_000L, intra.taxableAmountPaise)
        assertEquals(9_000L, intra.cgstPaise)
        assertEquals(9_000L, intra.sgstPaise)
        assertEquals(0L, intra.igstPaise)
        assertEquals(118_000L, intra.lineTotalPaise)

        // Inter-state (27 -> 29): IGST 18%
        val inter = GstCalculator.calculateLineItem(line, "27", "29")
        assertEquals(SupplyType.INTER_STATE, inter.supplyType)
        assertEquals(0L, inter.cgstPaise)
        assertEquals(0L, inter.sgstPaise)
        assertEquals(18_000L, inter.igstPaise)
        assertEquals(118_000L, inter.lineTotalPaise)

        // Intra-UT (04 -> 04 Chandigarh): CGST 9% + UTGST 9%
        val ut = GstCalculator.calculateLineItem(line, "04", "04")
        assertEquals(SupplyType.INTRA_UT, ut.supplyType)
        assertEquals(9_000L, ut.cgstPaise)
        assertEquals(9_000L, ut.utgstPaise)
        assertEquals(0L, ut.sgstPaise)

        // Tax-inclusive reverse extraction (₹1,180 incl 18% -> ₹1,000 taxable + ₹180 GST)
        val inclusive = GstCalculator.calculateLineItem(
            line.copy(unitPriceRupees = BigDecimal("1180"), taxInclusive = true),
            "27",
            "27"
        )
        assertEquals(100_000L, inclusive.taxableAmountPaise)
        assertEquals(18_000L, inclusive.totalGstPaise)
        assertEquals(118_000L, inclusive.lineTotalPaise)

        // Exempt item carries zero tax even when rate slab is non-zero
        val exempt = GstCalculator.calculateLineItem(
            line.copy(supplyCategory = TaxSupplyCategory.EXEMPT),
            "27",
            "27"
        )
        assertEquals(SupplyType.EXEMPT_ZERO, exempt.supplyType)
        assertEquals(0L, exempt.totalGstPaise)
    }

    // 2. Discounts
    @Test
    fun discounts_linePercentFlatAndClamping_preventNegativeTaxable() {
        val line = GstLineInput(
            description = "AC Unit",
            quantity = BigDecimal("2"),
            unitPriceRupees = BigDecimal("500"),
            discountPercent = BigDecimal("10"), // ₹100
            discountRupees = BigDecimal("50"),   // ₹50 -> total ₹150 off ₹1000 = ₹850
            gstRatePercent = 18
        )
        val res = GstCalculator.calculateLineItem(line, "27", "27")
        assertEquals(85_000L, res.taxableAmountPaise)
        assertEquals(15_300L, res.totalGstPaise)
        assertEquals(100_300L, res.lineTotalPaise)

        // Excessive discount clamps cleanly to 0 taxable and 0 GST
        val overDiscounted = GstCalculator.calculateLineItem(
            line.copy(discountRupees = BigDecimal("9999")),
            "27",
            "27"
        )
        assertEquals(0L, overDiscounted.taxableAmountPaise)
        assertEquals(0L, overDiscounted.totalGstPaise)
        assertEquals(0L, overDiscounted.lineTotalPaise)
    }

    // 3. Invoice totals & round-off
    @Test
    fun invoiceTotals_mixedSlabsAndInvoiceDiscount_balanceExactly() {
        val l1 = GstLineInput(description = "Rice", quantity = BigDecimal("2"), unitPriceRupees = BigDecimal("100.33"), gstRatePercent = 5)
        val l2 = GstLineInput(description = "Blender", quantity = BigDecimal("1"), unitPriceRupees = BigDecimal("1000"), gstRatePercent = 18)
        val summary = GstCalculator.summarizeInvoice(
            lines = listOf(l1, l2),
            supplierStateCode = "27",
            placeOfSupplyStateCode = "27",
            invoiceDiscountRupees = BigDecimal("20"),
            config = GstRuleConfig(enableRoundOff = true)
        )
        assertEquals(
            summary.taxableTotalPaise + summary.totalGstPaise + summary.roundOffPaise,
            summary.grandTotalPaise
        )
        assertEquals(
            summary.cgstTotalPaise + summary.sgstTotalPaise + summary.utgstTotalPaise + summary.igstTotalPaise + summary.cessTotalPaise,
            summary.totalGstPaise
        )
        assertTrue(kotlin.math.abs(summary.roundOffPaise) <= 50L)
    }

    // 4. Sales returns (Credit Notes)
    @Test
    fun salesReturns_reduceNetSalesOutputGstAndReceivables() {
        val sale = Invoice(
            id = "s1",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.ISSUED.name,
            taxableTotalPaise = 200_000L,
            cgstTotalPaise = 18_000L,
            sgstTotalPaise = 18_000L,
            grandTotalPaise = 236_000L,
            paidAmountPaise = 0L
        )
        val creditNote = Invoice(
            id = "cn1",
            invoiceType = InvoiceType.CREDIT_NOTE.name,
            status = InvoiceStatus.ISSUED.name,
            originalInvoiceId = "s1",
            taxableTotalPaise = 50_000L,
            cgstTotalPaise = 4_500L,
            sgstTotalPaise = 4_500L,
            grandTotalPaise = 59_000L,
            paidAmountPaise = 0L
        )
        val summary = FinancialCalculator.computeSummary(
            invoices = listOf(sale, creditNote),
            expenses = emptyList(),
            products = emptyList(),
            parties = emptyList()
        )
        assertEquals(150_000L, summary.totalSalesPaise)
        assertEquals(27_000L, summary.outputGstPaise)
        assertEquals(177_000L, summary.receivablesPaise)
    }

    // 5. Purchase returns (Debit Notes)
    @Test
    fun purchaseReturns_reduceNetPurchasesItcAndPayables() {
        val bill = Invoice(
            id = "pb1",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            status = InvoiceStatus.ISSUED.name,
            taxableTotalPaise = 400_000L,
            cgstTotalPaise = 36_000L,
            sgstTotalPaise = 36_000L,
            itcEligible = true,
            itcCgstPaise = 36_000L,
            itcSgstPaise = 36_000L,
            grandTotalPaise = 472_000L,
            paidAmountPaise = 100_000L
        )
        val debitNote = Invoice(
            id = "dn1",
            invoiceType = InvoiceType.DEBIT_NOTE.name,
            status = InvoiceStatus.ISSUED.name,
            originalInvoiceId = "pb1",
            taxableTotalPaise = 100_000L,
            cgstTotalPaise = 9_000L,
            sgstTotalPaise = 9_000L,
            itcEligible = true,
            itcCgstPaise = 9_000L,
            itcSgstPaise = 9_000L,
            grandTotalPaise = 118_000L,
            paidAmountPaise = 0L
        )
        val summary = FinancialCalculator.computeSummary(
            invoices = listOf(bill, debitNote),
            expenses = emptyList(),
            products = emptyList(),
            parties = emptyList()
        )
        assertEquals(300_000L, summary.totalPurchasesPaise)
        assertEquals(54_000L, summary.purchaseItcPaise)
        assertEquals(254_000L, summary.payablesPaise)

        val reg = PurchaseDomainEngine.computeRegisterSummary(listOf(bill, debitNote), emptyList(), emptyList())
        assertEquals(354_000L, reg.netPurchasesPaise)
        assertEquals(54_000L, reg.netItcTotalPaise)
    }

    // 6. Inventory adjustments (WAC & FIFO)
    @Test
    fun inventoryAdjustments_wacAndFifoValuationMatchCostBasis() {
        val wac = InventoryCostingEngine.strategyFor(StockCostingMethod.WEIGHTED_AVERAGE)
        val afterInward = wac.applyInward(
            currentStockMillis = 10_000L,
            currentWacPaise = 100_00L, // ₹100
            currentLots = emptyList(),
            addedQtyMillis = 10_000L,
            unitCostPaise = 200_00L,   // ₹200
            timestampMillis = 1_000L,
            referenceId = "PB-1"
        )
        assertEquals(20_000L, afterInward.newStockMillis)
        assertEquals(150_00L, afterInward.newWeightedAvgCostPaise)

        val afterOutward = wac.applyOutward(
            currentStockMillis = afterInward.newStockMillis,
            currentWacPaise = afterInward.newWeightedAvgCostPaise,
            currentLots = afterInward.updatedFifoLots,
            removedQtyMillis = 5_000L
        )
        assertEquals(15_000L, afterOutward.newStockMillis)
        assertEquals(75_000L, afterOutward.consumedCostOfGoodsPaise) // 5 * ₹150

        val fifo = InventoryCostingEngine.strategyFor(StockCostingMethod.FIFO)
        val fifoOut = fifo.applyOutward(
            currentStockMillis = 15_000L,
            currentWacPaise = 120_00L,
            currentLots = listOf(
                FifoCostLot(qtyMillis = 10_000L, unitCostPaise = 100_00L, purchasedAtMillis = 1L, referenceId = "L1"),
                FifoCostLot(qtyMillis = 5_000L, unitCostPaise = 160_00L, purchasedAtMillis = 2L, referenceId = "L2")
            ),
            removedQtyMillis = 12_000L
        )
        assertEquals(3_000L, fifoOut.newStockMillis)
        // 10 * ₹100 + 2 * ₹160 = ₹1,320
        assertEquals(132_000L, fifoOut.consumedCostOfGoodsPaise)
        // Outward exceeding stock never produces negative quantity
        val clamped = fifo.applyOutward(3_000L, 160_00L, fifoOut.updatedFifoLots, 50_000L)
        assertEquals(0L, clamped.newStockMillis)
    }

    // 7 & 8. Payment allocation & outstanding balances
    @Test
    fun paymentAllocationAndOutstanding_excludeDraftCancelledPoAndCreditPlaceholder() {
        val inv = Invoice(
            id = "i1",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.PARTIALLY_PAID.name,
            grandTotalPaise = 500_000L,
            paidAmountPaise = 200_000L,
            taxableTotalPaise = 423_729L
        )
        val draft = Invoice(
            id = "d1",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.DRAFT.name,
            grandTotalPaise = 999_000L,
            taxableTotalPaise = 999_000L
        )
        val cancelled = Invoice(
            id = "c1",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.CANCELLED.name,
            grandTotalPaise = 888_000L,
            taxableTotalPaise = 888_000L
        )
        val po = Invoice(
            id = "po1",
            invoiceType = InvoiceType.PURCHASE_ORDER.name,
            status = InvoiceStatus.ISSUED.name,
            grandTotalPaise = 777_000L,
            taxableTotalPaise = 777_000L
        )
        val payUpi = PaymentTransaction(
            id = "pt1",
            invoiceId = "i1",
            direction = PaymentDirection.INFLOW.name,
            paymentMode = PaymentMode.UPI.name,
            amountPaise = 120_000L
        )
        val payCash = PaymentTransaction(
            id = "pt2",
            invoiceId = "i1",
            direction = PaymentDirection.INFLOW.name,
            paymentMode = PaymentMode.CASH.name,
            amountPaise = 80_000L
        )
        val payCredit = PaymentTransaction(
            id = "pt3",
            invoiceId = "i1",
            direction = PaymentDirection.INFLOW.name,
            paymentMode = PaymentMode.CREDIT.name,
            amountPaise = 300_000L
        )

        val summary = FinancialCalculator.computeSummary(
            invoices = listOf(inv, draft, cancelled, po),
            expenses = emptyList(),
            products = emptyList(),
            parties = emptyList(),
            paymentTransactions = listOf(payUpi, payCash, payCredit)
        )
        assertEquals(200_000L, summary.collectedCashInflowPaise)
        assertEquals(300_000L, summary.receivablesPaise)
        assertEquals(423_729L, summary.totalSalesPaise)
        assertEquals(1, summary.totalInvoicesCount)
    }

    // 9. Double-entry accounting & reversal
    @Test
    fun doubleEntryAccounting_balancedJournalsReversalAndGstSeparation() {
        val expense = Expense(
            id = "exp1",
            title = "Office Rent",
            category = ExpenseCategory.RENT.name,
            amountPaise = 100_000L,
            cgstPaise = 9_000L,
            sgstPaise = 9_000L,
            gstInputCreditPaise = 18_000L,
            paymentMode = PaymentMode.BANK_TRANSFER.name,
            status = ExpenseStatus.POSTED.name
        )
        val jv = DoubleEntryEngine.buildExpenseJournal(expense, "JV-1", "biz_1")
        assertEquals(jv.totalDebitPaise, jv.totalCreditPaise)
        assertEquals(118_000L, jv.totalDebitPaise)
        // GST ITC must sit in asset accounts, NOT lumped into Rent Expense
        val expDebit = jv.lines.first { it.accountCode == StandardChartOfAccounts.EXP_RENT.code }.debitPaise
        val itcCgst = jv.lines.first { it.accountCode == StandardChartOfAccounts.GST_ITC_CGST.code }.debitPaise
        val itcSgst = jv.lines.first { it.accountCode == StandardChartOfAccounts.GST_ITC_SGST.code }.debitPaise
        assertEquals(100_000L, expDebit)
        assertEquals(9_000L, itcCgst)
        assertEquals(9_000L, itcSgst)

        // Reversal swaps debit/credit lines identically and keeps books balanced
        val reversal = DoubleEntryEngine.buildReversalJournal(
            original = jv,
            entryNumber = "JV-REV-1",
            reason = "Duplicate rent entry",
            actorUid = "u1",
            actorName = "Owner"
        )
        assertEquals(reversal.totalDebitPaise, reversal.totalCreditPaise)
        assertEquals(JournalStatus.POSTED, reversal.parsedStatus)
        val tb = DoubleEntryEngine.computeTrialBalance(businessId = "biz_1", journals = listOf(jv, reversal))
        assertTrue(tb.isBalanced)
        assertEquals(tb.totalDebitsPaise, tb.totalCreditsPaise)

        // Unbalanced manual entry is rejected
        var threw = false
        try {
            DoubleEntryEngine.buildManualJournal(
                businessId = "biz_1",
                entryNumber = "JV-BAD",
                narration = "Should fail",
                lines = listOf(
                    jv.lines.first().copy(debitPaise = 500L, creditPaise = 0L),
                    jv.lines.last().copy(debitPaise = 0L, creditPaise = 400L)
                ),
                actorUid = "u1",
                actorName = "Owner"
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    // 10. Profit and Loss (Accrual vs Cash, COGS-aware, zero double counting)
    @Test
    fun profitAndLoss_accrualUsesCogsAndSeparatesCashBasisAndReturns() {
        val now = 1_750_000_000_000L
        val prod = Product(
            id = "p1",
            name = "Speaker",
            purchasePricePaise = 60_000L, // ₹600 cost
            sellingPricePaise = 100_000L, // ₹1000 sell
            stockQuantityMillis = 5_000L
        )
        val sale = Invoice(
            id = "inv1",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.PARTIALLY_PAID.name,
            taxableTotalPaise = 200_000L, // 2 units sold
            cgstTotalPaise = 18_000L,
            sgstTotalPaise = 18_000L,
            grandTotalPaise = 236_000L,
            paidAmountPaise = 118_000L, // Half collected
            invoiceDateMillis = now,
            lineItems = listOf(
                InvoiceLineRecord(
                    productId = "p1",
                    productName = "Speaker",
                    quantityMillis = 2_000L,
                    taxablePaise = 200_000L,
                    lineTotalPaise = 236_000L
                )
            )
        )
        val ret = Invoice(
            id = "cn1",
            invoiceType = InvoiceType.CREDIT_NOTE.name,
            status = InvoiceStatus.ISSUED.name,
            originalInvoiceId = "inv1",
            taxableTotalPaise = 50_000L,
            cgstTotalPaise = 4_500L,
            sgstTotalPaise = 4_500L,
            grandTotalPaise = 59_000L,
            invoiceDateMillis = now
        )
        val exp = Expense(
            id = "e1",
            title = "Packaging",
            category = ExpenseCategory.PACKAGING.name,
            amountPaise = 20_000L,
            gstInputCreditPaise = 3_600L,
            paymentMode = PaymentMode.UPI.name,
            expenseDateMillis = now
        )
        val snapshot = WorkspaceSnapshot(
            products = listOf(prod),
            invoices = listOf(sale, ret),
            expenses = listOf(exp),
            paymentTransactions = listOf(
                PaymentTransaction(
                    id = "p_in",
                    invoiceId = "inv1",
                    direction = PaymentDirection.INFLOW.name,
                    paymentMode = PaymentMode.UPI.name,
                    amountPaise = 118_000L,
                    paymentDateMillis = now
                )
            )
        )
        val window = DateRangeWindow(0L, now + 86_400_000L, "All Time")
        val accrual = FinancialReportEngine.computeProfitAndLoss(snapshot, ReportFilterState(accountingBasis = AccountingBasis.ACCRUAL), window, AccountingBasis.ACCRUAL)
        val cash = FinancialReportEngine.computeProfitAndLoss(snapshot, ReportFilterState(accountingBasis = AccountingBasis.CASH), window, AccountingBasis.CASH)

        assertEquals(200_000L, accrual.grossRevenuePaise)
        assertEquals(50_000L, accrual.salesReturnsPaise)
        assertEquals(150_000L, accrual.netRevenuePaise)
        assertEquals(120_000L, accrual.costOfGoodsSoldPaise) // 2 units * ₹600 WAC
        assertEquals(30_000L, accrual.grossProfitPaise)
        assertEquals(20_000L, accrual.operatingExpensesPaise)
        assertEquals(10_000L, accrual.operatingProfitPaise)
        assertEquals(10_000L, accrual.netProfitPaise)

        // Cash basis excludes unpaid credit portion of revenue
        assertFalse(cash.netRevenuePaise == accrual.netRevenuePaise)
        assertTrue(cash.netRevenuePaise < accrual.netRevenuePaise)
    }
}
