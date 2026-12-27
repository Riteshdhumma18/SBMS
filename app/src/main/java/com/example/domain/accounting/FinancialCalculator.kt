package com.example.domain.accounting

import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.domain.inventory.InventoryCostingEngine
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

data class DeterministicBusinessSummary(
    val totalSalesPaise: Long = 0L,
    val totalPurchasesPaise: Long = 0L,
    val totalExpensesPaise: Long = 0L,
    val grossProfitPaise: Long = 0L,
    val netProfitPaise: Long = 0L,
    val outputGstPaise: Long = 0L,
    val inputGstCreditPaise: Long = 0L,
    val purchaseItcPaise: Long = 0L,
    val expenseItcPaise: Long = 0L,
    val netGstPayablePaise: Long = 0L,
    val receivablesPaise: Long = 0L,
    val payablesPaise: Long = 0L,
    val collectedCashInflowPaise: Long = 0L,
    val activeProductsCount: Int = 0,
    val lowStockCount: Int = 0,
    val inventoryValuationPaise: Long = 0L,
    val customersCount: Int = 0,
    val suppliersCount: Int = 0,
    val totalInvoicesCount: Int = 0
)

/**
 * Deterministic accounting, P&L, inventory valuation, and Indian Rupee formatter.
 * All financial figures are derived strictly in integer paise without AI estimation.
 * DRAFT and CANCELLED invoices are never counted in sales, GST, profit, or receivables.
 */
object FinancialCalculator {
    private val indianLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()

    fun computeSummary(
        invoices: List<Invoice>,
        expenses: List<Expense>,
        products: List<Product>,
        parties: List<Party>,
        paymentTransactions: List<com.example.data.model.PaymentTransaction> = emptyList()
    ): DeterministicBusinessSummary {
        val activeInvoices = invoices.filter {
            it.parsedStatus != InvoiceStatus.CANCELLED &&
                it.parsedStatus != InvoiceStatus.DRAFT &&
                it.parsedType != InvoiceType.PURCHASE_ORDER
        }

        val salesInvoices = activeInvoices.filter {
            it.parsedType == InvoiceType.TAX_INVOICE ||
                it.parsedType == InvoiceType.BILL_OF_SUPPLY ||
                it.parsedType == InvoiceType.POS_RECEIPT
        }
        val creditNotes = activeInvoices.filter { it.parsedType == InvoiceType.CREDIT_NOTE }
        val purchaseBills = activeInvoices.filter { it.parsedType == InvoiceType.PURCHASE_BILL }
        val debitNotes = activeInvoices.filter { it.parsedType == InvoiceType.DEBIT_NOTE }

        val netSalesTaxable = (salesInvoices.sumOf { it.taxableTotalPaise } - creditNotes.sumOf { it.taxableTotalPaise })
            .coerceAtLeast(0L)
        val netPurchasesTaxable = (purchaseBills.sumOf { it.taxableTotalPaise } - debitNotes.sumOf { it.taxableTotalPaise })
            .coerceAtLeast(0L)

        val activeExpenses = expenses.filter { !it.isReversed }
        val totalExpensesPaise = activeExpenses.sumOf { it.amountPaise }
        val grossProfitPaise = netSalesTaxable - netPurchasesTaxable
        val netProfitPaise = grossProfitPaise - totalExpensesPaise

        val outputGst = (salesInvoices.sumOf { it.totalGstPaise } - creditNotes.sumOf { it.totalGstPaise })
            .coerceAtLeast(0L)
        val purchaseItc = (purchaseBills.sumOf { it.totalItcPaise } - debitNotes.sumOf { it.totalItcPaise })
            .coerceAtLeast(0L)
        val expenseItc = activeExpenses.sumOf { it.gstInputCreditPaise }
        val totalItc = purchaseItc + expenseItc
        val netGstPayable = (outputGst - totalItc).coerceAtLeast(0L)

        val receivables = (salesInvoices.sumOf { it.outstandingPaise } - creditNotes.sumOf { it.outstandingPaise })
            .coerceAtLeast(0L)
        val payables = (purchaseBills.sumOf { it.outstandingPaise } - debitNotes.sumOf { it.outstandingPaise })
            .coerceAtLeast(0L)

        // Never treat unpaid invoices as collected cash: sum only actual INFLOW PaymentTransactions
        // (or legacy paidAmountPaise only if no separate PaymentTransaction ledger exists yet)
        val collectedCashInflow = if (paymentTransactions.isNotEmpty()) {
            paymentTransactions
                .filter { it.parsedDirection == com.example.data.model.PaymentDirection.INFLOW && it.parsedPaymentMode != com.example.data.model.PaymentMode.CREDIT }
                .sumOf { it.amountPaise }
        } else {
            salesInvoices
                .filter { it.parsedPaymentMethod != com.example.data.model.PaymentMode.CREDIT }
                .sumOf { it.paidAmountPaise.coerceAtMost(it.grandTotalPaise) }
        }

        val activeProducts = products.filter { it.isVisibleActive }
        val lowStockCount = activeProducts.count { it.lowStock }
        val inventoryValuation = InventoryCostingEngine.computeTotalValuationPaise(activeProducts)

        val activeParties = parties.filter { !it.archived }
        val customersCount = activeParties.count {
            it.parsedPartyType == PartyType.CUSTOMER || it.parsedPartyType == PartyType.BOTH
        }
        val suppliersCount = activeParties.count {
            it.parsedPartyType == PartyType.SUPPLIER || it.parsedPartyType == PartyType.BOTH
        }

        return DeterministicBusinessSummary(
            totalSalesPaise = netSalesTaxable,
            totalPurchasesPaise = netPurchasesTaxable,
            totalExpensesPaise = totalExpensesPaise,
            grossProfitPaise = grossProfitPaise,
            netProfitPaise = netProfitPaise,
            outputGstPaise = outputGst,
            inputGstCreditPaise = totalItc,
            purchaseItcPaise = purchaseItc,
            expenseItcPaise = expenseItc,
            netGstPayablePaise = netGstPayable,
            receivablesPaise = receivables,
            payablesPaise = payables,
            collectedCashInflowPaise = collectedCashInflow,
            activeProductsCount = activeProducts.size,
            lowStockCount = lowStockCount,
            inventoryValuationPaise = inventoryValuation,
            customersCount = customersCount,
            suppliersCount = suppliersCount,
            totalInvoicesCount = activeInvoices.size
        )
    }

    fun formatInrPaise(paise: Long, includeDecimals: Boolean = true): String {
        val formatter = NumberFormat.getCurrencyInstance(indianLocale).apply {
            maximumFractionDigits = if (includeDecimals) 2 else 0
            minimumFractionDigits = if (includeDecimals) 2 else 0
        }
        val rupees = BigDecimal(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        return formatter.format(rupees)
    }

    fun formatInrCompact(paise: Long): String {
        val absRupees = kotlin.math.abs(paise) / 100.0
        val sign = if (paise < 0L) "-" else ""
        return when {
            absRupees >= 10_000_000.0 -> "${sign}₹${String.format(Locale.US, "%.2f", absRupees / 10_000_000.0)} Cr"
            absRupees >= 100_000.0 -> "${sign}₹${String.format(Locale.US, "%.2f", absRupees / 100_000.0)} L"
            absRupees >= 1_000.0 -> "${sign}₹${String.format(Locale.US, "%.1f", absRupees / 1_000.0)}K"
            else -> formatInrPaise(paise, includeDecimals = false)
        }
    }
}
