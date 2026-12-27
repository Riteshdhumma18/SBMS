package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ExpenseCategory(val label: String, val accountCode: String) {
    RENT("Rent", "5100"),
    ELECTRICITY("Electricity", "5110"),
    SALARIES("Salaries", "5120"),
    TRANSPORTATION("Transportation", "5130"),
    MARKETING("Marketing", "5140"),
    PACKAGING("Packaging", "5150"),
    MAINTENANCE("Maintenance", "5160"),
    INTERNET("Internet", "5170"),
    INSURANCE("Insurance", "5180"),
    BANK_CHARGES("Bank Charges", "5190"),
    UTILITIES("Utilities", "5200"),
    LOGISTICS("Logistics & Freight", "5210"),
    TAXES("Statutory & Fees", "5220"),
    MISCELLANEOUS("Miscellaneous", "5900"),
    OTHER("Other Operating", "5900"),
    CUSTOM("Custom Category", "5900");

    companion object {
        val primarySelectable: List<ExpenseCategory> = listOf(
            RENT,
            ELECTRICITY,
            SALARIES,
            TRANSPORTATION,
            MARKETING,
            PACKAGING,
            MAINTENANCE,
            INTERNET,
            INSURANCE,
            BANK_CHARGES,
            MISCELLANEOUS
        )

        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name == raw } ?: MISCELLANEOUS
    }
}

enum class ExpenseStatus(val label: String) {
    POSTED("Posted"),
    REVERSED("Reversed");

    companion object {
        fun fromRaw(raw: String?): ExpenseStatus =
            entries.firstOrNull { it.name == raw } ?: POSTED
    }
}

enum class PaymentMode(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    BANK_TRANSFER("Bank Transfer"),
    CARD("Card"),
    CREDIT("Credit");

    companion object {
        fun fromRaw(raw: String?): PaymentMode =
            entries.firstOrNull { it.name == raw } ?: UPI
    }
}

@Keep
@IgnoreExtraProperties
data class CustomExpenseCategory(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val accountCode: String = "5900",
    val description: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String>
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        put("name", name.trim().take(64))
        put("accountCode", accountCode.trim().ifBlank { "5900" }.take(16))
        description?.trim()?.takeIf { it.isNotEmpty() }?.let { put("description", it.take(200)) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

/**
 * Operating expense record.
 * ACCOUNTING INVARIANT: [amountPaise] is ALWAYS the net/taxable expense amount.
 * [gstInputCreditPaise] (CGST/SGST/IGST) is stored and accounted SEPARATELY as an Input Tax Credit asset.
 * Total cash/bank outflow = amountPaise + gstInputCreditPaise.
 */
@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val expenseNumber: String? = null,
    val title: String = "",
    val category: String = ExpenseCategory.MISCELLANEOUS.name,
    val customCategoryName: String? = null,
    val amountPaise: Long = 0L,
    val gstInputCreditPaise: Long = 0L,
    val gstRatePercent: Long = 0L,
    val cgstPaise: Long = 0L,
    val sgstPaise: Long = 0L,
    val igstPaise: Long = 0L,
    val paymentMode: String = PaymentMode.UPI.name,
    val vendorName: String? = null,
    val vendorGstin: String? = null,
    val vendorInvoiceNumber: String? = null,
    val notes: String? = null,
    val receiptImageBase64: String? = null,
    val receiptExtractedByOcr: Boolean = false,
    val status: String = ExpenseStatus.POSTED.name,
    val journalEntryId: String? = null,
    val reversedAtMillis: Long? = null,
    val reversalReason: String? = null,
    val expenseDateMillis: Long? = null,
    val branchId: String? = null,
    val branchName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: ExpenseCategory get() = ExpenseCategory.fromRaw(category)
    val parsedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
    val parsedStatus: ExpenseStatus get() = ExpenseStatus.fromRaw(status)
    val isReversed: Boolean get() = parsedStatus == ExpenseStatus.REVERSED
    val totalOutflowPaise: Long get() = amountPaise + gstInputCreditPaise
    val displayCategoryLabel: String
        get() = if (parsedCategory == ExpenseCategory.CUSTOM && !customCategoryName.isNullOrBlank()) {
            customCategoryName
        } else {
            parsedCategory.label
        }
    val effectiveDateMillis: Long get() = expenseDateMillis ?: createdAt?.toDate()?.time ?: 0L

    fun toCreateMap(
        ownerUid: String,
        targetBusinessId: String,
        members: List<String> = listOf(ownerUid)
    ): Map<String, Any> = buildMap {
        put("ownerId", ownerUid)
        put("businessId", targetBusinessId)
        put("memberUids", members.distinct().take(50))
        expenseNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("expenseNumber", it.take(40)) }
        put("title", title.trim().take(150))
        put("category", ExpenseCategory.fromRaw(category).name)
        customCategoryName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("customCategoryName", it.take(64)) }
        put("amountPaise", amountPaise.coerceAtLeast(0L))
        put("gstInputCreditPaise", gstInputCreditPaise.coerceAtLeast(0L))
        put("gstRatePercent", gstRatePercent.coerceIn(0L, 28L))
        put("cgstPaise", cgstPaise.coerceAtLeast(0L))
        put("sgstPaise", sgstPaise.coerceAtLeast(0L))
        put("igstPaise", igstPaise.coerceAtLeast(0L))
        put("paymentMode", PaymentMode.fromRaw(paymentMode).name)
        vendorName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("vendorName", it.take(150)) }
        vendorGstin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { put("vendorGstin", it.take(15)) }
        vendorInvoiceNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("vendorInvoiceNumber", it.take(40)) }
        notes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it.take(500)) }
        receiptImageBase64?.takeIf { it.isNotEmpty() && it.length <= 120_000 }?.let { put("receiptImageBase64", it) }
        put("receiptExtractedByOcr", receiptExtractedByOcr)
        put("status", ExpenseStatus.fromRaw(status).name)
        journalEntryId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("journalEntryId", it.take(128)) }
        expenseDateMillis?.takeIf { it > 0L }?.let { put("expenseDateMillis", it) }
        branchId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchId", it.take(64)) }
        branchName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("branchName", it.take(100)) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
