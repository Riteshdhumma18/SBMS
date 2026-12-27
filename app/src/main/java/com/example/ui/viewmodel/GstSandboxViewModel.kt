package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstInvoiceComputation
import com.example.domain.tax.GstLineInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.math.BigDecimal

data class GstSandboxUiState(
    val itemName: String = "Standard Taxable Item",
    val quantityText: String = "2",
    val unitPriceText: String = "1000",
    val discountText: String = "0",
    val gstRatePercent: Int = 18,
    val supplierStateCode: String = "27",
    val placeOfSupplyStateCode: String = "27",
    val taxInclusive: Boolean = false,
    val compositionScheme: Boolean = false,
    val computation: GstInvoiceComputation = GstCalculator.summarizeInvoice(
        lines = listOf(
            GstLineInput(
                description = "Standard Taxable Item",
                quantity = BigDecimal("2"),
                unitPriceRupees = BigDecimal("1000"),
                gstRatePercent = 18
            )
        ),
        supplierStateCode = "27",
        placeOfSupplyStateCode = "27",
        isCompositionScheme = false
    )
)

class GstSandboxViewModel : ViewModel() {
    private val _state = MutableStateFlow(GstSandboxUiState())
    val state: StateFlow<GstSandboxUiState> = _state.asStateFlow()

    fun updateInputs(
        itemName: String? = null,
        quantityText: String? = null,
        unitPriceText: String? = null,
        discountText: String? = null,
        gstRatePercent: Int? = null,
        supplierStateCode: String? = null,
        placeOfSupplyStateCode: String? = null,
        taxInclusive: Boolean? = null,
        compositionScheme: Boolean? = null
    ) {
        _state.update { current ->
            val next = current.copy(
                itemName = itemName ?: current.itemName,
                quantityText = quantityText ?: current.quantityText,
                unitPriceText = unitPriceText ?: current.unitPriceText,
                discountText = discountText ?: current.discountText,
                gstRatePercent = gstRatePercent ?: current.gstRatePercent,
                supplierStateCode = supplierStateCode ?: current.supplierStateCode,
                placeOfSupplyStateCode = placeOfSupplyStateCode ?: current.placeOfSupplyStateCode,
                taxInclusive = taxInclusive ?: current.taxInclusive,
                compositionScheme = compositionScheme ?: current.compositionScheme
            )
            val qty = next.quantityText.toBigDecimalOrNull()?.max(BigDecimal.ZERO) ?: BigDecimal.ZERO
            val price = next.unitPriceText.toBigDecimalOrNull()?.max(BigDecimal.ZERO) ?: BigDecimal.ZERO
            val discount = next.discountText.toBigDecimalOrNull()?.max(BigDecimal.ZERO) ?: BigDecimal.ZERO
            val computation = GstCalculator.summarizeInvoice(
                lines = listOf(
                    GstLineInput(
                        description = next.itemName.ifBlank { "Item" },
                        quantity = qty,
                        unitPriceRupees = price,
                        discountRupees = discount,
                        gstRatePercent = next.gstRatePercent,
                        taxInclusive = next.taxInclusive
                    )
                ),
                supplierStateCode = next.supplierStateCode,
                placeOfSupplyStateCode = next.placeOfSupplyStateCode,
                isCompositionScheme = next.compositionScheme
            )
            next.copy(computation = computation)
        }
    }
}
