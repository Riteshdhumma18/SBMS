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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.model.Product
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.inventory.SmartInventoryBucket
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

@Composable
fun SmartInventoryScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    initialBucketKey: String,
    onAdjustStock: (Product) -> Unit,
    onTransferStock: (Product) -> Unit,
    onOpenStockHistory: () -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedBucket by rememberSaveable(initialBucketKey) {
        mutableStateOf(SmartInventoryBucket.fromKey(initialBucketKey))
    }
    LaunchedEffect(initialBucketKey) {
        selectedBucket = SmartInventoryBucket.fromKey(initialBucketKey)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Analyzing inventory velocity & aging...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(
                    icon = Icons.Outlined.Inventory2,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val canManageStock = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_INVENTORY)
                val entries = remember(data.smartInventory, selectedBucket) {
                    data.smartInventory.entriesFor(selectedBucket)
                }
                val bucketCapitalPaise = remember(entries) {
                    entries.sumOf { it.lockedCapitalPaise }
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SmartInventoryBucket.entries.forEach { bucket ->
                                val count = data.smartInventory.entriesFor(bucket).size
                                FilterChip(
                                    selected = selectedBucket == bucket,
                                    onClick = { selectedBucket = bucket },
                                    label = { Text("${bucket.shortTitle} ($count)") },
                                    modifier = Modifier.testTag("smart_bucket_${bucket.name.lowercase()}")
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedBucket.title,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = selectedBucket.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "${entries.size} SKUs • Valuation ${FinancialCalculator.formatInrPaise(bucketCapitalPaise)}",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                OutlinedButton(onClick = onOpenStockHistory) {
                                    Icon(Icons.Outlined.History, contentDescription = "Stock audit trail", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("History")
                                }
                            }
                        }
                    }

                    if (entries.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.Inventory2,
                                title = "No ${selectedBucket.shortTitle.lowercase()} products",
                                message = "All active items in this business currently fall outside the ${selectedBucket.title.lowercase()} threshold."
                            )
                        }
                    } else {
                        items(entries, key = { it.product.id.ifBlank { it.product.sku } }) { entry ->
                            val prod = entry.product
                            val (pillBg, pillFg) = when (selectedBucket) {
                                SmartInventoryBucket.LOW_STOCK,
                                SmartInventoryBucket.OUT_OF_STOCK,
                                SmartInventoryBucket.DEAD_STOCK -> semantic.lossContainer to semantic.loss
                                SmartInventoryBucket.EXPIRING,
                                SmartInventoryBucket.SLOW_MOVING -> semantic.warningContainer to semantic.warning
                                SmartInventoryBucket.FAST_MOVING -> semantic.profitContainer to semantic.profit
                            }

                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(prod.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = buildString {
                                                append("SKU ${prod.sku}")
                                                if (prod.category.isNotBlank()) append(" • ${prod.category}")
                                                if (prod.barcode.isNotBlank()) append(" • ${prod.barcode}")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    StatusPill(
                                        text = entry.statusBadge,
                                        containerColor = pillBg,
                                        contentColor = pillFg
                                    )
                                }

                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = entry.insightDetail,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "On hand: ${SmartInventoryEngine.formatUnits(prod.stockQuantityMillis)} ${prod.unit}",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge)
                                    )
                                    Text(
                                        text = "Value: ${FinancialCalculator.formatInrCompact(entry.lockedCapitalPaise)}",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                if (!data.isDemoMode && canManageStock) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { onAdjustStock(prod) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Outlined.QrCode2, contentDescription = "Stock action", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.size(4.dp))
                                            Text("Stock In / Out")
                                        }
                                        OutlinedButton(
                                            onClick = { onTransferStock(prod) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Transfer branch", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.size(4.dp))
                                            Text("Transfer")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
