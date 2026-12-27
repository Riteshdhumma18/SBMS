package com.example.domain.tax

import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.InvoiceType
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Generates sequential financial-year invoice numbers for Indian businesses,
 * e.g. BKE/26-27/0001, BKECN/26-27/0001.
 */
object InvoiceNumberGenerator {
    private val IST_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    fun computeFinancialYearCode(
        timestampMillis: Long = System.currentTimeMillis(),
        financialYearStartMonth: Int = 4
    ): String {
        val safeStartMonth = financialYearStartMonth.coerceIn(1, 12)
        val cal = Calendar.getInstance(IST_TIME_ZONE, Locale.US).apply { timeInMillis = timestampMillis }
        val year = cal.get(Calendar.YEAR)
        val month1Based = cal.get(Calendar.MONTH) + 1

        return if (safeStartMonth == 1) {
            val shortYear = year % 100
            String.format("%02d", shortYear)
        } else {
            val startYear = if (month1Based >= safeStartMonth) year else year - 1
            val endYear = (startYear + 1) % 100
            String.format("%02d-%02d", startYear % 100, endYear)
        }
    }

    fun resolveSeriesPrefix(
        basePrefix: String,
        invoiceType: InvoiceType
    ): String {
        val clean = basePrefix.trim().uppercase().replace(Regex("[^A-Z0-9]"), "").ifBlank { "INV" }.take(8)
        return when (invoiceType) {
            InvoiceType.TAX_INVOICE, InvoiceType.POS_RECEIPT -> clean
            InvoiceType.BILL_OF_SUPPLY -> "${clean}B"
            InvoiceType.CREDIT_NOTE -> "${clean}CN"
            InvoiceType.PURCHASE_ORDER -> "PO"
            InvoiceType.PURCHASE_BILL -> "PUR"
            InvoiceType.DEBIT_NOTE -> "DN"
        }
    }

    fun counterDocumentId(
        prefix: String,
        financialYearCode: String,
        invoiceType: InvoiceType
    ): String {
        val seriesPrefix = resolveSeriesPrefix(prefix, invoiceType)
        val cleanFy = financialYearCode.replace(Regex("[^A-Za-z0-9]"), "")
        return "${seriesPrefix}_${cleanFy}".take(64)
    }

    fun formatInvoiceNumber(
        basePrefix: String,
        financialYearCode: String,
        sequenceNumber: Long,
        invoiceType: InvoiceType
    ): String {
        val seriesPrefix = resolveSeriesPrefix(basePrefix, invoiceType)
        val seq = sequenceNumber.coerceAtLeast(1L).toString().padStart(4, '0')
        return "$seriesPrefix/$financialYearCode/$seq"
    }

    fun formatDraftNumber(
        basePrefix: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val clean = basePrefix.trim().uppercase().replace(Regex("[^A-Z0-9]"), "").ifBlank { "INV" }.take(6)
        val suffix = (timestampMillis % 100_000L).toString().padStart(5, '0')
        return "DRF-$clean-$suffix"
    }

    fun previewNextNumber(
        business: BusinessProfile,
        settings: BusinessSettings?,
        invoiceType: InvoiceType,
        existingCountInType: Int,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val prefix = settings?.invoicePrefix?.ifBlank { business.invoicePrefix } ?: business.invoicePrefix
        val startMonth = (settings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
        val fy = computeFinancialYearCode(timestampMillis, startMonth)
        return formatInvoiceNumber(prefix, fy, (existingCountInType + 1).toLong(), invoiceType)
    }
}
