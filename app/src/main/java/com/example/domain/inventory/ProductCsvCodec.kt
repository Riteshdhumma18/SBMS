package com.example.domain.inventory

import com.example.data.model.Product
import com.example.data.model.StockCostingMethod
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

data class CsvImportResult(
    val productsToCreate: List<Product>,
    val skippedRows: List<String>
)

object ProductCsvCodec {
    private val HEADER = listOf(
        "SKU",
        "Name",
        "Barcode",
        "Category",
        "Brand",
        "Description",
        "Unit",
        "PurchasePrice",
        "SellingPrice",
        "DiscountPercent",
        "MRP",
        "GstRatePercent",
        "HsnSacCode",
        "OpeningStock",
        "CurrentStock",
        "ReorderLevel",
        "TaxInclusive",
        "ExpiryDateMillis",
        "CostingMethod"
    )

    fun exportCsv(products: List<Product>): String {
        val sb = StringBuilder()
        sb.appendLine(HEADER.joinToString(","))
        products.forEach { prod ->
            val fields = listOf(
                prod.sku,
                prod.name,
                prod.barcode,
                prod.category,
                prod.brand,
                prod.description,
                prod.unit,
                paiseToRupees(prod.purchasePricePaise),
                paiseToRupees(prod.sellingPricePaise),
                prod.discountPercent.toString(),
                paiseToRupees(prod.mrpPaise),
                prod.gstRatePercent.toString(),
                prod.hsnSacCode,
                millisToQty(prod.openingStockMillis),
                millisToQty(prod.stockQuantityMillis),
                millisToQty(prod.reorderLevelMillis),
                prod.taxInclusive.toString(),
                (prod.expiryDateMillis?.takeIf { it > 0L } ?: 0L).toString(),
                prod.parsedCostingMethod.name
            )
            sb.appendLine(fields.joinToString(",") { escapeCsv(it) })
        }
        return sb.toString()
    }

    fun parseImportCsv(
        csvContent: String,
        existingProducts: List<Product>
    ): CsvImportResult {
        val lines = csvContent
            .lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .toList()
        if (lines.isEmpty()) {
            return CsvImportResult(emptyList(), listOf("CSV file is empty."))
        }

        val firstCols = parseCsvLine(lines.first()).map { it.trim().lowercase() }
        val hasHeader = firstCols.any { it == "sku" || it == "name" || it == "product name" }
        val dataLines = if (hasHeader) lines.drop(1) else lines
        val colIndex = if (hasHeader) {
            firstCols.withIndex().associate { (idx, name) -> name to idx }
        } else {
            emptyMap()
        }

        val seenBarcodes = existingProducts
            .filter { !it.archived && it.barcode.isNotBlank() }
            .map { it.barcode.trim().uppercase() }
            .toMutableSet()
        val seenSkus = existingProducts
            .filter { !it.archived && it.sku.isNotBlank() }
            .map { it.sku.trim().uppercase() }
            .toMutableSet()

        val valid = mutableListOf<Product>()
        val skipped = mutableListOf<String>()

        dataLines.forEachIndexed { idx, rawLine ->
            val rowNum = idx + (if (hasHeader) 2 else 1)
            val cols = parseCsvLine(rawLine)
            fun getCol(vararg names: String, fallbackIndex: Int): String {
                for (n in names) {
                    val i = colIndex[n]
                    if (i != null && i in cols.indices) return cols[i].trim()
                }
                return cols.getOrNull(fallbackIndex)?.trim().orEmpty()
            }

            val sku = getCol("sku", fallbackIndex = 0).uppercase()
            val name = getCol("name", "product name", fallbackIndex = 1)
            val barcode = getCol("barcode", fallbackIndex = 2).uppercase()
            val category = getCol("category", fallbackIndex = 3)
            val brand = getCol("brand", fallbackIndex = 4)
            val description = getCol("description", fallbackIndex = 5)
            val unit = getCol("unit", fallbackIndex = 6).uppercase().ifBlank { "PCS" }
            val costPaise = rupeesToPaise(getCol("purchaseprice", "cost", fallbackIndex = 7))
            val sellPaise = rupeesToPaise(getCol("sellingprice", "price", fallbackIndex = 8))
            val discountPct = getCol("discountpercent", "discount", fallbackIndex = 9)
                .toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
            val mrpPaise = rupeesToPaise(getCol("mrp", fallbackIndex = 10)).coerceAtLeast(sellPaise)
            val gstRaw = getCol("gstratepercent", "gst", fallbackIndex = 11).toLongOrNull() ?: 18L
            val gstSlab = gstRaw.takeIf { it in listOf(0L, 5L, 12L, 18L, 28L) } ?: 18L
            val hsn = getCol("hsnsaccode", "hsn", fallbackIndex = 12)
            val openQtyMillis = qtyToMillis(getCol("openingstock", fallbackIndex = 13))
            val currentQtyStr = getCol("currentstock", "stock", fallbackIndex = 14)
            val currentQtyMillis = if (currentQtyStr.isBlank()) openQtyMillis else qtyToMillis(currentQtyStr)
            val reorderMillis = qtyToMillis(getCol("reorderlevel", "minstock", fallbackIndex = 15))
            val taxInclusive = getCol("taxinclusive", fallbackIndex = 16).equals("true", ignoreCase = true)
            val expiryRaw = getCol("expirydatemillis", "expiry", fallbackIndex = 17).toLongOrNull()?.takeIf { it > 0L }
            val costingMethod = StockCostingMethod.fromRaw(getCol("costingmethod", fallbackIndex = 18)).name

            if (name.isBlank()) {
                skipped += "Row $rowNum: Missing product name"
                return@forEachIndexed
            }
            val effectiveSku = sku.ifBlank {
                name.uppercase().replace(Regex("[^A-Z0-9]"), "").take(8).ifBlank { "SKU$rowNum" }
            }
            if (!seenSkus.add(effectiveSku)) {
                skipped += "Row $rowNum ($name): Duplicate SKU '$effectiveSku'"
                return@forEachIndexed
            }
            if (barcode.isNotBlank() && !seenBarcodes.add(barcode)) {
                skipped += "Row $rowNum ($name): Duplicate barcode '$barcode'"
                return@forEachIndexed
            }

            valid += Product(
                name = name.take(150),
                sku = effectiveSku.take(64),
                barcode = barcode.take(64),
                category = category.take(60),
                brand = brand.take(60),
                description = description.take(500),
                hsnSacCode = hsn.take(16),
                unit = unit.take(20),
                gstRatePercent = gstSlab,
                purchasePricePaise = costPaise,
                sellingPricePaise = sellPaise,
                discountPercent = discountPct,
                mrpPaise = mrpPaise,
                openingStockMillis = openQtyMillis.coerceAtLeast(currentQtyMillis),
                stockQuantityMillis = currentQtyMillis,
                reorderLevelMillis = reorderMillis,
                expiryDateMillis = expiryRaw,
                costingMethod = costingMethod,
                taxInclusive = taxInclusive,
                active = true,
                archived = false
            )
        }

        return CsvImportResult(productsToCreate = valid, skippedRows = skipped)
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n')
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    private fun paiseToRupees(paise: Long): String =
        BigDecimal(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()

    private fun rupeesToPaise(raw: String): Long =
        raw.toBigDecimalOrNull()
            ?.max(BigDecimal.ZERO)
            ?.multiply(BigDecimal(100))
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.longValueExact() ?: 0L

    private fun millisToQty(millis: Long): String =
        BigDecimal(millis).divide(BigDecimal(1000), 3, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()

    private fun qtyToMillis(raw: String): Long =
        ((raw.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * 1000.0).roundToLong()
}
