package com.example

import com.example.core.util.ReportExportUtility
import com.example.data.model.AccountType
import com.example.data.model.BranchLocation
import com.example.data.model.BusinessProfile
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseStatus
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalEntry
import com.example.data.model.JournalLine
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.ReferenceType
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.accounting.AccountingBasis
import com.example.domain.accounting.DateRangeWindow
import com.example.domain.accounting.FinancialReportEngine
import com.example.domain.accounting.FinancialReportType
import com.example.domain.accounting.ReportDatePreset
import com.example.domain.accounting.ReportFilterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialReportEngineTest {

    private val baseTime = 1_760_000_000_000L // fixed deterministic instant
    private val windowAll = DateRangeWindow(0L, baseTime + 86_400_000L * 30, "All Test")

    private fun buildRichSnapshot(): WorkspaceSnapshot {
        val mainBranch = BranchLocation(id = "br_main", name = "Main Store")
        val secondBranch = BranchLocation(id = "br_west", name = "West Outlet")

        val prodA = Product(
            id = "p_tea",
            name = "Assam Tea",
            sku = "TEA-1",
            category = "Beverages",
            purchasePricePaise = 40_000L, // Rs 400
            sellingPricePaise = 100_000L, // Rs 1,000
            stockQuantityMillis = 10_000L, // 10 units
            branchStockMillis = mapOf("br_main" to 7_000L, "br_west" to 3_000L)
        )
        val prodB = Product(
            id = "p_oil",
            name = "Groundnut Oil",
            sku = "OIL-1",
            category = "Groceries",
            purchasePricePaise = 100_000L,
            sellingPricePaise = 150_000L,
            stockQuantityMillis = 4_000L,
            branchStockMillis = mapOf("br_main" to 4_000L)
        )

        val cust1 = Party(id = "c1", name = "Sharma Mart", partyType = PartyType.CUSTOMER.name)
        val sup1 = Party(id = "s1", name = "Apex Distributors", partyType = PartyType.SUPPLIER.name)

        // Finalized sale: 5 Assam Tea @ 1000 = Rs 5,000 taxable + Rs 900 GST = Rs 5,900
        // Partially paid Rs 2,950 (50%) via explicit PaymentTransaction
        val sale1 = Invoice(
            id = "inv_1",
            invoiceNumber = "INV/001",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            partyId = "c1",
            partyName = "Sharma Mart",
            status = InvoiceStatus.PARTIALLY_PAID.name,
            taxableTotalPaise = 500_000L,
            cgstTotalPaise = 45_000L,
            sgstTotalPaise = 45_000L,
            grandTotalPaise = 590_000L,
            paidAmountPaise = 295_000L,
            paymentMethod = PaymentMode.UPI.name,
            invoiceDateMillis = baseTime,
            lineItems = listOf(
                InvoiceLineRecord(
                    productId = "p_tea",
                    productName = "Assam Tea",
                    quantityMillis = 5_000L,
                    taxablePaise = 500_000L,
                    gstPaise = 90_000L,
                    cgstPaise = 45_000L,
                    sgstPaise = 45_000L,
                    lineTotalPaise = 590_000L
                )
            )
        )

        // Draft and Cancelled — must NEVER enter P&L, sales, tax, or receivables!
        val draftSale = sale1.copy(id = "inv_draft", invoiceNumber = "DRF/1", status = InvoiceStatus.DRAFT.name)
        val cancelledSale = sale1.copy(id = "inv_cancel", invoiceNumber = "CNL/1", status = InvoiceStatus.CANCELLED.name)

        // Credit Note (Sales Return): 1 Assam Tea = Rs 1,000 taxable + Rs 180 GST = Rs 1,180
        val creditNote = Invoice(
            id = "cn_1",
            invoiceNumber = "CN/001",
            invoiceType = InvoiceType.CREDIT_NOTE.name,
            partyId = "c1",
            partyName = "Sharma Mart",
            status = InvoiceStatus.ISSUED.name,
            taxableTotalPaise = 100_000L,
            cgstTotalPaise = 9_000L,
            sgstTotalPaise = 9_000L,
            grandTotalPaise = 118_000L,
            paidAmountPaise = 0L,
            invoiceDateMillis = baseTime + 1_000L,
            lineItems = listOf(
                InvoiceLineRecord(
                    productId = "p_tea",
                    productName = "Assam Tea",
                    quantityMillis = 1_000L,
                    taxablePaise = 100_000L,
                    gstPaise = 18_000L,
                    cgstPaise = 9_000L,
                    sgstPaise = 9_000L,
                    lineTotalPaise = 118_000L
                )
            )
        )

        // Purchase Bill: Rs 8,000 taxable + Rs 1,440 IGST (NOT same as COGS!)
        val purchaseBill = Invoice(
            id = "pur_1",
            invoiceNumber = "BILL/001",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            partyId = "s1",
            partyName = "Apex Distributors",
            status = InvoiceStatus.ISSUED.name,
            taxableTotalPaise = 800_000L,
            igstTotalPaise = 144_000L,
            itcEligible = true,
            itcIgstPaise = 144_000L,
            grandTotalPaise = 944_000L,
            paidAmountPaise = 0L,
            paymentMethod = PaymentMode.CREDIT.name,
            invoiceDateMillis = baseTime
        )

        val openPo = purchaseBill.copy(id = "po_1", invoiceType = InvoiceType.PURCHASE_ORDER.name)

        // Stock movement costs: 5 tea sold @ Rs 400 = Rs 2,000; 1 tea returned @ Rs 400 = -Rs 400 -> net COGS = Rs 1,600!
        val mvSale = StockMovement(
            id = "mv_1",
            productId = "p_tea",
            productName = "Assam Tea",
            movementType = StockMovementType.SALE.name,
            quantityDeltaMillis = -5_000L,
            newStockMillis = 5_000L,
            unitCostPaise = 40_000L,
            branchId = "br_main",
            branchName = "Main Store",
            referenceId = "inv_1",
            movementDateMillis = baseTime
        )
        val mvRet = StockMovement(
            id = "mv_2",
            productId = "p_tea",
            productName = "Assam Tea",
            movementType = StockMovementType.SALES_RETURN.name,
            quantityDeltaMillis = 1_000L,
            newStockMillis = 6_000L,
            unitCostPaise = 40_000L,
            branchId = "br_main",
            branchName = "Main Store",
            referenceId = "cn_1",
            movementDateMillis = baseTime + 1_000L
        )

        // Explicit PaymentTransaction for 50% of sale1 -> must NOT double-count with sale1.paidAmountPaise!
        val pay1 = PaymentTransaction(
            id = "pay_1",
            invoiceId = "inv_1",
            invoiceNumber = "INV/001",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            partyId = "c1",
            partyName = "Sharma Mart",
            direction = PaymentDirection.INFLOW.name,
            paymentMode = PaymentMode.UPI.name,
            amountPaise = 295_000L,
            paymentDateMillis = baseTime + 2_000L
        )

        // Expenses: Rent (OpEx) Rs 1,000 + Rs 180 ITC; Bank Charges (Other Exp) Rs 100; Reversed Rent Rs 5,000 (excluded!)
        val expRent = Expense(
            id = "e1",
            title = "Shop Rent",
            category = ExpenseCategory.RENT.name,
            amountPaise = 100_000L,
            gstInputCreditPaise = 18_000L,
            cgstPaise = 9_000L,
            sgstPaise = 9_000L,
            paymentMode = PaymentMode.BANK_TRANSFER.name,
            status = ExpenseStatus.POSTED.name,
            expenseDateMillis = baseTime
        )
        val expBank = Expense(
            id = "e2",
            title = "NEFT Fees",
            category = ExpenseCategory.BANK_CHARGES.name,
            amountPaise = 10_000L,
            paymentMode = PaymentMode.BANK_TRANSFER.name,
            status = ExpenseStatus.POSTED.name,
            expenseDateMillis = baseTime
        )
        val expReversed = Expense(
            id = "e3",
            title = "Duplicate Rent",
            category = ExpenseCategory.RENT.name,
            amountPaise = 500_000L,
            gstInputCreditPaise = 90_000L,
            status = ExpenseStatus.REVERSED.name,
            expenseDateMillis = baseTime
        )

        // Manual Journal: Other Income Rs 200 (Interest Received)
        val jvOtherIncome = JournalEntry(
            id = "jv_1",
            entryNumber = "JV/001",
            entryDateMillis = baseTime,
            referenceType = ReferenceType.MANUAL.name,
            narration = "Bank Interest Received",
            totalDebitPaise = 20_000L,
            totalCreditPaise = 20_000L,
            lines = listOf(
                JournalLine("1020", "Bank Account", AccountType.ASSET.name, debitPaise = 20_000L),
                JournalLine("4090", "Interest Income", AccountType.INCOME.name, creditPaise = 20_000L)
            )
        )

        return WorkspaceSnapshot(
            products = listOf(prodA, prodB),
            parties = listOf(cust1, sup1),
            invoices = listOf(sale1, draftSale, cancelledSale, creditNote, purchaseBill, openPo),
            expenses = listOf(expRent, expBank, expReversed),
            stockMovements = listOf(mvSale, mvRet),
            branches = listOf(mainBranch, secondBranch),
            paymentTransactions = listOf(pay1),
            journalEntries = listOf(jvOtherIncome)
        )
    }

    @Test
    fun profitAndLoss_accrualComputesAllTenLinesUsingTrueCogsWithoutDoubleCounting() {
        val snap = buildRichSnapshot()
        val pnl = FinancialReportEngine.computeProfitAndLoss(
            snapshot = snap,
            filters = ReportFilterState(accountingBasis = AccountingBasis.ACCRUAL),
            dateWindow = windowAll
        )

        assertEquals(500_000L, pnl.grossRevenuePaise)      // Rs 5,000 (excludes draft/cancelled/GST)
        assertEquals(100_000L, pnl.salesReturnsPaise)      // Rs 1,000 credit note
        assertEquals(400_000L, pnl.netRevenuePaise)        // Rs 4,000
        assertEquals(160_000L, pnl.costOfGoodsSoldPaise)   // Rs 1,600 (5*400 - 1*400), NOT Rs 8,000 purchases!
        assertEquals(800_000L, pnl.purchasesInPeriodPaise) // Shown separately
        assertEquals(240_000L, pnl.grossProfitPaise)       // Rs 4,000 - Rs 1,600 = Rs 2,400
        assertEquals(100_000L, pnl.operatingExpensesPaise) // Rent Rs 1,000 (reversed Rs 5,000 & GST ITC excluded!)
        assertEquals(140_000L, pnl.operatingProfitPaise)   // Rs 2,400 - Rs 1,000 = Rs 1,400
        assertEquals(20_000L, pnl.otherIncomePaise)        // Rs 200 manual interest income
        assertEquals(10_000L, pnl.otherExpensesPaise)      // Rs 100 bank charges
        assertEquals(150_000L, pnl.netProfitPaise)         // Rs 1,400 + Rs 200 - Rs 100 = Rs 1,500
    }

    @Test
    fun profitAndLoss_cashBasisDiffersFromAccrualAndDoesNotDoubleCountPayments() {
        val snap = buildRichSnapshot()
        val cashPnl = FinancialReportEngine.computeProfitAndLoss(
            snapshot = snap,
            filters = ReportFilterState(accountingBasis = AccountingBasis.CASH),
            dateWindow = windowAll
        )

        // Only 50% of INV/001 was collected via PaymentTransaction (Rs 2,950 incl GST -> Rs 2,500 taxable)
        assertEquals(250_000L, cashPnl.grossRevenuePaise)
        // Proportional COGS = 50% of Rs 2,000 = Rs 1,000
        assertEquals(100_000L, cashPnl.costOfGoodsSoldPaise)
        assertEquals(150_000L, cashPnl.grossProfitPaise)
    }

    @Test
    fun allThirteenReports_generateCleanlyWithValidMetadata() {
        val snap = buildRichSnapshot()
        val filters = ReportFilterState()
        FinancialReportType.entries.forEach { type ->
            val report = FinancialReportEngine.generateReport(type, snap, filters, windowAll)
            assertEquals(type, report.reportType)
            assertTrue("Report ${type.name} should have columns", report.columns.isNotEmpty())
            assertTrue("Report ${type.name} should have summary metrics", report.summaryMetrics.isNotEmpty())
            assertTrue("Report ${type.name} should include integrity note", report.doubleCountGuardNote.isNotBlank())
        }
    }

    @Test
    fun dimensionFilters_scopeInventoryByBranchAndCategoryAndSalesByCustomer() {
        val snap = buildRichSnapshot()

        val westValuation = FinancialReportEngine.generateReport(
            reportType = FinancialReportType.INVENTORY_VALUATION,
            snapshot = snap,
            filters = ReportFilterState(branchId = "br_west"),
            dateWindow = windowAll
        )
        // West Outlet has only 3 Assam Tea @ Rs 400 = Rs 1,200
        assertEquals(1, westValuation.rows.size)
        assertTrue(westValuation.totalsRow!!.cells[3].contains("1,200"))

        val bevValuation = FinancialReportEngine.generateReport(
            reportType = FinancialReportType.INVENTORY_VALUATION,
            snapshot = snap,
            filters = ReportFilterState(category = "Groceries"),
            dateWindow = windowAll
        )
        assertEquals(1, bevValuation.rows.size)
        assertTrue(bevValuation.rows.first().cells[0].contains("Groundnut Oil"))

        val cashFlow = FinancialReportEngine.generateReport(
            reportType = FinancialReportType.CASH_FLOW,
            snapshot = snap,
            filters = ReportFilterState(),
            dateWindow = windowAll
        )
        // Inflows: Rs 2,950 (payment ledger, NOT doubled!) + Rs 200 (manual journal) = Rs 3,150
        // Outflows: Rs 1,180 (rent incl GST) + Rs 100 (bank charges) = Rs 1,280
        assertEquals(315_000L, cashFlow.chartPoints.sumOf { it.valuePaise })
        assertEquals(128_000L, cashFlow.chartPoints.sumOf { it.secondaryValuePaise })
        assertTrue(cashFlow.summaryMetrics[0].value.contains("3.2K"))
        assertTrue(cashFlow.summaryMetrics[1].value.contains("1.3K"))
    }

    @Test
    fun csvExport_escapesValuesAndIncludesFormulasAndBasis() {
        val snap = buildRichSnapshot()
        val biz = BusinessProfile(name = "Gupta, Traders \"Pro\"", gstin = "27ABCDE1234F1Z5")
        val report = FinancialReportEngine.generateReport(
            reportType = FinancialReportType.PROFIT_AND_LOSS,
            snapshot = snap,
            filters = ReportFilterState(accountingBasis = AccountingBasis.ACCRUAL),
            dateWindow = windowAll
        )
        val csv = ReportExportUtility.exportCsv(biz, report)
        assertTrue(csv.contains("\"Gupta, Traders \"\"Pro\"\"\""))
        assertTrue(csv.contains("Profit & Loss Statement"))
        assertTrue(csv.contains("Accrual Basis"))
        assertTrue(csv.contains("Net Revenue"))
        assertTrue(csv.contains("Cost of Goods Sold"))
        assertTrue(csv.contains("METHODOLOGY & FORMULAS"))
    }

    @Test
    fun datePreset_thisFyUsesIndianAprilStart() {
        val window = FinancialReportEngine.resolvePresetWindow(
            preset = ReportDatePreset.THIS_FY,
            financialYearStartMonth = 4,
            nowMillis = baseTime // Oct 2025
        )
        assertTrue("Expected FY label, got ${window.label}", window.label.startsWith("FY "))
        assertTrue(window.startMillis < window.endMillis)
    }
}
