package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.data.model.StockMovementType
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.inventory.SmartInventoryEngine
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StockHistoryFilter(val label: String) {
    ALL("All Events"),
    INWARD("Stock In / Purchase"),
    OUTWARD("Sales / Out"),
    TRANSFERS("Transfers"),
    RETURNS("Returns")
}

@Composable
fun StockHistoryScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by rememberSaveable { mutableStateOf(StockHistoryFilter.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading immutable stock audit log...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(
                    icon = Icons.Outlined.History,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

                val filtered = remember(data.snapshot.stockMovements, selectedFilter, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    data.snapshot.stockMovements.filter { mov ->
                        val type = mov.parsedMovementType
                        val matchesFilter = when (selectedFilter) {
                            StockHistoryFilter.ALL -> true
                            StockHistoryFilter.INWARD -> type == StockMovementType.OPENING_STOCK ||
                                type == StockMovementType.STOCK_IN ||
                                type == StockMovementType.PURCHASE ||
                                (type == StockMovementType.STOCK_ADJUSTMENT && mov.quantityDeltaMillis >= 0L)
                            StockHistoryFilter.OUTWARD -> type == StockMovementType.STOCK_OUT ||
                                type == StockMovementType.SALE ||
                                (type == StockMovementType.STOCK_ADJUSTMENT && mov.quantityDeltaMillis < 0L)
                            StockHistoryFilter.TRANSFERS -> type == StockMovementType.TRANSFER_IN ||
                                type == StockMovementType.TRANSFER_OUT
                            StockHistoryFilter.RETURNS -> type == StockMovementType.SALES_RETURN ||
                                type == StockMovementType.PURCHASE_RETURN
                        }
                        val matchesSearch = q.isEmpty() ||
                            mov.productName.lowercase().contains(q) ||
                            mov.sku.lowercase().contains(q) ||
                            mov.barcode.lowercase().contains(q) ||
                            mov.branchName.lowercase().contains(q) ||
                            mov.referenceId.lowercase().contains(q)
                        matchesFilter && matchesSearch
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Inventory Audit Trail", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${data.snapshot.stockMovements.size} immutable stock ledger movements recorded across ${data.snapshot.branches.size} branches.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Filter by product, SKU, barcode, branch or ref") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search history") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StockHistoryFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = selectedFilter == filter,
                                    onClick = { selectedFilter = filter },
                                    label = { Text(filter.label) },
                                    modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.History,
                                title = "No matching stock movements",
                                message = "Every opening stock, sale, purchase, return, adjustment, and branch transfer is logged here atomically."
                            )
                        }
                    } else {
                        items(filtered, key = { it.id.ifBlank { "${it.productId}_${it.movementDateMillis}_${it.quantityDeltaMillis}" } }) { mov ->
                            val isGain = mov.quantityDeltaMillis >= 0L
                            val sign = if (isGain) "+" else "-"
                            val deltaStr = "$sign${SmartInventoryEngine.formatUnits(kotlin.math.abs(mov.quantityDeltaMillis))}"
                            val tsText = mov.effectiveDateMillis.takeIf { it > 0L }?.let { dateFmt.format(Date(it)) } ?: "Just now"

                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mov.productName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "SKU ${mov.sku} • ${mov.branchName}" +
                                                (mov.counterpartyBranchName?.let { " ↔ $it" } ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    StatusPill(
                                        text = mov.parsedMovementType.label.uppercase(),
                                        containerColor = if (isGain) semantic.profitContainer else semantic.warningContainer,
                                        contentColor = if (isGain) semantic.profit else semantic.warning
                                    )
                                }

                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "$deltaStr (${SmartInventoryEngine.formatUnits(mov.previousStockMillis)} → ${SmartInventoryEngine.formatUnits(mov.newStockMillis)})",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                        color = if (isGain) semantic.profit else semantic.loss
                                    )
                                    Text(
                                        text = "WAC ${FinancialCalculator.formatInrCompact(mov.weightedAvgCostAfterPaise)}",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                                    )
                                }

                                Text(
                                    text = buildString {
                                        append(tsText)
                                        if (mov.referenceId.isNotBlank()) append(" • Ref ${mov.referenceId}")
                                        if (!mov.notes.isNullOrBlank()) append(" • ${mov.notes}")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
