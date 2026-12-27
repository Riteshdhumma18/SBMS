package com.example.core.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.model.BusinessProfile
import com.example.data.model.IndianStates
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.domain.accounting.FinancialCalculator
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object InvoicePdfUtility {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 32f
    private const val RIGHT_X = PAGE_WIDTH - MARGIN_X

    fun suggestedPdfFilename(invoice: Invoice): String {
        val safeNo = invoice.invoiceNumber
            .ifBlank { invoice.id.ifBlank { "invoice" } }
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "${safeNo}.pdf"
    }

    fun generatePdfDocument(
        business: BusinessProfile,
        invoice: Invoice,
        party: Party? = null
    ): PdfDocument {
        val doc = PdfDocument()
        val dateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)

        val navyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val boldSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 8.8f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val monoBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 10f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0E7490")
            textSize = 13f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val fillBandPaint = Paint().apply {
            color = Color.parseColor("#F1F5F9")
            style = Paint.Style.FILL
        }

        val lines = invoice.lineItems.ifEmpty {
            listOf(
                InvoiceLineRecord(
                    productName = "${invoice.parsedType.label} Consolidated",
                    quantityMillis = 1000L,
                    taxablePaise = invoice.taxableTotalPaise,
                    gstPaise = invoice.totalGstPaise,
                    unit = "LOT",
                    unitPricePaise = invoice.taxableTotalPaise,
                    lineTotalPaise = invoice.grandTotalPaise
                )
            )
        }

        val sellerName = invoice.businessName.ifBlank { business.name }
        val sellerAddr = invoice.businessAddress.ifBlank {
            listOf(business.address, business.city, business.stateName, business.pinCode)
                .filter { it.isNotBlank() }
                .joinToString(", ")
        }
        val sellerGstin = invoice.businessGstin?.takeIf { it.isNotBlank() }
            ?: business.gstin?.takeIf { it.isNotBlank() }
        val docHeading = when {
            invoice.parsedStatus == InvoiceStatus.DRAFT -> "DRAFT ESTIMATE (NOT FINAL)"
            invoice.parsedStatus == InvoiceStatus.CANCELLED -> "${invoice.parsedType.label.uppercase()} (CANCELLED)"
            else -> invoice.parsedType.label.uppercase()
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
        var canvas = page.canvas
        var y = 38f

        fun drawHeaderBlock(c: Canvas, isFirstPage: Boolean): Float {
            var curY = 38f
            c.drawText(sellerName.take(44), MARGIN_X, curY, navyPaint)
            c.drawText(docHeading, RIGHT_X, curY, accentPaint)
            curY += 14f

            if (sellerAddr.isNotBlank()) {
                c.drawText(sellerAddr.take(78), MARGIN_X, curY, subHeaderPaint)
                curY += 12f
            }
            val contactLine = buildString {
                if (!sellerGstin.isNullOrBlank()) append("GSTIN: $sellerGstin")
                if (business.contactNumber.isNotBlank()) {
                    if (isNotEmpty()) append("  •  ")
                    append("Ph: ${business.contactNumber}")
                }
            }
            if (contactLine.isNotBlank()) {
                c.drawText(contactLine, MARGIN_X, curY, boldSmallPaint)
            }
            val invNoText = "No: ${invoice.invoiceNumber.ifBlank { "UNASSIGNED" }}"
            c.drawText(invNoText, RIGHT_X, curY, monoBoldPaint)
            curY += 12f

            val dateMillis = invoice.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val metaRight = buildString {
                append("Date: ${dateFormat.format(Date(dateMillis))}")
                if (invoice.financialYearCode.isNotBlank()) append("  |  FY ${invoice.financialYearCode}")
            }
            c.drawText(metaRight, RIGHT_X, curY, Paint(subHeaderPaint).apply { textAlign = Paint.Align.RIGHT })
            if (!invoice.originalInvoiceNumber.isNullOrBlank()) {
                c.drawText("Against Inv: ${invoice.originalInvoiceNumber}", MARGIN_X, curY, boldSmallPaint)
            }
            curY += 10f
            c.drawLine(MARGIN_X, curY, RIGHT_X, curY, linePaint)
            curY += 14f

            if (isFirstPage) {
                val posState = IndianStates.findByCode(invoice.placeOfSupplyStateCode)?.name
                    ?: "State ${invoice.placeOfSupplyStateCode}"
                c.drawRect(MARGIN_X, curY - 10f, RIGHT_X, curY + 34f, fillBandPaint)
                c.drawText("BILL TO", MARGIN_X + 8f, curY + 2f, labelPaint)
                c.drawText("PLACE OF SUPPLY & TAX", MARGIN_X + 290f, curY + 2f, labelPaint)
                curY += 14f

                c.drawText(invoice.partyName.ifBlank { "Walk-in Customer" }.take(40), MARGIN_X + 8f, curY, boldSmallPaint)
                c.drawText("$posState (${invoice.placeOfSupplyStateCode}) • ${invoice.parsedSupplyType.label}", MARGIN_X + 290f, curY, bodyPaint)
                curY += 12f

                val buyerMeta = buildString {
                    val custGstin = invoice.customerGstin?.takeIf { it.isNotBlank() } ?: party?.gstin
                    if (!custGstin.isNullOrBlank()) append("GSTIN: $custGstin")
                    val ph = party?.phone?.takeIf { it.isNotBlank() }
                    if (!ph.isNullOrBlank()) {
                        if (isNotEmpty()) append("  •  ")
                        append(ph)
                    }
                    if (isEmpty()) append("Unregistered / Retail Supply")
                }
                c.drawText(buyerMeta, MARGIN_X + 8f, curY, subHeaderPaint)
                c.drawText("Payment Mode: ${invoice.parsedPaymentMethod.label}", MARGIN_X + 290f, curY, subHeaderPaint)
                curY += 18f
            }

            // Table header
            c.drawRect(MARGIN_X, curY - 10f, RIGHT_X, curY + 8f, fillBandPaint)
            c.drawText("#", MARGIN_X + 4f, curY + 2f, labelPaint)
            c.drawText("ITEM / SKU", MARGIN_X + 22f, curY + 2f, labelPaint)
            c.drawText("HSN/SAC", MARGIN_X + 205f, curY + 2f, labelPaint)
            c.drawText("QTY", MARGIN_X + 275f, curY + 2f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
            c.drawText("RATE", MARGIN_X + 335f, curY + 2f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
            c.drawText("TAXABLE", MARGIN_X + 410f, curY + 2f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
            c.drawText("GST", MARGIN_X + 468f, curY + 2f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
            c.drawText("TOTAL", RIGHT_X - 4f, curY + 2f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
            curY += 18f
            return curY
        }

        y = drawHeaderBlock(canvas, isFirstPage = true)

        lines.forEachIndexed { index, item ->
            if (y > PAGE_HEIGHT - 175f) {
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
                canvas = page.canvas
                y = drawHeaderBlock(canvas, isFirstPage = false)
            }
            val qtyDisplay = formatQuantity(item.quantityMillis, item.unit)
            val ratePaise = if (item.unitPricePaise > 0L) item.unitPricePaise else item.taxablePaise
            val nameText = buildString {
                append(item.productName.take(28))
                if (item.discountPaise > 0L) append(" (-${FinancialCalculator.formatInrPaise(item.discountPaise)})")
            }
            canvas.drawText("${index + 1}", MARGIN_X + 4f, y, bodyPaint)
            canvas.drawText(nameText.take(32), MARGIN_X + 22f, y, boldSmallPaint)
            canvas.drawText(item.hsnSacCode.ifBlank { "-" }.take(10), MARGIN_X + 205f, y, subHeaderPaint)
            canvas.drawText(qtyDisplay, MARGIN_X + 275f, y, monoPaint)
            canvas.drawText(FinancialCalculator.formatInrPaise(ratePaise), MARGIN_X + 335f, y, monoPaint)
            canvas.drawText(FinancialCalculator.formatInrPaise(item.taxablePaise), MARGIN_X + 410f, y, monoPaint)
            val gstLabel = if (item.gstRatePercent > 0) "${item.gstRatePercent}% " + FinancialCalculator.formatInrPaise(item.gstPaise) else FinancialCalculator.formatInrPaise(item.gstPaise)
            canvas.drawText(gstLabel, MARGIN_X + 468f, y, monoPaint)
            canvas.drawText(FinancialCalculator.formatInrPaise(item.effectiveLineTotalPaise), RIGHT_X - 4f, y, monoPaint)
            y += 12f

            if (item.sku.isNotBlank() || item.parsedSupplyCategory != com.example.data.model.TaxSupplyCategory.TAXABLE) {
                val subMeta = buildString {
                    if (item.sku.isNotBlank()) append("SKU: ${item.sku}")
                    if (item.parsedSupplyCategory != com.example.data.model.TaxSupplyCategory.TAXABLE) {
                        if (isNotEmpty()) append(" • ")
                        append(item.parsedSupplyCategory.label)
                    }
                }
                canvas.drawText(subMeta, MARGIN_X + 22f, y, subHeaderPaint)
                y += 11f
            }
            canvas.drawLine(MARGIN_X, y, RIGHT_X, y, Paint(linePaint).apply { color = Color.parseColor("#E2E8F0") })
            y += 10f
        }

        if (y > PAGE_HEIGHT - 180f) {
            doc.finishPage(page)
            pageNum += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            canvas = page.canvas
            y = 48f
        }

        y += 6f
        val summaryLeftX = MARGIN_X + 290f

        fun drawSummaryRow(label: String, amountText: String, bold: Boolean = false) {
            canvas.drawText(label, summaryLeftX, y, if (bold) boldSmallPaint else subHeaderPaint)
            canvas.drawText(amountText, RIGHT_X - 4f, y, if (bold) monoBoldPaint else monoPaint)
            y += 13f
        }

        if (invoice.discountTotalPaise > 0L) {
            drawSummaryRow("Total Discounts", "-${FinancialCalculator.formatInrPaise(invoice.discountTotalPaise)}")
        }
        drawSummaryRow("Taxable Value", FinancialCalculator.formatInrPaise(invoice.taxableTotalPaise))
        if (invoice.cgstTotalPaise > 0L) {
            drawSummaryRow("CGST", FinancialCalculator.formatInrPaise(invoice.cgstTotalPaise))
        }
        if (invoice.sgstTotalPaise > 0L) {
            drawSummaryRow("SGST", FinancialCalculator.formatInrPaise(invoice.sgstTotalPaise))
        }
        if (invoice.utgstTotalPaise > 0L) {
            drawSummaryRow("UTGST", FinancialCalculator.formatInrPaise(invoice.utgstTotalPaise))
        }
        if (invoice.igstTotalPaise > 0L) {
            drawSummaryRow("IGST", FinancialCalculator.formatInrPaise(invoice.igstTotalPaise))
        }
        if (invoice.cessTotalPaise > 0L) {
            drawSummaryRow("GST Cess", FinancialCalculator.formatInrPaise(invoice.cessTotalPaise))
        }
        if (invoice.roundOffPaise != 0L) {
            val sign = if (invoice.roundOffPaise > 0L) "+" else "-"
            drawSummaryRow("Round-Off", "$sign${FinancialCalculator.formatInrPaise(kotlin.math.abs(invoice.roundOffPaise))}")
        }

        canvas.drawLine(summaryLeftX, y - 4f, RIGHT_X, y - 4f, linePaint)
        y += 8f
        drawSummaryRow("GRAND TOTAL", FinancialCalculator.formatInrPaise(invoice.grandTotalPaise), bold = true)
        drawSummaryRow("Amount Paid (${invoice.parsedPaymentMethod.label})", FinancialCalculator.formatInrPaise(invoice.paidAmountPaise))
        drawSummaryRow("Balance Due", FinancialCalculator.formatInrPaise(invoice.outstandingPaise), bold = invoice.outstandingPaise > 0L)

        if (!invoice.notes.isNullOrBlank()) {
            canvas.drawText("Notes: ${invoice.notes.take(65)}", MARGIN_X, y - 38f, subHeaderPaint)
        }

        val footerY = (PAGE_HEIGHT - 36f).coerceAtLeast(y + 16f)
        canvas.drawLine(MARGIN_X, footerY - 12f, RIGHT_X, footerY - 12f, linePaint)
        canvas.drawText(
            "Generated by VyaparOS • Engine ${invoice.taxEngineVersion.ifBlank { "2026.1-IN-GST" }} • Deterministic local GST calculation (manual GSTN filing).",
            MARGIN_X,
            footerY,
            subHeaderPaint
        )

        doc.finishPage(page)
        return doc
    }

    fun writePdfToUri(
        context: Context,
        uri: Uri,
        business: BusinessProfile,
        invoice: Invoice,
        party: Party? = null
    ): Result<Unit> = runCatching {
        val pdf = generatePdfDocument(business, invoice, party)
        try {
            val out = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open destination file stream.")
            out.use { stream ->
                pdf.writeTo(stream)
            }
        } finally {
            pdf.close()
        }
    }

    fun shareInvoicePdf(
        context: Context,
        business: BusinessProfile,
        invoice: Invoice,
        party: Party? = null
    ): Result<Unit> = runCatching {
        val cacheFolder = File(context.cacheDir, "invoices").apply { mkdirs() }
        val file = File(cacheFolder, suggestedPdfFilename(invoice))
        val pdf = generatePdfDocument(business, invoice, party)
        try {
            FileOutputStream(file).use { stream ->
                pdf.writeTo(stream)
            }
        } finally {
            pdf.close()
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, "${invoice.parsedType.label} ${invoice.invoiceNumber} - ${business.name}")
            putExtra(Intent.EXTRA_TEXT, buildTextSummary(business, invoice))
            clipData = ClipData.newRawUri("Invoice PDF", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share ${invoice.invoiceNumber} PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareInvoiceTextSummary(
        context: Context,
        business: BusinessProfile,
        invoice: Invoice
    ): Result<Unit> = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${invoice.parsedType.label} ${invoice.invoiceNumber}")
            putExtra(Intent.EXTRA_TEXT, buildTextSummary(business, invoice))
        }
        val chooser = Intent.createChooser(intent, "Share Invoice Summary").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun printInvoice(
        context: Context,
        business: BusinessProfile,
        invoice: Invoice,
        party: Party? = null
    ): Boolean {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val jobName = "Invoice_${invoice.invoiceNumber.ifBlank { invoice.id }}"

        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(suggestedPdfFilename(invoice))
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                val doc = generatePdfDocument(business, invoice, party)
                try {
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        doc.writeTo(out)
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.localizedMessage)
                } finally {
                    doc.close()
                }
            }
        }

        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        return true
    }

    fun buildTextSummary(business: BusinessProfile, invoice: Invoice): String {
        val seller = invoice.businessName.ifBlank { business.name }
        val gstin = invoice.businessGstin?.takeIf { it.isNotBlank() } ?: business.gstin.orEmpty()
        return buildString {
            appendLine("$seller${if (gstin.isNotBlank()) " (GSTIN: $gstin)" else ""}")
            appendLine("${invoice.parsedType.label}: ${invoice.invoiceNumber}")
            appendLine("Customer: ${invoice.partyName}")
            appendLine("Taxable: ${FinancialCalculator.formatInrPaise(invoice.taxableTotalPaise)}")
            appendLine("Total GST: ${FinancialCalculator.formatInrPaise(invoice.totalGstPaise)}")
            appendLine("Grand Total: ${FinancialCalculator.formatInrPaise(invoice.grandTotalPaise)}")
            appendLine("Paid: ${FinancialCalculator.formatInrPaise(invoice.paidAmountPaise)} | Balance: ${FinancialCalculator.formatInrPaise(invoice.outstandingPaise)}")
        }.trim()
    }

    private fun formatQuantity(qtyMillis: Long, unit: String): String {
        val whole = qtyMillis / 1000L
        val rem = (qtyMillis % 1000L).toInt()
        val qtyStr = if (rem == 0) "$whole" else String.format(Locale.US, "%.2f", qtyMillis / 1000.0)
        return "$qtyStr ${unit.ifBlank { "PCS" }.take(5)}"
    }
}
