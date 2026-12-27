package com.example

import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.domain.accounting.BusinessAlertType
import com.example.domain.accounting.DashboardAnalyticsEngine
import com.example.domain.accounting.DashboardDateFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DashboardAnalyticsEngineTest {

    private fun fixedMidMonthNoonMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 18)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    @Test
    fun `dashboard computes all 10 KPIs excluding cancelled invoices and accounting for returns`() {
        val now = fixedMidMonthNoonMillis()
        val dayMs = 86_400_000L

        val products = listOf(
            Product(
                id = "p1",
                name = "Basmati Rice 25kg",
                purchasePricePaise = 100_000L, // ₹1,000
                sellingPricePaise = 150_000L,
                stockQuantityMillis = 2_000L, // 2 units <= reorder 5 -> LOW_STOCK
                reorderLevelMillis = 5_000L,
                expiryDateMillis = now + 5 * dayMs, // 5 days -> EXPIRING_PRODUCTS
                active = true
            ),
            Product(
                id = "p2",
                name = "Sunflower Oil 15L",
                purchasePricePaise = 200_000L, // ₹2,000
                sellingPricePaise = 240_000L,
                stockQuantityMillis = 10_000L, // 10 units -> valuation ₹20,000
                reorderLevelMillis = 3_000L,
                active = true
            )
        )

        val invoices = listOf(
            // Today sale: ₹10,000 taxable, ₹1,800 GST, ₹11,800 grand, ₹8,000 paid -> ₹3,800 receivable
            Invoice(
                id = "i1",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PARTIALLY_PAID.name,
                taxableTotalPaise = 1_000_000L,
                cgstTotalPaise = 90_000L,
                sgstTotalPaise = 90_000L,
                grandTotalPaise = 1_180_000L,
                paidAmountPaise = 800_000L,
                invoiceDateMillis = now,
                lineItems = listOf(InvoiceLineRecord("p1", "Basmati Rice 25kg", 5_000L, 1_000_000L, 180_000L))
            ),
            // Cancelled sale today: MUST be excluded!
            Invoice(
                id = "i_cancel",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.CANCELLED.name,
                taxableTotalPaise = 5_000_000L,
                grandTotalPaise = 5_900_000L,
                paidAmountPaise = 0L,
                invoiceDateMillis = now
            ),
            // Credit note (return) today: ₹2,000 taxable, ₹360 GST, ₹2,360 grand, ₹2,360 settled (paid = grand)
            Invoice(
                id = "i_cn",
                invoiceType = InvoiceType.CREDIT_NOTE.name,
                status = InvoiceStatus.PAID.name,
                taxableTotalPaise = 200_000L,
                cgstTotalPaise = 18_000L,
                sgstTotalPaise = 18_000L,
                grandTotalPaise = 236_000L,
                paidAmountPaise = 236_000L,
                invoiceDateMillis = now,
                lineItems = listOf(InvoiceLineRecord("p1", "Basmati Rice 25kg", 1_000L, 200_000L, 36_000L))
            ),
            // Today purchase: ₹4,000 taxable, ₹4,720 grand, ₹1,720 paid -> ₹3,000 payable
            Invoice(
                id = "i_pur",
                invoiceType = InvoiceType.PURCHASE_BILL.name,
                status = InvoiceStatus.PARTIALLY_PAID.name,
                taxableTotalPaise = 400_000L,
                cgstTotalPaise = 36_000L,
                sgstTotalPaise = 36_000L,
                grandTotalPaise = 472_000L,
                paidAmountPaise = 172_000L,
                invoiceDateMillis = now
            ),
            // Earlier in same month (10 days ago): ₹15,000 sale -> tests declining sales vs today's ₹8,000? Wait: prior week window
            Invoice(
                id = "i_mtd",
                invoiceType = InvoiceType.POS_RECEIPT.name,
                status = InvoiceStatus.PAID.name,
                taxableTotalPaise = 2_000_000L,
                grandTotalPaise = 2_000_000L,
                paidAmountPaise = 2_000_000L,
                invoiceDateMillis = now - 9 * dayMs,
                lineItems = listOf(InvoiceLineRecord("p2", "Sunflower Oil 15L", 8_000L, 2_000_000L, 0L))
            )
        )

        val expenses = listOf(
            // Today expense ₹1,500
            Expense(
                id = "e1",
                title = "Delivery Van Fuel",
                category = ExpenseCategory.LOGISTICS.name,
                amountPaise = 150_000L,
                expenseDateMillis = now
            ),
            // Baseline expense 15 days ago ₹1,000 (recent 7d = 1500/7 ≈ 214/d vs baseline 1000/23 ≈ 43/d -> spike!)
            Expense(
                id = "e2",
                title = "Stationery",
                category = ExpenseCategory.OTHER.name,
                amountPaise = 100_000L,
                expenseDateMillis = now - 15 * dayMs
            )
        )

        val parties = listOf(Party(id = "c1", name = "A1 Mart", partyType = PartyType.CUSTOMER.name))

        val analytics = DashboardAnalyticsEngine.compute(
            invoices = invoices,
            expenses = expenses,
            products = products,
            parties = parties,
            filter = DashboardDateFilter.THIS_MONTH,
            nowMillis = now
        )

        // 1. Today's sales = ₹10,000 - ₹2,000 (credit note) = ₹8,000 (800,000 paise)
        assertEquals(800_000L, analytics.todaySalesPaise)
        // 2. Today's purchases = ₹4,000
        assertEquals(400_000L, analytics.todayPurchasesPaise)
        // 3. Today's expenses = ₹1,500
        assertEquals(150_000L, analytics.todayExpensesPaise)
        // 4. Today's gross profit = ₹8,000 - ₹4,000 = ₹4,000
        assertEquals(400_000L, analytics.todayGrossProfitPaise)
        // 5. MTD revenue = ₹8,000 + ₹20,000 = ₹28,000
        assertEquals(2_800_000L, analytics.mtdRevenuePaise)
        // 6. MTD expenses = ₹1,500 + ₹1,000 = ₹2,500 (15 days ago is Nov 3 -> same month!)
        assertEquals(250_000L, analytics.mtdExpensesPaise)
        // 7. MTD net profit = 28,000 - 4,000 - 2,500 = ₹21,500
        assertEquals(2_150_000L, analytics.mtdProfitPaise)
        // 8. Outstanding customer receivables = ₹3,800
        assertEquals(380_000L, analytics.outstandingCustomerPaymentsPaise)
        // 9. Supplier payables = ₹3,000
        assertEquals(300_000L, analytics.supplierPayablesPaise)
        // 10. Inventory valuation = (2 * 1,000) + (10 * 2,000) = ₹22,000 (2,200,000 paise)
        assertEquals(2_200_000L, analytics.inventoryValuationPaise)

        // Alerts: LOW_STOCK, EXPIRING_PRODUCTS, OUTSTANDING_PAYMENTS, UNUSUAL_EXPENSE, DECLINING_SALES
        val alertTypes = analytics.alerts.map { it.type }.toSet()
        assertTrue(BusinessAlertType.LOW_STOCK in alertTypes)
        assertTrue(BusinessAlertType.EXPIRING_PRODUCTS in alertTypes)
        assertTrue(BusinessAlertType.OUTSTANDING_PAYMENTS in alertTypes)
        assertTrue(BusinessAlertType.UNUSUAL_EXPENSE in alertTypes)
        assertTrue(BusinessAlertType.DECLINING_SALES in alertTypes)

        // Top selling products reflects credit note subtraction on p1 (5 - 1 = 4 units, ₹8,000 rev) & p2 (₹20,000 rev)
        assertEquals("p2", analytics.topSellingProducts.first().productId)
        val p1Stat = analytics.topSellingProducts.first { it.productId == "p1" }
        assertEquals(4_000L, p1Stat.quantityMillis)
        assertEquals(800_000L, p1Stat.revenuePaise)

        // Charts non-empty
        assertTrue(analytics.dailySalesSeries.isNotEmpty())
        assertEquals(6, analytics.monthlyRevenueSeries.size)
        assertEquals(7, analytics.profitTrendSeries.size)
        assertEquals(2, analytics.expenseBreakdown.size)
    }

    @Test
    fun `yesterday and custom date filters isolate period summary accurately`() {
        val now = fixedMidMonthNoonMillis()
        val dayMs = 86_400_000L
        val invoices = listOf(
            Invoice(
                id = "today_inv",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PAID.name,
                taxableTotalPaise = 500_000L,
                grandTotalPaise = 500_000L,
                paidAmountPaise = 500_000L,
                invoiceDateMillis = now
            ),
            Invoice(
                id = "yest_inv",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PAID.name,
                taxableTotalPaise = 300_000L,
                grandTotalPaise = 300_000L,
                paidAmountPaise = 300_000L,
                invoiceDateMillis = now - dayMs
            )
        )

        val yesterdayAnalytics = DashboardAnalyticsEngine.compute(
            invoices = invoices,
            expenses = emptyList(),
            products = emptyList(),
            parties = emptyList(),
            filter = DashboardDateFilter.YESTERDAY,
            nowMillis = now
        )
        assertEquals(300_000L, yesterdayAnalytics.periodSummary.totalSalesPaise)

        val customAnalytics = DashboardAnalyticsEngine.compute(
            invoices = invoices,
            expenses = emptyList(),
            products = emptyList(),
            parties = emptyList(),
            filter = DashboardDateFilter.CUSTOM,
            customStartMillis = now - dayMs,
            customEndMillis = now,
            nowMillis = now
        )
        assertEquals(800_000L, customAnalytics.periodSummary.totalSalesPaise)
    }
}
