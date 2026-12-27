package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.IndianStates
import com.example.data.model.SupplyType
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.GstCalculator
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.GstSandboxViewModel

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OperationsHubScreen(
    sandboxViewModel: GstSandboxViewModel,
    modifier: Modifier = Modifier
) {
    val state by sandboxViewModel.state.collectAsStateWithLifecycle()
    val computation = state.computation
    val semantic = LocalVyaparColors.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = "DETERMINISTIC ENGINE",
                        containerColor = semantic.profitContainer,
                        contentColor = semantic.profit
                    )
                    Text(
                        text = "Billing & GST Tax Engine",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Every invoice, POS receipt, and purchase bill routes through GstCalculator using BigDecimal HALF_UP precision and integer paise storage.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(title = "Interactive GST Line Calculator")
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = state.itemName,
                        onValueChange = { sandboxViewModel.updateInputs(itemName = it) },
                        label = { Text("Item Description") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gst_item_name_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = state.quantityText,
                            onValueChange = { sandboxViewModel.updateInputs(quantityText = it) },
                            label = { Text("Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gst_qty_input")
                        )
                        OutlinedTextField(
                            value = state.unitPriceText,
                            onValueChange = { sandboxViewModel.updateInputs(unitPriceText = it) },
                            label = { Text("Rate (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("gst_rate_input")
                        )
                        OutlinedTextField(
                            value = state.discountText,
                            onValueChange = { sandboxViewModel.updateInputs(discountText = it) },
                            label = { Text("Discount (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("gst_discount_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "GST Slab",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GstCalculator.SUPPORTED_GST_SLABS.forEach { slab ->
                            FilterChip(
                                selected = state.gstRatePercent == slab,
                                onClick = { sandboxViewModel.updateInputs(gstRatePercent = slab) },
                                label = { Text("$slab%") },
                                modifier = Modifier.testTag("gst_slab_chip_$slab")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StateSelectorDropdown(
                            label = "Business State",
                            selectedCode = state.supplierStateCode,
                            onSelectCode = { sandboxViewModel.updateInputs(supplierStateCode = it) },
                            modifier = Modifier.weight(1f)
                        )
                        StateSelectorDropdown(
                            label = "Place of Supply",
                            selectedCode = state.placeOfSupplyStateCode,
                            onSelectCode = { sandboxViewModel.updateInputs(placeOfSupplyStateCode = it) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tax-Inclusive Pricing", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Extract GST backwards from MRP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.taxInclusive,
                            onCheckedChange = { sandboxViewModel.updateInputs(taxInclusive = it) },
                            modifier = Modifier.testTag("gst_inclusive_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Composition Scheme", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Zero tax charged on Bill of Supply",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.compositionScheme,
                            onCheckedChange = { sandboxViewModel.updateInputs(compositionScheme = it) },
                            modifier = Modifier.testTag("gst_composition_switch")
                        )
                    }
                }
            }

            item {
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Deterministic Tax Breakdown",
                            style = MaterialTheme.typography.titleMedium
                        )
                        StatusPill(
                            text = when (computation.supplyType) {
                                SupplyType.INTRA_STATE -> "INTRA-STATE"
                                SupplyType.INTRA_UT -> "INTRA-UT (UTGST)"
                                SupplyType.INTER_STATE -> "INTER-STATE"
                                SupplyType.EXEMPT_ZERO -> "EXEMPT / ZERO"
                            },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    BreakdownRow(
                        label = "Taxable Value",
                        value = FinancialCalculator.formatInrPaise(computation.taxableTotalPaise)
                    )
                    when (computation.supplyType) {
                        SupplyType.INTRA_STATE -> {
                            BreakdownRow(
                                label = "CGST (${state.gstRatePercent / 2.0}%)",
                                value = FinancialCalculator.formatInrPaise(computation.cgstTotalPaise)
                            )
                            BreakdownRow(
                                label = "SGST (${state.gstRatePercent / 2.0}%)",
                                value = FinancialCalculator.formatInrPaise(computation.sgstTotalPaise)
                            )
                        }
                        SupplyType.INTRA_UT -> {
                            BreakdownRow(
                                label = "CGST (${state.gstRatePercent / 2.0}%)",
                                value = FinancialCalculator.formatInrPaise(computation.cgstTotalPaise)
                            )
                            BreakdownRow(
                                label = "UTGST (${state.gstRatePercent / 2.0}%)",
                                value = FinancialCalculator.formatInrPaise(computation.utgstTotalPaise)
                            )
                        }
                        SupplyType.INTER_STATE -> {
                            BreakdownRow(
                                label = "IGST (${state.gstRatePercent}%)",
                                value = FinancialCalculator.formatInrPaise(computation.igstTotalPaise)
                            )
                        }
                        SupplyType.EXEMPT_ZERO -> {
                            BreakdownRow(
                                label = "GST (Exempt / Zero-Rated)",
                                value = FinancialCalculator.formatInrPaise(0L)
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Grand Invoice Total",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = FinancialCalculator.formatInrPaise(computation.grandTotalPaise),
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.headlineSmall),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("gst_grand_total_value")
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Engine ${computation.taxEngineVersion} • Supports local GST calculation & e-Invoice schema preparation. Does not automatically file GSTN returns or generate live IRNs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StateSelectorDropdown(
    label: String,
    selectedCode: String,
    onSelectCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedState = IndianStates.findByCode(selectedCode)

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedState?.let { "${it.code} - ${it.name}" } ?: selectedCode,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            IndianStates.all.forEach { st ->
                DropdownMenuItem(
                    text = { Text("${st.code} - ${st.name}") },
                    onClick = {
                        onSelectCode(st.code)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun BreakdownRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyLarge),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
