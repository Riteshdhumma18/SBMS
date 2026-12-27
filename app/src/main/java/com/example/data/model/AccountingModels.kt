package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NormalBalance {
    DEBIT,
    CREDIT
}

enum class JournalStatus(val label: String) {
    POSTED("Posted"),
    REVERSED("Reversed");

    companion object {
        fun fromRaw(raw: String?): JournalStatus =
            entries.firstOrNull { it.name == raw } ?: POSTED
    }
}

data class LedgerAccount(
    val code: String,
    val name: String,
    val type: AccountType,
    val normalBalance: NormalBalance = when (type) {
        AccountType.ASSET, AccountType.EXPENSE -> NormalBalance.DEBIT
        AccountType.LIABILITY, AccountType.EQUITY, AccountType.INCOME -> NormalBalance.CREDIT
    },
    val isSystem: Boolean = true,
    val description: String = ""
)

/**
 * Standard Indian SMB Chart of Accounts for VyaparOS double-entry accounting.
 * GST Input Tax Credit and GST Output Liability are strictly separated from ordinary expenses and revenue.
 */
object StandardChartOfAccounts {
    // Assets (1xxx)
    val CASH = LedgerAccount("1010", "Cash in Hand", AccountType.ASSET, description = "Physical cash drawer & petty cash")
    val BANK = LedgerAccount("1020", "Bank Account", AccountType.ASSET, description = "UPI, NEFT/RTGS, IMPS, Card settlements")
    val ACCOUNTS_RECEIVABLE = LedgerAccount("1100", "Accounts Receivable", AccountType.ASSET, description = "Customer credit invoices due")
    val INVENTORY = LedgerAccount("1200", "Inventory Asset", AccountType.ASSET, description = "Stock valued at weighted avg cost")
    val GST_ITC_CGST = LedgerAccount("1300", "GST Input Tax Credit (CGST)", AccountType.ASSET, description = "Claimable Central GST input credit")
    val GST_ITC_SGST = LedgerAccount("1310", "GST Input Tax Credit (SGST)", AccountType.ASSET, description = "Claimable State GST input credit")
    val GST_ITC_IGST = LedgerAccount("1320", "GST Input Tax Credit (IGST)", AccountType.ASSET, description = "Claimable Integrated GST input credit")

    // Liabilities (2xxx)
    val ACCOUNTS_PAYABLE = LedgerAccount("2010", "Accounts Payable", AccountType.LIABILITY, description = "Amounts owed to suppliers/vendors")
    val GST_OUT_CGST = LedgerAccount("2100", "GST Output Liability (CGST)", AccountType.LIABILITY, description = "Collected Central GST payable")
    val GST_OUT_SGST = LedgerAccount("2110", "GST Output Liability (SGST)", AccountType.LIABILITY, description = "Collected State GST payable")
    val GST_OUT_IGST = LedgerAccount("2120", "GST Output Liability (IGST)", AccountType.LIABILITY, description = "Collected Integrated GST payable")

    // Equity (3xxx)
    val OWNER_CAPITAL = LedgerAccount("3010", "Owner Capital", AccountType.EQUITY, description = "Capital invested by owner(s)")
    val RETAINED_EARNINGS = LedgerAccount("3100", "Retained Earnings", AccountType.EQUITY, description = "Accumulated business profits")

    // Income (4xxx)
    val SALES = LedgerAccount("4010", "Sales Revenue", AccountType.INCOME, description = "Taxable sales excluding GST")
    val SALES_RETURNS = LedgerAccount("4020", "Sales Returns & Credit Notes", AccountType.INCOME, NormalBalance.DEBIT, description = "Contra-revenue account")

    // Expenses (5xxx)
    val PURCHASES = LedgerAccount("5010", "Purchases / COGS", AccountType.EXPENSE, description = "Taxable merchandise purchases")
    val EXP_RENT = LedgerAccount("5100", "Rent Expense", AccountType.EXPENSE)
    val EXP_ELECTRICITY = LedgerAccount("5110", "Electricity Expense", AccountType.EXPENSE)
    val EXP_SALARIES = LedgerAccount("5120", "Salaries & Wages", AccountType.EXPENSE)
    val EXP_TRANSPORTATION = LedgerAccount("5130", "Transportation Expense", AccountType.EXPENSE)
    val EXP_MARKETING = LedgerAccount("5140", "Marketing & Advertising", AccountType.EXPENSE)
    val EXP_PACKAGING = LedgerAccount("5150", "Packaging Materials", AccountType.EXPENSE)
    val EXP_MAINTENANCE = LedgerAccount("5160", "Repairs & Maintenance", AccountType.EXPENSE)
    val EXP_INTERNET = LedgerAccount("5170", "Internet & Broadband", AccountType.EXPENSE)
    val EXP_INSURANCE = LedgerAccount("5180", "Business Insurance", AccountType.EXPENSE)
    val EXP_BANK_CHARGES = LedgerAccount("5190", "Bank & Payment Charges", AccountType.EXPENSE)
    val EXP_UTILITIES = LedgerAccount("5200", "Utilities Expense", AccountType.EXPENSE)
    val EXP_LOGISTICS = LedgerAccount("5210", "Logistics & Freight", AccountType.EXPENSE)
    val EXP_TAXES = LedgerAccount("5220", "Statutory & License Fees", AccountType.EXPENSE)
    val EXP_MISC = LedgerAccount("5900", "Miscellaneous Expense", AccountType.EXPENSE)

    val all: List<LedgerAccount> = listOf(
        CASH, BANK, ACCOUNTS_RECEIVABLE, INVENTORY, GST_ITC_CGST, GST_ITC_SGST, GST_ITC_IGST,
        ACCOUNTS_PAYABLE, GST_OUT_CGST, GST_OUT_SGST, GST_OUT_IGST,
        OWNER_CAPITAL, RETAINED_EARNINGS,
        SALES, SALES_RETURNS,
        PURCHASES,
        EXP_RENT, EXP_ELECTRICITY, EXP_SALARIES, EXP_TRANSPORTATION, EXP_MARKETING,
        EXP_PACKAGING, EXP_MAINTENANCE, EXP_INTERNET, EXP_INSURANCE, EXP_BANK_CHARGES,
        EXP_UTILITIES, EXP_LOGISTICS, EXP_TAXES, EXP_MISC
    )

    private val byCode: Map<String, LedgerAccount> = all.associateBy { it.code }

    fun findByCode(code: String): LedgerAccount? = byCode[code]

    fun accountForPaymentMode(mode: PaymentMode, isIncoming: Boolean): LedgerAccount = when (mode) {
        PaymentMode.CASH -> CASH
        PaymentMode.UPI, PaymentMode.BANK_TRANSFER, PaymentMode.CARD -> BANK
        PaymentMode.CREDIT -> if (isIncoming) ACCOUNTS_RECEIVABLE else ACCOUNTS_PAYABLE
    }

    fun expenseAccountForCategory(category: ExpenseCategory): LedgerAccount =
        findByCode(category.accountCode) ?: EXP_MISC
}

@Keep
@IgnoreExtraProperties
data class JournalLine(
    val accountCode: String = "",
    val accountName: String = "",
    val accountType: String = AccountType.ASSET.name,
    val debitPaise: Long = 0L,
    val creditPaise: Long = 0L,
    val memo: String? = null
) {
    val parsedAccountType: AccountType get() = AccountType.fromRaw(accountType)

    fun toMap(): Map<String, Any> = buildMap {
        put("accountCode", accountCode.trim().take(32))
        put("accountName", accountName.trim().take(100))
        put("accountType", AccountType.fromRaw(accountType).name)
        put("debitPaise", debitPaise.coerceAtLeast(0L))
        put("creditPaise", creditPaise.coerceAtLeast(0L))
        memo?.trim()?.takeIf { it.isNotEmpty() }?.let { put("memo", it.take(160)) }
    }
}

/**
 * Immutable double-entry journal header persisted in /businesses/{businessId}/journal_entries/{entryId}.
 * Posting requires exact equality: totalDebitPaise > 0 && totalDebitPaise == totalCreditPaise.
 * Records can NEVER be deleted — corrections happen exclusively via a mirrored Reversal entry.
 */
@Keep
@IgnoreExtraProperties
data class JournalEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val entryNumber: String = "",
    val entryDateMillis: Long = 0L,
    val referenceType: String = ReferenceType.MANUAL.name,
    val referenceId: String? = null,
    val narration: String = "",
    val status: String = JournalStatus.POSTED.name,
    val reversalOfEntryId: String? = null,
    val reversedByEntryId: String? = null,
    val reversalReason: String? = null,
    val totalDebitPaise: Long = 0L,
    val totalCreditPaise: Long = 0L,
    val lines: List<JournalLine> = emptyList(),
    val actorUid: String = "",
    val actorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedReferenceType: ReferenceType get() = ReferenceType.fromRaw(referenceType)
    val parsedStatus: JournalStatus get() = JournalStatus.fromRaw(status)
    val isReversed: Boolean get() = parsedStatus == JournalStatus.REVERSED
    val isReversalEntry: Boolean get() = !reversalOfEntryId.isNullOrBlank()
    val isBalanced: Boolean
        get() = lines.size >= 2 && totalDebitPaise > 0L && totalDebitPaise == totalCreditPaise
    val effectiveDateMillis: Long
        get() = entryDateMillis.takeIf { it > 0L } ?: createdAt?.toDate()?.time ?: 0L

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>,
        authorName: String
    ): Map<String, Any> {
        val computedDebit = lines.sumOf { it.debitPaise.coerceAtLeast(0L) }
        val computedCredit = lines.sumOf { it.creditPaise.coerceAtLeast(0L) }
        return buildMap {
            put("ownerId", ownerUid)
            put("businessId", targetBusinessId)
            put("memberUids", members.distinct().take(50))
            put("entryNumber", entryNumber.trim().take(40))
            put("entryDateMillis", entryDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
            put("referenceType", ReferenceType.fromRaw(referenceType).name)
            referenceId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("referenceId", it.take(128)) }
            put("narration", narration.trim().ifBlank { "Journal Entry" }.take(300))
            put("status", JournalStatus.fromRaw(status).name)
            reversalOfEntryId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("reversalOfEntryId", it.take(128)) }
            reversalReason?.trim()?.takeIf { it.isNotEmpty() }?.let { put("reversalReason", it.take(300)) }
            put("totalDebitPaise", computedDebit)
            put("totalCreditPaise", computedCredit)
            put("lines", lines.map { it.toMap() })
            put("actorUid", ownerUid)
            put("actorName", authorName.trim().ifBlank { "Team Member" }.take(120))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }
    }
}
