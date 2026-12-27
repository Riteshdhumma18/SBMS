package com.example.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.data.model.Product
import com.example.domain.accounting.FinancialCalculator
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import java.io.FileOutputStream

object BarcodeLabelUtility {
    fun generateDeterministicBarcodeValue(sku: String): String {
        val clean = sku.uppercase().replace(Regex("[^A-Z0-9]"), "").take(6).ifBlank { "VYP" }
        val suffix = (System.currentTimeMillis() % 100_000L).toString().padStart(5, '0')
        return "VY$clean$suffix"
    }

    fun generateCode128Bitmap(
        content: String,
        widthPx: Int = 640,
        heightPx: Int = 200
    ): Bitmap? {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val matrix: BitMatrix = MultiFormatWriter().encode(
                trimmed,
                BarcodeFormat.CODE_128,
                widthPx,
                heightPx
            )
            val pixels = IntArray(widthPx * heightPx)
            for (y in 0 until heightPx) {
                val offset = y * widthPx
                for (x in 0 until widthPx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, widthPx, 0, 0, widthPx, heightPx)
            }
        }.getOrNull()
    }

    fun renderPrintableLabelBitmap(
        businessName: String,
        product: Product,
        widthPx: Int = 720,
        heightPx: Int = 420
    ): Bitmap {
        val barcodeValue = product.barcode.ifBlank { product.sku }
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(8f, 8f, widthPx - 8f, heightPx - 8f, borderPaint)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        canvas.drawText(businessName.take(36), 28f, 44f, headerPaint)
        canvas.drawText(product.name.take(34), 28f, 88f, titlePaint)
        val priceText = buildString {
            append("Price ")
            append(FinancialCalculator.formatInrPaise(product.effectiveSellingPricePaise))
            if (product.mrpPaise > product.effectiveSellingPricePaise) {
                append("  (MRP ")
                append(FinancialCalculator.formatInrPaise(product.mrpPaise))
                append(")")
            }
        }
        canvas.drawText(priceText, 28f, 128f, metaPaint)
        canvas.drawText("SKU: ${product.sku}", 28f, 162f, headerPaint)

        val bars = generateCode128Bitmap(barcodeValue, widthPx = widthPx - 80, heightPx = 155)
        if (bars != null) {
            val dest = Rect(40, 185, widthPx - 40, 340)
            canvas.drawBitmap(bars, null, dest, null)
            bars.recycle()
        }

        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 26f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(barcodeValue, widthPx / 2f, 384f, codePaint)

        return bitmap
    }

    fun printBarcodeLabel(
        context: Context,
        businessName: String,
        product: Product
    ): Boolean {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val jobName = "Label_${product.sku.ifBlank { product.id }}"
        val labelBitmap = renderPrintableLabelBitmap(businessName, product)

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
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                val doc = PdfDocument()
                try {
                    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
                    val page = doc.startPage(pageInfo)
                    val targetRect = Rect(48, 48, 547, 338)
                    page.canvas.drawBitmap(labelBitmap, null, targetRect, null)
                    doc.finishPage(page)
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

            override fun onFinish() {
                if (!labelBitmap.isRecycled) {
                    labelBitmap.recycle()
                }
            }
        }

        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        return true
    }
}
