package com.example.domain.tax

import com.example.data.model.IndianState
import com.example.data.model.IndianStates
import com.example.data.model.SupplyType
import com.example.data.model.TaxSupplyCategory
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

data class GstRuleConfig(
    val engineVersion: String = CURRENT_VERSION,
    val supportedSlabs: List<Int> = listOf(0, 5, 12, 18, 28),
    val enableRoundOff: Boolean = false,
    val isCompositionScheme: Boolean = false,
    val gstRegistered: Boolean = true
) {
    companion object {
        const val CURRENT_VERSION = "2026.1-IN-GST"
    }
}

data class GstinValidationResult(
    val isValid: Boolean,
    val normalizedGstin: String,
    val stateCode: String?,
    val state: IndianState?,
    val errorMessage: String? = null,
    val isChecksumValid: Boolean = true,
    val checksumWarning: String? = null
)

data class GstLineInput(
    val description: String,
    val hsnSacCode: String = "",
    val quantity: BigDecimal,
    val unitPriceRupees: BigDecimal,
    val discountRupees: BigDecimal = BigDecimal.ZERO,
    val gstRatePercent: Int,
    val cessPercent: BigDecimal = BigDecimal.ZERO,
    val taxInclusive: Boolean = false,
    val discountPercent: BigDecimal = BigDecimal.ZERO,
    val supplyCategory: TaxSupplyCategory = TaxSupplyCategory.TAXABLE,
    val productId: String = "",
    val sku: String = "",
    val unit: String = "PCS"
)

data class GstLineBreakdown(
    val description: String,
    val hsnSacCode: String,
    val quantity: BigDecimal,
    val taxableAmountPaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val cessPaise: Long,
    val totalGstPaise: Long,
    val lineTotalPaise: Long,
    val gstRatePercent: Int,
    val supplyType: SupplyType,
    val utgstPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val unitPricePaise: Long = 0L,
    val discountPercent: Double = 0.0,
    val taxInclusive: Boolean = false,
    val supplyCategory: TaxSupplyCategory = TaxSupplyCategory.TAXABLE,
    val productId: String = "",
    val sku: String = "",
    val unit: String = "PCS"
)

data class GstSlabSummary(
    val gstRatePercent: Int,
    val taxableAmountPaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val cessPaise: Long,
    val utgstPaise: Long = 0L
)

data class GstInvoiceComputation(
    val supplyType: SupplyType,
    val lines: List<GstLineBreakdown>,
    val slabSummaries: List<GstSlabSummary>,
    val taxableTotalPaise: Long,
    val cgstTotalPaise: Long,
    val sgstTotalPaise: Long,
    val igstTotalPaise: Long,
    val cessTotalPaise: Long,
    val totalGstPaise: Long,
    val grandTotalPaise: Long,
    val utgstTotalPaise: Long = 0L,
    val itemDiscountTotalPaise: Long = 0L,
    val invoiceDiscountPaise: Long = 0L,
    val roundOffPaise: Long = 0L,
    val taxEngineVersion: String = GstRuleConfig.CURRENT_VERSION
) {
    val discountTotalPaise: Long get() = itemDiscountTotalPaise + invoiceDiscountPaise
}

/**
 * Deterministic Indian GST engine using BigDecimal arithmetic (HALF_UP) and integer paise output.
 * Supports CGST+SGST, CGST+UTGST (Union Territories without legislature), IGST, Cess,
 * Exempt/Nil-Rated/Zero-Rated supplies, item & invoice-level discounts, and Rupee round-off.
 * Never delegates tax or accounting calculations to AI.
 */
object GstCalculator {
    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$")
    private const val GSTIN_CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val HUNDRED = BigDecimal("100")
    private val TWO = BigDecimal("2")
    val SUPPORTED_GST_SLABS = listOf(0, 5, 12, 18, 28)

    fun computeGstinCheckDigit(first14: String): Char? {
        if (first14.length != 14) return null
        var sum = 0
        for (i in 0 until 14) {
            val codePoint = GSTIN_CHARSET.indexOf(first14[i])
            if (codePoint < 0) return null
            val factor = if (i % 2 == 0) 1 else 2
            val product = codePoint * factor
            sum += (product / 36) + (product % 36)
        }
        val checkCode = (36 - (sum % 36)) % 36
        return GSTIN_CHARSET[checkCode]
    }

    fun validateGstin(
        rawGstin: String,
        strictChecksum: Boolean = false
    ): GstinValidationResult {
        val normalized = rawGstin.trim().uppercase()
        if (normalized.isEmpty()) {
            return GstinValidationResult(
                isValid = true,
                normalizedGstin = "",
                stateCode = null,
                state = null,
                errorMessage = null,
                isChecksumValid = true
            )
        }
        if (normalized.length != 15) {
            return GstinValidationResult(
                isValid = false,
                normalizedGstin = normalized,
                stateCode = null,
                state = null,
                errorMessage = "GSTIN must be 15 characters (currently ${normalized.length}).",
                isChecksumValid = false
            )
        }
        if (!GSTIN_REGEX.matches(normalized)) {
            return GstinValidationResult(
                isValid = false,
                normalizedGstin = normalized,
                stateCode = null,
                state = null,
                errorMessage = "Invalid GSTIN format. Expected e.g. 27AABCU9603R1ZM.",
                isChecksumValid = false
            )
        }
        val stateCode = normalized.substring(0, 2)
        val state = IndianStates.findByCode(stateCode)
            ?: return GstinValidationResult(
                isValid = false,
                normalizedGstin = normalized,
                stateCode = stateCode,
                state = null,
                errorMessage = "Unknown GST state code '$stateCode' in GSTIN.",
                isChecksumValid = false
            )

        val expectedCheckDigit = computeGstinCheckDigit(normalized.substring(0, 14))
        val checksumOk = expectedCheckDigit != null && normalized[14] == expectedCheckDigit
        val warning = if (!checksumOk && expectedCheckDigit != null) {
            "Check digit mismatch (expected '$expectedCheckDigit'). Verify GSTIN carefully."
        } else null

        if (strictChecksum && !checksumOk) {
            return GstinValidationResult(
                isValid = false,
                normalizedGstin = normalized,
                stateCode = stateCode,
                state = state,
                errorMessage = warning ?: "Invalid GSTIN checksum.",
                isChecksumValid = false,
                checksumWarning = warning
            )
        }

        return GstinValidationResult(
            isValid = true,
            normalizedGstin = normalized,
            stateCode = stateCode,
            state = state,
            errorMessage = null,
            isChecksumValid = checksumOk,
            checksumWarning = warning
        )
    }

    fun determineSupplyType(
        supplierStateCode: String,
        placeOfSupplyStateCode: String
    ): SupplyType {
        val supplier = supplierStateCode.trim()
        val pos = placeOfSupplyStateCode.trim()
        return if (supplier == pos) {
            if (IndianStates.usesUtgst(supplier)) {
                SupplyType.INTRA_UT
            } else {
                SupplyType.INTRA_STATE
            }
        } else {
            SupplyType.INTER_STATE
        }
    }

    fun calculateLineItem(
        input: GstLineInput,
        supplierStateCode: String,
        placeOfSupplyStateCode: String,
        isCompositionScheme: Boolean = false,
        config: GstRuleConfig = GstRuleConfig(isCompositionScheme = isCompositionScheme),
        extraAllocatedDiscountRupees: BigDecimal = BigDecimal.ZERO
    ): GstLineBreakdown {
        val baseSupplyType = determineSupplyType(supplierStateCode, placeOfSupplyStateCode)
        val qty = input.quantity.max(BigDecimal.ZERO)
        val unitPrice = input.unitPriceRupees.max(BigDecimal.ZERO)
        val grossBeforeDiscount = qty.multiply(unitPrice)

        val pctDiscount = grossBeforeDiscount
            .multiply(input.discountPercent.coerceIn(BigDecimal.ZERO, HUNDRED))
            .divide(HUNDRED, 4, RoundingMode.HALF_UP)
        val itemDiscountRupees = pctDiscount.add(input.discountRupees.max(BigDecimal.ZERO))
            .min(grossBeforeDiscount)
            .max(BigDecimal.ZERO)
        val totalLineDiscount = itemDiscountRupees
            .add(extraAllocatedDiscountRupees.max(BigDecimal.ZERO))
            .min(grossBeforeDiscount)
        val netLineRupees = grossBeforeDiscount.subtract(totalLineDiscount).max(BigDecimal.ZERO)

        val isExemptOrZero = !config.gstRegistered ||
            config.isCompositionScheme ||
            isCompositionScheme ||
            input.supplyCategory != TaxSupplyCategory.TAXABLE ||
            input.gstRatePercent <= 0

        val effectiveSupplyType = if (input.supplyCategory != TaxSupplyCategory.TAXABLE) {
            SupplyType.EXEMPT_ZERO
        } else {
            baseSupplyType
        }

        if (isExemptOrZero) {
            val taxablePaise = rupeesToPaise(netLineRupees)
            return GstLineBreakdown(
                description = input.description,
                hsnSacCode = input.hsnSacCode,
                quantity = qty,
                taxableAmountPaise = taxablePaise,
                cgstPaise = 0L,
                sgstPaise = 0L,
                igstPaise = 0L,
                cessPaise = 0L,
                totalGstPaise = 0L,
                lineTotalPaise = taxablePaise,
                gstRatePercent = if (input.supplyCategory != TaxSupplyCategory.TAXABLE || !config.gstRegistered || config.isCompositionScheme || isCompositionScheme) 0 else input.gstRatePercent,
                supplyType = effectiveSupplyType,
                utgstPaise = 0L,
                discountPaise = rupeesToPaise(itemDiscountRupees),
                unitPricePaise = rupeesToPaise(unitPrice),
                discountPercent = input.discountPercent.toDouble().coerceIn(0.0, 100.0),
                taxInclusive = input.taxInclusive,
                supplyCategory = input.supplyCategory,
                productId = input.productId,
                sku = input.sku,
                unit = input.unit
            )
        }

        val gstRate = BigDecimal(input.gstRatePercent)
        val cessRate = input.cessPercent.max(BigDecimal.ZERO)
        val combinedRate = gstRate.add(cessRate)

        val taxableRupees: BigDecimal
        val totalTaxRupees: BigDecimal
        val gstRupees: BigDecimal
        val cessRupees: BigDecimal

        if (input.taxInclusive) {
            val divisor = HUNDRED.add(combinedRate).divide(HUNDRED, 8, RoundingMode.HALF_UP)
            taxableRupees = netLineRupees.divide(divisor, 4, RoundingMode.HALF_UP)
            totalTaxRupees = netLineRupees.subtract(taxableRupees).max(BigDecimal.ZERO)
            gstRupees = if (combinedRate > BigDecimal.ZERO) {
                totalTaxRupees.multiply(gstRate).divide(combinedRate, 4, RoundingMode.HALF_UP)
            } else BigDecimal.ZERO
            cessRupees = totalTaxRupees.subtract(gstRupees).max(BigDecimal.ZERO)
        } else {
            taxableRupees = netLineRupees
            gstRupees = taxableRupees.multiply(gstRate).divide(HUNDRED, 4, RoundingMode.HALF_UP)
            cessRupees = taxableRupees.multiply(cessRate).divide(HUNDRED, 4, RoundingMode.HALF_UP)
        }

        val taxablePaise = rupeesToPaise(taxableRupees)
        val cessPaise = rupeesToPaise(cessRupees)
        val gstPaise = rupeesToPaise(gstRupees)

        val cgstPaise: Long
        val sgstPaise: Long
        val utgstPaise: Long
        val igstPaise: Long
        when (effectiveSupplyType) {
            SupplyType.INTRA_STATE -> {
                val halfPaise = rupeesToPaise(gstRupees.divide(TWO, 4, RoundingMode.HALF_UP))
                cgstPaise = halfPaise
                sgstPaise = (gstPaise - halfPaise).coerceAtLeast(0L)
                utgstPaise = 0L
                igstPaise = 0L
            }
            SupplyType.INTRA_UT -> {
                val halfPaise = rupeesToPaise(gstRupees.divide(TWO, 4, RoundingMode.HALF_UP))
                cgstPaise = halfPaise
                sgstPaise = 0L
                utgstPaise = (gstPaise - halfPaise).coerceAtLeast(0L)
                igstPaise = 0L
            }
            SupplyType.INTER_STATE -> {
                cgstPaise = 0L
                sgstPaise = 0L
                utgstPaise = 0L
                igstPaise = gstPaise
            }
            SupplyType.EXEMPT_ZERO -> {
                cgstPaise = 0L
                sgstPaise = 0L
                utgstPaise = 0L
                igstPaise = 0L
            }
        }

        val totalGstPaise = cgstPaise + sgstPaise + utgstPaise + igstPaise + cessPaise
        val lineTotalPaise = taxablePaise + totalGstPaise

        return GstLineBreakdown(
            description = input.description,
            hsnSacCode = input.hsnSacCode,
            quantity = qty,
            taxableAmountPaise = taxablePaise,
            cgstPaise = cgstPaise,
            sgstPaise = sgstPaise,
            igstPaise = igstPaise,
            cessPaise = cessPaise,
            totalGstPaise = totalGstPaise,
            lineTotalPaise = lineTotalPaise,
            gstRatePercent = input.gstRatePercent,
            supplyType = effectiveSupplyType,
            utgstPaise = utgstPaise,
            discountPaise = rupeesToPaise(itemDiscountRupees),
            unitPricePaise = rupeesToPaise(unitPrice),
            discountPercent = input.discountPercent.toDouble().coerceIn(0.0, 100.0),
            taxInclusive = input.taxInclusive,
            supplyCategory = input.supplyCategory,
            productId = input.productId,
            sku = input.sku,
            unit = input.unit
        )
    }

    fun summarizeInvoice(
        lines: List<GstLineInput>,
        supplierStateCode: String,
        placeOfSupplyStateCode: String,
        isCompositionScheme: Boolean = false,
        invoiceDiscountRupees: BigDecimal = BigDecimal.ZERO,
        invoiceDiscountPercent: BigDecimal = BigDecimal.ZERO,
        config: GstRuleConfig = GstRuleConfig(isCompositionScheme = isCompositionScheme)
    ): GstInvoiceComputation {
        val supplyType = determineSupplyType(supplierStateCode, placeOfSupplyStateCode)
        if (lines.isEmpty()) {
            return GstInvoiceComputation(
                supplyType = supplyType,
                lines = emptyList(),
                slabSummaries = emptyList(),
                taxableTotalPaise = 0L,
                cgstTotalPaise = 0L,
                sgstTotalPaise = 0L,
                igstTotalPaise = 0L,
                cessTotalPaise = 0L,
                totalGstPaise = 0L,
                grandTotalPaise = 0L,
                utgstTotalPaise = 0L,
                taxEngineVersion = config.engineVersion
            )
        }

        val netLineAmounts = lines.map { input ->
            val gross = input.quantity.max(BigDecimal.ZERO).multiply(input.unitPriceRupees.max(BigDecimal.ZERO))
            val pctDisc = gross.multiply(input.discountPercent.coerceIn(BigDecimal.ZERO, HUNDRED))
                .divide(HUNDRED, 4, RoundingMode.HALF_UP)
            val totalItemDisc = pctDisc.add(input.discountRupees.max(BigDecimal.ZERO)).min(gross)
            gross.subtract(totalItemDisc).max(BigDecimal.ZERO)
        }
        val subtotalAfterItemDiscount = netLineAmounts.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
        val invDiscFromPct = subtotalAfterItemDiscount
            .multiply(invoiceDiscountPercent.coerceIn(BigDecimal.ZERO, HUNDRED))
            .divide(HUNDRED, 4, RoundingMode.HALF_UP)
        val totalInvoiceDiscount = invDiscFromPct
            .add(invoiceDiscountRupees.max(BigDecimal.ZERO))
            .min(subtotalAfterItemDiscount)
            .max(BigDecimal.ZERO)

        val extraDiscounts = if (totalInvoiceDiscount > BigDecimal.ZERO && subtotalAfterItemDiscount > BigDecimal.ZERO) {
            var allocatedSum = BigDecimal.ZERO
            val rawShares = netLineAmounts.map { lineNet ->
                val share = totalInvoiceDiscount.multiply(lineNet)
                    .divide(subtotalAfterItemDiscount, 4, RoundingMode.HALF_UP)
                allocatedSum = allocatedSum.add(share)
                share
            }.toMutableList()
            val remainder = totalInvoiceDiscount.subtract(allocatedSum)
            if (remainder.compareTo(BigDecimal.ZERO) != 0) {
                val maxIdx = netLineAmounts.indices.maxByOrNull { netLineAmounts[it] } ?: 0
                rawShares[maxIdx] = rawShares[maxIdx].add(remainder).max(BigDecimal.ZERO)
            }
            rawShares
        } else {
            List(lines.size) { BigDecimal.ZERO }
        }

        val breakdowns = lines.mapIndexed { idx, input ->
            calculateLineItem(
                input = input,
                supplierStateCode = supplierStateCode,
                placeOfSupplyStateCode = placeOfSupplyStateCode,
                isCompositionScheme = config.isCompositionScheme || isCompositionScheme,
                config = config,
                extraAllocatedDiscountRupees = extraDiscounts[idx]
            )
        }

        val slabs = breakdowns.groupBy { it.gstRatePercent }
            .toSortedMap()
            .map { (rate, items) ->
                GstSlabSummary(
                    gstRatePercent = rate,
                    taxableAmountPaise = items.sumOf { it.taxableAmountPaise },
                    cgstPaise = items.sumOf { it.cgstPaise },
                    sgstPaise = items.sumOf { it.sgstPaise },
                    igstPaise = items.sumOf { it.igstPaise },
                    cessPaise = items.sumOf { it.cessPaise },
                    utgstPaise = items.sumOf { it.utgstPaise }
                )
            }

        val taxableTotal = breakdowns.sumOf { it.taxableAmountPaise }
        val cgstTotal = breakdowns.sumOf { it.cgstPaise }
        val sgstTotal = breakdowns.sumOf { it.sgstPaise }
        val utgstTotal = breakdowns.sumOf { it.utgstPaise }
        val igstTotal = breakdowns.sumOf { it.igstPaise }
        val cessTotal = breakdowns.sumOf { it.cessPaise }
        val totalGst = cgstTotal + sgstTotal + utgstTotal + igstTotal + cessTotal
        val rawGrand = taxableTotal + totalGst

        val roundedGrand = if (config.enableRoundOff && rawGrand > 0L) {
            ((rawGrand + 50L) / 100L) * 100L
        } else {
            rawGrand
        }
        val roundOffPaise = roundedGrand - rawGrand

        val allExemptZero = breakdowns.all { it.supplyType == SupplyType.EXEMPT_ZERO }
        val resolvedHeaderSupply = if (allExemptZero) SupplyType.EXEMPT_ZERO else supplyType

        return GstInvoiceComputation(
            supplyType = resolvedHeaderSupply,
            lines = breakdowns,
            slabSummaries = slabs,
            taxableTotalPaise = taxableTotal,
            cgstTotalPaise = cgstTotal,
            sgstTotalPaise = sgstTotal,
            igstTotalPaise = igstTotal,
            cessTotalPaise = cessTotal,
            totalGstPaise = totalGst,
            grandTotalPaise = roundedGrand,
            utgstTotalPaise = utgstTotal,
            itemDiscountTotalPaise = breakdowns.sumOf { it.discountPaise },
            invoiceDiscountPaise = rupeesToPaise(totalInvoiceDiscount),
            roundOffPaise = roundOffPaise,
            taxEngineVersion = config.engineVersion
        )
    }

    private fun rupeesToPaise(rupees: BigDecimal): Long =
        rupees.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()

    private fun BigDecimal.coerceIn(min: BigDecimal, max: BigDecimal): BigDecimal =
        when {
            this < min -> min
            this > max -> max
            else -> this
        }
}
