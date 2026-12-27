package com.example

import com.example.data.model.AccountType
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseStatus
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalLine
import com.example.data.model.JournalStatus
import com.example.data.model.PaymentMode
import com.example.data.model.StandardChartOfAccounts
import com.example.domain.accounting.DoubleEntryEngine
import com.example.domain.accounting.FinancialCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseAndAccountingLogicTest {

    private val bizId = "biz_test_001"

    @Test
    fun expenseJournal_splitsIntraStateCgstSgstSeparatelyFromOpEx() {
        val expense = Expense(
            id = "exp_1",
            expenseNumber = "EXP-0001",
            title = "Office Internet Plan",
            category = ExpenseCategory.INTERNET.name,
            amountPaise = 200_000L, // Rs 2,000 net
            gstInputCreditPaise = 36_000L, // Rs 360 GST (18%)
            gstRatePercent = 18L,
            cgstPaise = 18_000L,
            sgstPaise = 18_000L,
            paymentMode = PaymentMode.UPI.name,
            vendorName = "Airtel Fiber",
            expenseDateMillis = 1_700_000_000_000L
        )

        val jv = DoubleEntryEngine.buildExpenseJournal(
            expense = expense,
            entryNumber = "JV-E-001",
            businessId = bizId,
            ownerId = "u1",
            actorName = "Accountant"
        )

        assertTrue(jv.isBalanced)
        assertEquals(236_000L, jv.totalDebitPaise)
        assertEquals(236_000L, jv.totalCreditPaise)

        val expLine = jv.lines.first { it.accountCode == StandardChartOfAccounts.EXP_INTERNET.code }
        assertEquals(200_000L, expLine.debitPaise)
        val cgstLine = jv.lines.first { it.accountCode == StandardChartOfAccounts.GST_ITC_CGST.code }
        assertEquals(18_000L, cgstLine.debitPaise)
        val sgstLine = jv.lines.first { it.accountCode == StandardChartOfAccounts.GST_ITC_SGST.code }
        assertEquals(18_000L, sgstLine.debitPaise)
        val bankLine = jv.lines.first { it.accountCode == StandardChartOfAccounts.BANK.code }
        assertEquals(236_000L, bankLine.creditPaise)
    }

    @Test
    fun expenseJournal_splitsInterStateIgstSeparately() {
        val expense = Expense(
            id = "exp_2",
            title = "Cloud Hosting",
            category = ExpenseCategory.MARKETING.name,
            amountPaise = 100_000L,
            gstInputCreditPaise = 18_000L,
            gstRatePercent = 18L,
            igstPaise = 18_000L,
            paymentMode = PaymentMode.CARD.name
        )

        val jv = DoubleEntryEngine.buildExpenseJournal(expense, "JV-E-002", bizId)
        assertTrue(jv.isBalanced)
        assertEquals(118_000L, jv.totalDebitPaise)
        assertEquals(18_000L, jv.lines.first { it.accountCode == StandardChartOfAccounts.GST_ITC_IGST.code }.debitPaise)
        assertTrue(jv.lines.none { it.accountCode == StandardChartOfAccounts.GST_ITC_CGST.code })
    }

    @Test
    fun salesAndPurchaseJournals_balanceAndIgnoreDraftOrCancelled() {
        val draftSale = Invoice(
            id = "inv_draft",
            businessId = bizId,
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.DRAFT.name,
            taxableTotalPaise = 100_000L,
            cgstTotalPaise = 9_000L,
            sgstTotalPaise = 9_000L
        )
        val cancelledSale = draftSale.copy(id = "inv_cancel", status = InvoiceStatus.CANCELLED.name)
        assertNull(DoubleEntryEngine.buildSalesInvoiceJournal(draftSale, "JV-S-0"))
        assertNull(DoubleEntryEngine.buildSalesInvoiceJournal(cancelledSale, "JV-S-1"))

        val postedSale = Invoice(
            id = "inv_1",
            businessId = bizId,
            invoiceNumber = "INV/001",
            partyName = "Acme Corp",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.PARTIALLY_PAID.name,
            taxableTotalPaise = 100_000L,
            cgstTotalPaise = 9_000L,
            sgstTotalPaise = 9_000L,
            paidAmountPaise = 50_000L,
            paymentMethod = PaymentMode.UPI.name,
            invoiceDateMillis = 1_700_000_010_000L
        )
        val saleJv = DoubleEntryEngine.buildSalesInvoiceJournal(postedSale, "JV-S-001")
        assertNotNull(saleJv)
        assertTrue(saleJv!!.isBalanced)
        assertEquals(118_000L, saleJv.totalDebitPaise)
        assertEquals(50_000L, saleJv.lines.first { it.accountCode == StandardChartOfAccounts.BANK.code }.debitPaise)
        assertEquals(68_000L, saleJv.lines.first { it.accountCode == StandardChartOfAccounts.ACCOUNTS_RECEIVABLE.code }.debitPaise)
        assertEquals(100_000L, saleJv.lines.first { it.accountCode == StandardChartOfAccounts.SALES.code }.creditPaise)

        val purchase = Invoice(
            id = "pur_1",
            businessId = bizId,
            invoiceNumber = "BILL/001",
            partyName = "National Traders",
            invoiceType = InvoiceType.PURCHASE_BILL.name,
            status = InvoiceStatus.ISSUED.name,
            taxableTotalPaise = 80_000L,
            igstTotalPaise = 14_400L,
            paidAmountPaise = 0L,
            paymentMethod = PaymentMode.CREDIT.name,
            invoiceDateMillis = 1_700_000_020_000L
        )
        val purJv = DoubleEntryEngine.buildPurchaseBillJournal(purchase, "JV-P-001")
        assertNotNull(purJv)
        assertTrue(purJv!!.isBalanced)
        assertEquals(94_400L, purJv.totalDebitPaise)
        assertEquals(94_400L, purJv.lines.first { it.accountCode == StandardChartOfAccounts.ACCOUNTS_PAYABLE.code }.creditPaise)
        assertEquals(14_400L, purJv.lines.first { it.accountCode == StandardChartOfAccounts.GST_ITC_IGST.code }.debitPaise)
    }

    @Test
    fun reversalJournal_mirrorsLinesAndRejectsAlreadyReversed() {
        val original = DoubleEntryEngine.buildExpenseJournal(
            expense = Expense(
                id = "exp_rev",
                title = "Shop Maintenance",
                category = ExpenseCategory.MAINTENANCE.name,
                amountPaise = 50_000L,
                paymentMode = PaymentMode.CASH.name
            ),
            entryNumber = "JV-E-010",
            businessId = bizId
        ).copy(id = "jv_orig_1")

        val reversal = DoubleEntryEngine.buildReversalJournal(
            original = original,
            entryNumber = "JV-REV-010",
            reason = "Duplicate entry",
            actorUid = "u1",
            actorName = "Owner"
        )

        assertTrue(reversal.isBalanced)
        assertTrue(reversal.isReversalEntry)
        assertEquals("jv_orig_1", reversal.reversalOfEntryId)
        assertEquals(50_000L, reversal.lines.first { it.accountCode == StandardChartOfAccounts.CASH.code }.debitPaise)
        assertEquals(50_000L, reversal.lines.first { it.accountCode == StandardChartOfAccounts.EXP_MAINTENANCE.code }.creditPaise)

        val alreadyReversed = original.copy(status = JournalStatus.REVERSED.name)
        var threw = false
        try {
            DoubleEntryEngine.buildReversalJournal(alreadyReversed, "JV-REV-011", "Retry", "u1", "Owner")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Reversing an already reversed journal must fail", threw)
    }

    @Test
    fun validateBalanced_rejectsInvalidEntries() {
        val cases = listOf(
            // Fewer than 2 lines
            listOf(JournalLine("1010", "Cash", AccountType.ASSET.name, debitPaise = 100L)),
            // Unbalanced
            listOf(
                JournalLine("1010", "Cash", AccountType.ASSET.name, debitPaise = 100L),
                JournalLine("4010", "Sales", AccountType.INCOME.name, creditPaise = 90L)
            ),
            // Zero-value line
            listOf(
                JournalLine("1010", "Cash", AccountType.ASSET.name, debitPaise = 0L),
                JournalLine("4010", "Sales", AccountType.INCOME.name, creditPaise = 0L)
            ),
            // Negative amount
            listOf(
                JournalLine("1010", "Cash", AccountType.ASSET.name, debitPaise = -50L),
                JournalLine("4010", "Sales", AccountType.INCOME.name, creditPaise = -50L)
            ),
            // Dual debit and credit on one line
            listOf(
                JournalLine("1010", "Cash", AccountType.ASSET.name, debitPaise = 50L, creditPaise = 50L),
                JournalLine("4010", "Sales", AccountType.INCOME.name, creditPaise = 50L)
            )
        )

        cases.forEachIndexed { idx, lines ->
            var threw = false
            try {
                DoubleEntryEngine.validateBalanced(lines)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Validation case $idx should have failed", threw)
        }
    }

    @Test
    fun trialBalanceAndGeneralLedger_keepGstSeparatedAndComputeRunningBalance() {
        val sale = Invoice(
            id = "inv_tb",
            businessId = bizId,
            invoiceNumber = "INV/TB",
            partyName = "Client A",
            invoiceType = InvoiceType.TAX_INVOICE.name,
            status = InvoiceStatus.PAID.name,
            taxableTotalPaise = 200_000L,
            cgstTotalPaise = 18_000L,
            sgstTotalPaise = 18_000L,
            paidAmountPaise = 236_000L,
            paymentMethod = PaymentMode.BANK_TRANSFER.name,
            invoiceDateMillis = 1_700_000_000_000L
        )
        val exp = Expense(
            id = "exp_tb",
            businessId = bizId,
            title = "Packaging Boxes",
            category = ExpenseCategory.PACKAGING.name,
            amountPaise = 50_000L,
            gstInputCreditPaise = 9_000L,
            cgstPaise = 4_500L,
            sgstPaise = 4_500L,
            paymentMode = PaymentMode.BANK_TRANSFER.name,
            expenseDateMillis = 1_700_000_050_000L
        )

        val register = DoubleEntryEngine.buildUnifiedJournalRegister(
            businessId = bizId,
            storedJournals = emptyList(),
            invoices = listOf(sale),
            expenses = listOf(exp)
        )
        val tb = DoubleEntryEngine.computeTrialBalance(bizId, register)

        assertTrue(tb.isBalanced)
        assertEquals(tb.totalDebitsPaise, tb.totalCreditsPaise)
        assertEquals(36_000L, tb.netGstOutputPaise)
        assertEquals(9_000L, tb.netGstInputCreditPaise)
        assertEquals(27_000L, tb.netGstPayablePaise)

        val bankLedger = DoubleEntryEngine.buildAccountLedger(StandardChartOfAccounts.BANK.code, register)
        assertEquals(2, bankLedger.size)
        // returned newest first -> latest balance = 236,000 - 59,000 = 177,000
        assertEquals(177_000L, bankLedger.first().runningBalancePaise)
        assertEquals(236_000L, bankLedger.last().runningBalancePaise)
    }

    @Test
    fun financialCalculator_excludesReversedExpensesFromOpExAndItc() {
        val posted = Expense(
            id = "e1",
            title = "Rent",
            category = ExpenseCategory.RENT.name,
            amountPaise = 300_000L,
            gstInputCreditPaise = 54_000L,
            status = ExpenseStatus.POSTED.name
        )
        val reversed = Expense(
            id = "e2",
            title = "Duplicate Rent",
            category = ExpenseCategory.RENT.name,
            amountPaise = 300_000L,
            gstInputCreditPaise = 54_000L,
            status = ExpenseStatus.REVERSED.name
        )

        val summary = FinancialCalculator.computeSummary(
            invoices = emptyList(),
            expenses = listOf(posted, reversed),
            products = emptyList(),
            parties = emptyList()
        )

        assertEquals(300_000L, summary.totalExpensesPaise)
        assertEquals(54_000L, summary.expenseItcPaise)
        assertEquals(54_000L, summary.inputGstCreditPaise)
        assertFalse(posted.isReversed)
        assertTrue(reversed.isReversed)
    }
}
