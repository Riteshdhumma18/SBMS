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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.ErpModuleCategory
import com.example.data.model.ErpModuleId
import com.example.data.model.ErpModuleRegistry
import com.example.data.model.ErpModuleSpec
import com.example.data.model.ModuleReadiness
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ModulesCatalogScreen(
    onNavigateToModule: (ErpModuleId) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<ErpModuleCategory?>(null) }
    var inspectedModule by remember { mutableStateOf<ErpModuleSpec?>(null) }

    val filteredModules = remember(selectedCategory) {
        if (selectedCategory == null) ErpModuleRegistry.allModules
        else ErpModuleRegistry.allModules.filter { it.category == selectedCategory }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "VyaparOS Module Architecture",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "All 16 independent ERP modules mapped to business-isolated Firestore collections, deterministic engines, and security rules.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All (16)") },
                        modifier = Modifier.testTag("module_filter_all")
                    )
                    ErpModuleCategory.entries.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category.title) },
                            modifier = Modifier.testTag("module_filter_${category.name}")
                        )
                    }
                }
            }

            items(filteredModules, key = { it.id.name }) { module ->
                val semantic = LocalVyaparColors.current
                val isLive = module.readiness == ModuleReadiness.FOUNDATION_ACTIVE
                VyaparCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("module_card_${module.id.name}"),
                    onClick = { inspectedModule = module }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = module.title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = module.readiness.label,
                            containerColor = if (isLive) semantic.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isLive) semantic.profit else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = module.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = module.firestorePathPattern,
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    val selected = inspectedModule
    if (selected != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedModule = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = selected.title,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = selected.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Firestore Isolation Path", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = selected.firestorePathPattern,
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Deterministic / Service Engine", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = selected.deterministicEngine,
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Module Blueprint Capabilities", style = MaterialTheme.typography.labelLarge)
                    selected.capabilities.forEach { cap ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = cap,
                                tint = LocalVyaparColors.current.profit,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(text = cap, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (selected.readiness == ModuleReadiness.FOUNDATION_ACTIVE) {
                    Button(
                        onClick = {
                            inspectedModule = null
                            onNavigateToModule(selected.id)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_active_module_button")
                    ) {
                        Text("Open Active Workbench")
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
