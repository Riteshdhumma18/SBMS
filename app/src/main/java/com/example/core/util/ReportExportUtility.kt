package com.example.core.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.BusinessProfile
import com.example.domain.accounting.GeneratedFinancialReport
import com.example.domain.accounting.ReportColumnAlign
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates publication-grade multi-page PDF and RFC 4180 CSV exports for all 13 VyaparOS financial reports.
 * Uses Android's built-in PdfDocument and zero-permission FileProvider sharing.
 */
object ReportExportUtility {
    private const val PAGE_WIDTH = 595 // A4 @ 72 DPI
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)

    fun suggestedFilename(report: GeneratedFinancialReport, extension: String): String {
        val slug = report.reportType.name.lowercase(Locale.US)
        val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(report.generatedAtMillis))
        return "vyaparos_${slug}_$ts.$extension"
    }

    fun exportCsv(business: BusinessProfile, report: GeneratedFinancialReport): String {
        val dateFmt = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US)
        val sb = StringBuilder()
        fun row(vararg cells: String) {
            sb.appendLine(cells.joinToString(",") { escapeCsv(it) })
        }

        row("Business", business.name)
        if (!business.gstin.isNullOrBlank()) row("GSTIN", business.gstin)
        row("Report", report.title)
        row("Accounting Basis", report.basisLabel)
        row("Filters", report.filterSummary)
        row("Generated At", dateFmt.format(Date(report.generatedAtMillis)))
        sb.appendLine()

        if (report.summaryMetrics.isNotEmpty()) {
            row("SUMMARY METRIC", "VALUE", "NOTE")
            report.summaryMetrics.forEach { m ->
                row(m.label, m.value, m.hint)
            }
            sb.appendLine()
        }

        row(*report.columns.map { it.header }.toTypedArray())
        report.rows.forEach { r ->
            row(*r.cells.map { it.replace("\n", " | ") }.toTypedArray())
        }
        report.totalsRow?.let { tot ->
            row(*tot.cells.map { it.replace("\n", " | ") }.toTypedArray())
        }

        if (report.formulaNotes.isNotEmpty()) {
            sb.appendLine()
            row("METHODOLOGY & FORMULAS")
            report.formulaNotes.forEach { note ->
                row(note.title, note.formula, note.detail)
            }
        }
        if (report.doubleCountGuardNote.isNotBlank()) {
            row("Data Integrity Note", report.doubleCountGuardNote)
        }
        return sb.toString()
    }

    private fun escapeCsv(raw: String): String {
        val cleaned = raw.replace("\r", " ")
        return if (cleaned.contains(",") || cleaned.contains("\"") || cleaned.contains("\n")) {
            "\"${cleaned.replace("\"", "\"\"")}\""
        } else {
            cleaned
        }
    }

    fun generatePdfDocument(
        business: BusinessProfile,
        report: GeneratedFinancialReport
    ): PdfDocument {
        val doc = PdfDocument()
        val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US)

        val navyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#13294B") }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0D7A5F") }
        val lightBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F4F6F9") }
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DCE6F5")
            textSize = 8.5f
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 8f
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 7.3f
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
        var canvas = page.canvas

        fun drawFooter() {
            canvas.drawLine(MARGIN_X, PAGE_HEIGHT - 34f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 34f, borderPaint)
            canvas.drawText(
                "${business.name} • Generated ${dateFmt.format(Date(report.generatedAtMillis))}",
                MARGIN_X,
                PAGE_HEIGHT - 22f,
                mutedPaint
            )
            val pLabel = "Page $pageNum"
            canvas.drawText(pLabel, PAGE_WIDTH - MARGIN_X - mutedPaint.measureText(pLabel), PAGE_HEIGHT - 22f, mutedPaint)
        }

        fun nextPage() {
            drawFooter()
            doc.finishPage(page)
            pageNum += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            canvas = page.canvas
        }

        // Top Navy Header Band
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 78f, navyPaint)
        canvas.drawText(business.name.ifBlank { "VyaparOS" }, MARGIN_X, 30f, whiteTitle)
        canvas.drawText(report.title, MARGIN_X, 48f, whiteSub.apply { textSize = 11f })
        canvas.drawText(report.filterSummary.take(96), MARGIN_X, 64f, whiteSub.apply { textSize = 8f })

        // Basis badge on top right
        val badgeText = report.basisLabel.uppercase(Locale.US)
        val badgeWidth = bodyBoldPaint.measureText(badgeText) + 18f
        val badgeRect = RectF(PAGE_WIDTH - MARGIN_X - badgeWidth, 20f, PAGE_WIDTH - MARGIN_X, 38f)
        canvas.drawRoundRect(badgeRect, 5f, 5f, accentPaint)
        canvas.drawText(badgeText, badgeRect.left + 9f, badgeRect.centerY() + 3f, whiteSub.apply { textSize = 7.5f })

        var y = 94f

        // Summary KPI cards strip
        if (report.summaryMetrics.isNotEmpty()) {
            val cols = report.summaryMetrics.size.coerceAtMost(4)
            val gap = 8f
            val cardW = (CONTENT_WIDTH - gap * (cols - 1)) / cols
            report.summaryMetrics.take(4).forEachIndexed { idx, metric ->
                val left = MARGIN_X + idx * (cardW + gap)
                canvas.drawRoundRect(RectF(left, y, left + cardW, y + 46f), 6f, 6f, lightBoxPaint)
                canvas.drawText(metric.label.take(20), left + 8f, y + 15f, mutedPaint)
                canvas.drawText(metric.value.take(18), left + 8f, y + 32f, headingPaint)
                if (metric.hint.isNotBlank()) {
                    canvas.drawText(metric.hint.take(20), left + 8f, y + 42f, mutedPaint)
                }
            }
            y += 60f
        }

        // Table Header
        val totalWeight = report.columns.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val colWidths = report.columns.map { (it.weight / totalWeight) * CONTENT_WIDTH }

        fun drawTableHeader() {
            canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 22f, navyPaint)
            var x = MARGIN_X
            report.columns.forEachIndexed { idx, col ->
                val w = colWidths[idx]
                val p = Paint(whiteSub).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = 7.8f }
                val txtX = if (col.align == ReportColumnAlign.END) x + w - 6f - p.measureText(col.header) else x + 6f
                canvas.drawText(col.header, txtX, y + 14f, p)
                x += w
            }
            y += 22f
        }

        drawTableHeader()

        report.rows.forEachIndexed { rowIdx, row ->
            val hasMultiline = row.cells.any { it.contains("\n") }
            val rowHeight = if (hasMultiline) 28f else 20f
            if (y + rowHeight > PAGE_HEIGHT - 60f) {
                nextPage()
                y = 40f
                drawTableHeader()
            }
            if (rowIdx % 2 == 1) {
                canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + rowHeight, stripePaint)
            }
            if (row.emphasize) {
                canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + rowHeight, lightBoxPaint)
            }
            var x = MARGIN_X
            report.columns.forEachIndexed { cIdx, col ->
                val w = colWidths[cIdx]
                val raw = row.cells.getOrNull(cIdx).orEmpty()
                val p = if (row.emphasize) bodyBoldPaint else bodyPaint
                val lines = raw.split("\n").take(2)
                lines.forEachIndexed { lIdx, line ->
                    val trimmed = ellipsizeToWidth(line, if (lIdx == 0) p else mutedPaint, w - 10f)
                    val drawPaint = if (lIdx == 0) p else mutedPaint
                    val txtX = if (col.align == ReportColumnAlign.END) x + w - 6f - drawPaint.measureText(trimmed) else x + 6f
                    val txtY = if (lines.size == 1) y + (rowHeight / 2f) + 3f else y + 11f + (lIdx * 10f)
                    canvas.drawText(trimmed, txtX, txtY, drawPaint)
                }
                x += w
            }
            canvas.drawLine(MARGIN_X, y + rowHeight, PAGE_WIDTH - MARGIN_X, y + rowHeight, borderPaint)
            y += rowHeight
        }

        report.totalsRow?.let { tot ->
            if (y + 24f > PAGE_HEIGHT - 60f) {
                nextPage()
                y = 40f
            }
            canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 22f, lightBoxPaint)
            var x = MARGIN_X
            report.columns.forEachIndexed { cIdx, col ->
                val w = colWidths[cIdx]
                val txt = ellipsizeToWidth(tot.cells.getOrNull(cIdx).orEmpty().replace("\n", " "), bodyBoldPaint, w - 10f)
                val txtX = if (col.align == ReportColumnAlign.END) x + w - 6f - bodyBoldPaint.measureText(txt) else x + 6f
                canvas.drawText(txt, txtX, y + 14f, bodyBoldPaint)
                x += w
            }
            canvas.drawLine(MARGIN_X, y + 22f, PAGE_WIDTH - MARGIN_X, y + 22f, borderPaint)
            y += 30f
        }

        // Formula & Methodology Notes
        if (report.formulaNotes.isNotEmpty() || report.doubleCountGuardNote.isNotBlank()) {
            y += 10f
            if (y + 80f > PAGE_HEIGHT - 45f) {
                nextPage()
                y = 40f
            }
            canvas.drawText("Methodology, Formulas & Accounting Basis", MARGIN_X, y, headingPaint)
            y += 14f
            report.formulaNotes.forEach { note ->
                if (y + 26f > PAGE_HEIGHT - 45f) {
                    nextPage()
                    y = 40f
                }
                canvas.drawText("${note.title}: ${note.formula}", MARGIN_X, y, bodyBoldPaint)
                y += 10f
                canvas.drawText(ellipsizeToWidth(note.detail, mutedPaint, CONTENT_WIDTH), MARGIN_X, y, mutedPaint)
                y += 13f
            }
            if (report.doubleCountGuardNote.isNotBlank()) {
                canvas.drawText(ellipsizeToWidth("Integrity: ${report.doubleCountGuardNote}", mutedPaint, CONTENT_WIDTH), MARGIN_X, y + 4f, mutedPaint)
            }
        }

        drawFooter()
        doc.finishPage(page)
        return doc
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    fun writePdfToUri(context: Context, uri: Uri, business: BusinessProfile, report: GeneratedFinancialReport): Result<Unit> = runCatching {
        val pdf = generatePdfDocument(business, report)
        try {
            val out = context.contentResolver.openOutputStream(uri) ?: error("Unable to open destination file.")
            out.use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    fun writeCsvToUri(context: Context, uri: Uri, business: BusinessProfile, report: GeneratedFinancialReport): Result<Unit> = runCatching {
        val csv = exportCsv(business, report)
        val out = context.contentResolver.openOutputStream(uri) ?: error("Unable to open destination file.")
        out.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
    }

    fun shareReportPdf(context: Context, business: BusinessProfile, report: GeneratedFinancialReport): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, suggestedFilename(report, "pdf"))
        val pdf = generatePdfDocument(business, report)
        try {
            FileOutputStream(file).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${report.title} - ${business.name}")
            putExtra(Intent.EXTRA_TEXT, "${report.title} (${report.basisLabel}) | ${report.filterSummary}")
            clipData = ClipData.newRawUri("Financial Report PDF", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${report.title} PDF").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }

    fun shareReportCsv(context: Context, business: BusinessProfile, report: GeneratedFinancialReport): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, suggestedFilename(report, "csv"))
        file.writeText(exportCsv(business, report), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${report.title} CSV - ${business.name}")
            clipData = ClipData.newRawUri("Financial Report CSV", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${report.title} CSV").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}
