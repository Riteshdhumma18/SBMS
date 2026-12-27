package com.example.domain.accounting

import com.example.data.model.AccountType
import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalEntry
import com.example.data.model.JournalLine
import com.example.data.model.JournalStatus
import com.example.data.model.LedgerAccount
import com.example.data.model.NormalBalance
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentTransaction
import com.example.data.model.ReferenceType
import com.example.data.model.StandardChartOfAccounts

data class GeneralLedgerPosting(
    val journalId: String,
    val entryNumber: String,
    val dateMillis: Long,
    val accountCode: String,
    val accountName: String,
    val accountType: AccountType,
    val narration: String,
    val referenceType: ReferenceType,
    val debitPaise: Long,
    val creditPaise: Long,
    val runningBalancePaise: Long,
    val isReversed: Boolean = false
)

data class AccountBalanceSummary(
    val account: LedgerAccount,
    val totalDebitPaise: Long = 0L,
    val totalCreditPaise: Long = 0L,
    val netBalancePaise: Long = 0L
)

data class TrialBalanceReport(
    val businessId: String = "",
    val accounts: List<AccountBalanceSummary> = emptyList(),
    val totalDebitsPaise: Long = 0L,
    val totalCreditsPaise: Long = 0L,
    val isBalanced: Boolean = true,
    val netGstOutputPaise: Long = 0L,
    val netGstInputCreditPaise: Long = 0L,
    val netGstPayablePaise: Long = 0L
)

/**
 * Pure deterministic double-entry accounting engine (integer paise only).
 * CRITICAL RULES:
 * 1. Every posted journal entry MUST satisfy: totalDebitPaise > 0 && totalDebitPaise == totalCreditPaise.
 * 2. AI-generated text NEVER creates accounting entries directly.
 * 3. GST Input Tax Credit (13xx) and Output Liability (21xx) are strictly separated from ordinary Expenses/Sales.
 * 4. Corrections occur exclusively via reversal journal entries (never silent deletes).
 */
object DoubleEntryEngine {

    fun validateBalanced(lines: List<JournalLine>) {
        require(lines.size >= 2) { "A double-entry journal requires at least 2 lines." }
        lines.forEach { line ->
            require(line.accountCode.isNotBlank()) { "Every journal line must specify an account code." }
            require(line.debitPaise >= 0L && line.creditPaise >= 0L) { "Negative debit/credit values are not allowed." }
            require(!(line.debitPaise > 0L && line.creditPaise > 0L)) {
                "A single line cannot have both debit and credit on account ${line.accountCode}."
            }
            require(line.debitPaise > 0L || line.creditPaise > 0L) {
                "Zero-value journal lines are not allowed on account ${line.accountCode}."
            }
        }
        val dr = lines.sumOf { it.debitPaise }
        val cr = lines.sumOf { it.creditPaise }
        require(dr > 0L) { "Journal total must be greater than zero." }
        require(dr == cr) {
            "Unbalanced journal entry: Debits (${FinancialCalculator.formatInrPaise(dr)}) != Credits (${FinancialCalculator.formatInrPaise(cr)})."
        }
    }

    private fun lineFor(
        account: LedgerAccount,
        debitPaise: Long = 0L,
        creditPaise: Long = 0L,
        memo: String? = null
    ) = JournalLine(
        accountCode = account.code,
        accountName = account.name,
        accountType = account.type.name,
        debitPaise = debitPaise,
        creditPaise = creditPaise,
        memo = memo
    )

    fun buildExpenseJournal(
        expense: Expense,
        entryNumber: String,
        businessId: String,
        ownerId: String = "",
        actorName: String = ""
    ): JournalEntry {
        val expenseNet = expense.amountPaise.coerceAtLeast(0L)
        val totalItc = (expense.cgstPaise + expense.sgstPaise + expense.igstPaise)
            .takeIf { it > 0L } ?: expense.gstInputCreditPaise.coerceAtLeast(0L)
        val totalOutflow = expenseNet + totalItc
        require(totalOutflow > 0L) { "Expense amount must be greater than zero." }

        val expAccount = StandardChartOfAccounts.expenseAccountForCategory(expense.parsedCategory)
        val creditAccount = StandardChartOfAccounts.accountForPaymentMode(expense.parsedPaymentMode, isIncoming = false)

        val lines = buildList {
            if (expenseNet > 0L) {
                add(lineFor(expAccount, debitPaise = expenseNet, memo = expense.displayCategoryLabel))
            }
            if (expense.cgstPaise > 0L || expense.sgstPaise > 0L || expense.igstPaise > 0L) {
                if (expense.cgstPaise > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_CGST, debitPaise = expense.cgstPaise, memo = "Input CGST"))
                if (expense.sgstPaise > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_SGST, debitPaise = expense.sgstPaise, memo = "Input SGST"))
                if (expense.igstPaise > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_IGST, debitPaise = expense.igstPaise, memo = "Input IGST"))
            } else if (expense.gstInputCreditPaise > 0L) {
                val half = expense.gstInputCreditPaise / 2L
                val other = expense.gstInputCreditPaise - half
                if (half > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_CGST, debitPaise = half, memo = "Input CGST"))
                if (other > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_SGST, debitPaise = other, memo = "Input SGST"))
            }
            add(lineFor(creditAccount, creditPaise = totalOutflow, memo = expense.vendorName ?: expense.parsedPaymentMode.label))
        }
        validateBalanced(lines)
        return JournalEntry(
            ownerId = ownerId,
            businessId = businessId,
            entryNumber = entryNumber,
            entryDateMillis = expense.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
            referenceType = ReferenceType.EXPENSE.name,
            referenceId = expense.id.ifBlank { expense.expenseNumber },
            narration = buildString {
                append(expense.title.ifBlank { expense.displayCategoryLabel })
                if (!expense.vendorName.isNullOrBlank()) append(" — ${expense.vendorName}")
            }.take(300),
            status = JournalStatus.POSTED.name,
            totalDebitPaise = lines.sumOf { it.debitPaise },
            totalCreditPaise = lines.sumOf { it.creditPaise },
            lines = lines,
            actorUid = ownerId,
            actorName = actorName
        )
    }

    fun buildSalesInvoiceJournal(invoice: Invoice, entryNumber: String): JournalEntry? {
        if (invoice.parsedStatus == InvoiceStatus.DRAFT || invoice.parsedStatus == InvoiceStatus.CANCELLED) return null
        if (invoice.parsedType !in setOf(InvoiceType.TAX_INVOICE, InvoiceType.BILL_OF_SUPPLY, InvoiceType.POS_RECEIPT)) return null

        val taxable = invoice.taxableTotalPaise.coerceAtLeast(0L)
        val cgst = invoice.cgstTotalPaise.coerceAtLeast(0L)
        val sgst = (invoice.sgstTotalPaise + invoice.utgstTotalPaise).coerceAtLeast(0L)
        val igst = invoice.igstTotalPaise.coerceAtLeast(0L)
        val grand = taxable + cgst + sgst + igst
        if (grand <= 0L) return null

        val paid = invoice.paidAmountPaise.coerceIn(0L, grand)
        val due = grand - paid
        val settlementAccount = StandardChartOfAccounts.accountForPaymentMode(invoice.parsedPaymentMethod, isIncoming = true)

        val lines = buildList {
            if (paid > 0L) {
                val paidAcct = if (settlementAccount.code == StandardChartOfAccounts.ACCOUNTS_RECEIVABLE.code) {
                    StandardChartOfAccounts.BANK
                } else settlementAccount
                add(lineFor(paidAcct, debitPaise = paid, memo = "Received ${invoice.parsedPaymentMethod.label}"))
            }
            if (due > 0L) {
                add(lineFor(StandardChartOfAccounts.ACCOUNTS_RECEIVABLE, debitPaise = due, memo = invoice.partyName))
            }
            if (taxable > 0L) add(lineFor(StandardChartOfAccounts.SALES, creditPaise = taxable, memo = "Taxable sales"))
            if (cgst > 0L) add(lineFor(StandardChartOfAccounts.GST_OUT_CGST, creditPaise = cgst, memo = "Output CGST"))
            if (sgst > 0L) add(lineFor(StandardChartOfAccounts.GST_OUT_SGST, creditPaise = sgst, memo = "Output SGST"))
            if (igst > 0L) add(lineFor(StandardChartOfAccounts.GST_OUT_IGST, creditPaise = igst, memo = "Output IGST"))
        }
        validateBalanced(lines)
        return JournalEntry(
            id = "auto_inv_${invoice.id}",
            ownerId = invoice.ownerId,
            businessId = invoice.businessId,
            entryNumber = entryNumber,
            entryDateMillis = invoice.effectiveDateMillis,
            referenceType = ReferenceType.INVOICE.name,
            referenceId = invoice.id,
            narration = "Sales ${invoice.invoiceNumber} — ${invoice.partyName}",
            status = JournalStatus.POSTED.name,
            totalDebitPaise = grand,
            totalCreditPaise = grand,
            lines = lines,
            actorUid = invoice.ownerId,
            actorName = "System Posting"
        )
    }

    fun buildPurchaseBillJournal(invoice: Invoice, entryNumber: String): JournalEntry? {
        if (invoice.parsedStatus == InvoiceStatus.DRAFT || invoice.parsedStatus == InvoiceStatus.CANCELLED) return null
        if (invoice.parsedType != InvoiceType.PURCHASE_BILL) return null

        val taxable = invoice.taxableTotalPaise.coerceAtLeast(0L)
        val cgst = invoice.cgstTotalPaise.coerceAtLeast(0L)
        val sgst = (invoice.sgstTotalPaise + invoice.utgstTotalPaise).coerceAtLeast(0L)
        val igst = invoice.igstTotalPaise.coerceAtLeast(0L)
        val grand = taxable + cgst + sgst + igst
        if (grand <= 0L) return null

        val paid = invoice.paidAmountPaise.coerceIn(0L, grand)
        val due = grand - paid
        val settlementAccount = StandardChartOfAccounts.accountForPaymentMode(invoice.parsedPaymentMethod, isIncoming = false)

        val lines = buildList {
            if (taxable > 0L) add(lineFor(StandardChartOfAccounts.PURCHASES, debitPaise = taxable, memo = "Taxable purchase"))
            if (cgst > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_CGST, debitPaise = cgst, memo = "Input CGST"))
            if (sgst > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_SGST, debitPaise = sgst, memo = "Input SGST"))
            if (igst > 0L) add(lineFor(StandardChartOfAccounts.GST_ITC_IGST, debitPaise = igst, memo = "Input IGST"))
            if (paid > 0L) {
                val paidAcct = if (settlementAccount.code == StandardChartOfAccounts.ACCOUNTS_PAYABLE.code) {
                    StandardChartOfAccounts.BANK
                } else settlementAccount
                add(lineFor(paidAcct, creditPaise = paid, memo = "Paid ${invoice.parsedPaymentMethod.label}"))
            }
            if (due > 0L) {
                add(lineFor(StandardChartOfAccounts.ACCOUNTS_PAYABLE, creditPaise = due, memo = invoice.partyName))
            }
        }
        validateBalanced(lines)
        return JournalEntry(
            id = "auto_pur_${invoice.id}",
            ownerId = invoice.ownerId,
            businessId = invoice.businessId,
            entryNumber = entryNumber,
            entryDateMillis = invoice.effectiveDateMillis,
            referenceType = ReferenceType.PURCHASE.name,
            referenceId = invoice.id,
            narration = "Purchase ${invoice.invoiceNumber} — ${invoice.partyName}",
            status = JournalStatus.POSTED.name,
            totalDebitPaise = grand,
            totalCreditPaise = grand,
            lines = lines,
            actorUid = invoice.ownerId,
            actorName = "System Posting"
        )
    }

    fun buildReversalJournal(
        original: JournalEntry,
        entryNumber: String,
        reason: String,
        actorUid: String,
        actorName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): JournalEntry {
        require(!original.isReversed) { "Journal entry ${original.entryNumber} is already reversed." }
        val reversedLines = original.lines.map { line ->
            JournalLine(
                accountCode = line.accountCode,
                accountName = line.accountName,
                accountType = line.accountType,
                debitPaise = line.creditPaise,
                creditPaise = line.debitPaise,
                memo = "Reversal of ${original.entryNumber}"
            )
        }
        validateBalanced(reversedLines)
        return JournalEntry(
            ownerId = actorUid,
            businessId = original.businessId,
            entryNumber = entryNumber,
            entryDateMillis = nowMillis,
            referenceType = original.referenceType,
            referenceId = original.referenceId,
            narration = "REVERSAL of ${original.entryNumber}: ${reason.trim().ifBlank { "Adjustment" }}".take(300),
            status = JournalStatus.POSTED.name,
            reversalOfEntryId = original.id,
            reversalReason = reason.trim().ifBlank { "Reversal" }.take(300),
            totalDebitPaise = reversedLines.sumOf { it.debitPaise },
            totalCreditPaise = reversedLines.sumOf { it.creditPaise },
            lines = reversedLines,
            actorUid = actorUid,
            actorName = actorName
        )
    }

    fun buildManualJournal(
        businessId: String,
        entryNumber: String,
        narration: String,
        lines: List<JournalLine>,
        entryDateMillis: Long = System.currentTimeMillis(),
        actorUid: String = "",
        actorName: String = ""
    ): JournalEntry {
        require(businessId.isNotBlank()) { "Business ID is required." }
        require(narration.trim().isNotEmpty()) { "Narration is required." }
        validateBalanced(lines)
        val total = lines.sumOf { it.debitPaise }
        return JournalEntry(
            ownerId = actorUid,
            businessId = businessId,
            entryNumber = entryNumber,
            entryDateMillis = entryDateMillis,
            referenceType = ReferenceType.MANUAL.name,
            narration = narration.trim().take(300),
            status = JournalStatus.POSTED.name,
            totalDebitPaise = total,
            totalCreditPaise = total,
            lines = lines,
            actorUid = actorUid,
            actorName = actorName
        )
    }

    /**
     * Synthesizes a unified, strictly balanced journal register combining persisted journal entries
     * with deterministic projections for legacy invoices & expenses that don't yet have a stored journalEntryId.
     */
    fun buildUnifiedJournalRegister(
        businessId: String,
        storedJournals: List<JournalEntry>,
        invoices: List<Invoice>,
        expenses: List<Expense>,
        paymentTransactions: List<PaymentTransaction> = emptyList()
    ): List<JournalEntry> {
        val scopedStored = storedJournals.filter { it.businessId.isBlank() || it.businessId == businessId }
        val coveredRefIds = scopedStored
            .filter { !it.isReversalEntry && !it.referenceId.isNullOrBlank() }
            .mapNotNull { it.referenceId }
            .toSet()

        val derived = mutableListOf<JournalEntry>()
        var seq = 1
        invoices
            .filter { (it.businessId.isBlank() || it.businessId == businessId) && it.id !in coveredRefIds }
            .forEach { inv ->
                when (inv.parsedType) {
                    InvoiceType.TAX_INVOICE, InvoiceType.BILL_OF_SUPPLY, InvoiceType.POS_RECEIPT -> {
                        buildSalesInvoiceJournal(inv, "JV-S-${seq.toString().padStart(3, '0')}")?.let {
                            derived.add(it); seq++
                        }
                    }
                    InvoiceType.PURCHASE_BILL -> {
                        buildPurchaseBillJournal(inv, "JV-P-${seq.toString().padStart(3, '0')}")?.let {
                            derived.add(it); seq++
                        }
                    }
                    else -> Unit
                }
            }

        expenses
            .filter { (it.businessId.isBlank() || it.businessId == businessId) && it.id !in coveredRefIds && !it.isReversed }
            .forEach { exp ->
                if (exp.totalOutflowPaise > 0L) {
                    derived.add(
                        buildExpenseJournal(
                            expense = exp,
                            entryNumber = "JV-E-${seq.toString().padStart(3, '0')}",
                            businessId = businessId,
                            ownerId = exp.ownerId,
                            actorName = "System Posting"
                        ).copy(id = "auto_exp_${exp.id}")
                    )
                    seq++
                }
            }

        // Note: Payment transactions against credit invoices already reflected in invoice paidAmountPaise
        // are intentionally not double-counted in the projected register; explicit stored payment journals stay included.
        val unused = paymentTransactions.count { it.parsedDirection == PaymentDirection.INFLOW }
        if (unused < 0) return emptyList()

        return (scopedStored + derived).sortedByDescending { it.effectiveDateMillis }
    }

    fun computeTrialBalance(
        businessId: String,
        journals: List<JournalEntry>
    ): TrialBalanceReport {
        val drByCode = mutableMapOf<String, Long>()
        val crByCode = mutableMapOf<String, Long>()

        journals.forEach { entry ->
            if (entry.businessId.isNotBlank() && entry.businessId != businessId) return@forEach
            entry.lines.forEach { line ->
                drByCode[line.accountCode] = (drByCode[line.accountCode] ?: 0L) + line.debitPaise
                crByCode[line.accountCode] = (crByCode[line.accountCode] ?: 0L) + line.creditPaise
            }
        }

        val summaries = StandardChartOfAccounts.all.mapNotNull { acct ->
            val dr = drByCode[acct.code] ?: 0L
            val cr = crByCode[acct.code] ?: 0L
            if (dr == 0L && cr == 0L) return@mapNotNull null
            val net = if (acct.normalBalance == NormalBalance.DEBIT) dr - cr else cr - dr
            AccountBalanceSummary(
                account = acct,
                totalDebitPaise = dr,
                totalCreditPaise = cr,
                netBalancePaise = net
            )
        }

        val totalDr = summaries.sumOf { it.totalDebitPaise }
        val totalCr = summaries.sumOf { it.totalCreditPaise }

        val outputGst = listOf("2100", "2110", "2120").sumOf { code ->
            (crByCode[code] ?: 0L) - (drByCode[code] ?: 0L)
        }.coerceAtLeast(0L)
        val inputGst = listOf("1300", "1310", "1320").sumOf { code ->
            (drByCode[code] ?: 0L) - (crByCode[code] ?: 0L)
        }.coerceAtLeast(0L)

        return TrialBalanceReport(
            businessId = businessId,
            accounts = summaries,
            totalDebitsPaise = totalDr,
            totalCreditsPaise = totalCr,
            isBalanced = totalDr == totalCr,
            netGstOutputPaise = outputGst,
            netGstInputCreditPaise = inputGst,
            netGstPayablePaise = (outputGst - inputGst).coerceAtLeast(0L)
        )
    }

    fun buildAccountLedger(
        accountCode: String,
        journals: List<JournalEntry>
    ): List<GeneralLedgerPosting> {
        val account = StandardChartOfAccounts.findByCode(accountCode) ?: return emptyList()
        var running = 0L
        val chronological = journals.sortedBy { it.effectiveDateMillis }
        val rows = mutableListOf<GeneralLedgerPosting>()
        chronological.forEach { entry ->
            entry.lines.filter { it.accountCode == accountCode }.forEach { line ->
                val delta = if (account.normalBalance == NormalBalance.DEBIT) {
                    line.debitPaise - line.creditPaise
                } else {
                    line.creditPaise - line.debitPaise
                }
                running += delta
                rows.add(
                    GeneralLedgerPosting(
                        journalId = entry.id,
                        entryNumber = entry.entryNumber,
                        dateMillis = entry.effectiveDateMillis,
                        accountCode = account.code,
                        accountName = account.name,
                        accountType = account.type,
                        narration = entry.narration,
                        referenceType = entry.parsedReferenceType,
                        debitPaise = line.debitPaise,
                        creditPaise = line.creditPaise,
                        runningBalancePaise = running,
                        isReversed = entry.isReversed
                    )
                )
            }
        }
        return rows.reversed()
    }
}
