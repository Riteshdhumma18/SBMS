package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.BranchLocation
import com.example.data.model.Product
import com.example.data.model.StockMovementType
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.inventory.InventoryCostingEngine
import com.example.domain.inventory.SmartInventoryEngine
import com.example.ui.components.VyaparCard
import com.example.ui.theme.VyaparMonoStyle
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StockMovementDialog(
    product: Product,
    branches: List<BranchLocation>,
    initialType: StockMovementType = StockMovementType.STOCK_IN,
    onDismiss: () -> Unit,
    onSubmit: (
        type: StockMovementType,
        deltaMillis: Long,
        unitCostPaise: Long,
        branch: BranchLocation,
        notes: String?
    ) -> Unit
) {
    val availableBranches = remember(branches) {
        branches.ifEmpty { listOf(BranchLocation.defaultMainBranch(product.businessId)) }
    }
    val selectableTypes = remember {
        listOf(
            StockMovementType.STOCK_IN,
            StockMovementType.STOCK_OUT,
            StockMovementType.STOCK_ADJUSTMENT,
            StockMovementType.SALES_RETURN,
            StockMovementType.PURCHASE_RETURN
        )
    }
    var selectedType by rememberSaveable { mutableStateOf(initialType) }
    var adjustmentPositive by rememberSaveable { mutableStateOf(true) }
    var selectedBranchId by rememberSaveable { mutableStateOf(availableBranches.first().id) }
    var branchExpanded by remember { mutableStateOf(false) }
    var qtyText by rememberSaveable { mutableStateOf("1") }
    var unitCostText by rememberSaveable {
        mutableStateOf(
            if (product.purchasePricePaise > 0L) {
                BigDecimal(product.purchasePricePaise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
            } else "0"
        )
    }
    var notes by rememberSaveable { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val selectedBranch = availableBranches.firstOrNull { it.id == selectedBranchId } ?: availableBranches.first()
    val qtyMillis = ((qtyText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * 1000.0).roundToLong()
    val isInward = when (selectedType) {
        StockMovementType.STOCK_IN, StockMovementType.SALES_RETURN -> true
        StockMovementType.STOCK_OUT, StockMovementType.PURCHASE_RETURN -> false
        StockMovementType.STOCK_ADJUSTMENT -> adjustmentPositive
        else -> selectedType.isInward
    }
    val signedDelta = if (isInward) qtyMillis else -qtyMillis
    val unitCostPaise = (unitCostText.toBigDecimalOrNull() ?: BigDecimal.ZERO)
        .max(BigDecimal.ZERO)
        .multiply(BigDecimal(100))
        .setScale(0, RoundingMode.HALF_UP)
        .min(BigDecimal.valueOf(Long.MAX_VALUE))
        .toLong()

    val previewOutcome = remember(product, signedDelta, unitCostPaise) {
        val strategy = InventoryCostingEngine.strategyFor(product.parsedCostingMethod)
        if (signedDelta >= 0L) {
            strategy.applyInward(
                currentStockMillis = product.stockQuantityMillis,
                currentWacPaise = product.purchasePricePaise,
                currentLots = product.fifoLots,
                addedQtyMillis = signedDelta,
                unitCostPaise = if (unitCostPaise > 0L) unitCostPaise else product.purchasePricePaise,
                timestampMillis = System.currentTimeMillis(),
                referenceId = "PREVIEW"
            )
        } else {
            strategy.applyOutward(
                currentStockMillis = product.stockQuantityMillis,
                currentWacPaise = product.purchasePricePaise,
                currentLots = product.fifoLots,
                removedQtyMillis = (-signedDelta).coerceAtMost(product.stockQuantityMillis)
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust Stock • ${product.name}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Current total: ${SmartInventoryEngine.formatUnits(product.stockQuantityMillis)} ${product.unit} • WAC: ${FinancialCalculator.formatInrPaise(product.purchasePricePaise)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectableTypes.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.label) }
                        )
                    }
                }

                if (selectedType == StockMovementType.STOCK_ADJUSTMENT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = adjustmentPositive,
                            onClick = { adjustmentPositive = true },
                            label = { Text("+ Increase Stock") }
                        )
                        FilterChip(
                            selected = !adjustmentPositive,
                            onClick = { adjustmentPositive = false },
                            label = { Text("- Decrease Stock") }
                        )
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = branchExpanded,
                    onExpandedChange = { branchExpanded = !branchExpanded }
                ) {
                    val branchQty = product.stockForBranch(selectedBranch.id)
                    OutlinedTextField(
                        value = "${selectedBranch.name} (${SmartInventoryEngine.formatUnits(branchQty)} ${product.unit})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Branch / Godown") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = branchExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = branchExpanded,
                        onDismissRequest = { branchExpanded = false }
                    ) {
                        availableBranches.forEach { br ->
                            DropdownMenuItem(
                                text = { Text("${br.name} (${SmartInventoryEngine.formatUnits(product.stockForBranch(br.id))} ${product.unit})") },
                                onClick = {
                                    selectedBranchId = br.id
                                    branchExpanded = false
                                }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Quantity (${product.unit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stock_movement_qty_input")
                    )
                    if (isInward) {
                        OutlinedTextField(
                            value = unitCostText,
                            onValueChange = { unitCostText = it },
                            label = { Text("Unit Cost (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Reason / Reference Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Projected After Transaction", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "New Stock: ${SmartInventoryEngine.formatUnits(previewOutcome.newStockMillis)} ${product.unit}",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                    )
                    Text(
                        text = "Updated Cost (${product.parsedCostingMethod.label}): ${FinancialCalculator.formatInrPaise(previewOutcome.newWeightedAvgCostPaise)}",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (qtyMillis <= 0L) {
                        errorMsg = "Quantity must be greater than zero."
                        return@Button
                    }
                    if (!isInward && qtyMillis > product.stockQuantityMillis) {
                        errorMsg = "Cannot remove more than ${SmartInventoryEngine.formatUnits(product.stockQuantityMillis)} ${product.unit}."
                        return@Button
                    }
                    onSubmit(
                        selectedType,
                        signedDelta,
                        unitCostPaise,
                        selectedBranch,
                        notes.trim().ifBlank { null }
                    )
                },
                modifier = Modifier.testTag("stock_movement_submit_btn")
            ) {
                Text("Commit Stock")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchTransferDialog(
    product: Product,
    branches: List<BranchLocation>,
    onDismiss: () -> Unit,
    onSubmit: (source: BranchLocation, target: BranchLocation, qtyMillis: Long, notes: String?) -> Unit
) {
    val availableBranches = remember(branches) {
        branches.ifEmpty { listOf(BranchLocation.defaultMainBranch(product.businessId)) }
    }
    var sourceId by rememberSaveable { mutableStateOf(availableBranches.first().id) }
    var targetId by rememberSaveable {
        mutableStateOf(availableBranches.getOrNull(1)?.id ?: availableBranches.first().id)
    }
    var sourceExpanded by remember { mutableStateOf(false) }
    var targetExpanded by remember { mutableStateOf(false) }
    var qtyText by rememberSaveable { mutableStateOf("1") }
    var notes by rememberSaveable { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val sourceBranch = availableBranches.firstOrNull { it.id == sourceId } ?: availableBranches.first()
    val targetBranch = availableBranches.firstOrNull { it.id == targetId } ?: availableBranches.first()
    val sourceAvailMillis = product.stockForBranch(sourceBranch.id)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Branch Stock Transfer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${product.name} (${product.sku})",
                    style = MaterialTheme.typography.titleSmall
                )
                if (availableBranches.size < 2) {
                    Text(
                        text = "Add a second branch or godown under Branches first to transfer stock between locations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = sourceExpanded,
                    onExpandedChange = { sourceExpanded = !sourceExpanded }
                ) {
                    OutlinedTextField(
                        value = "${sourceBranch.name} (${SmartInventoryEngine.formatUnits(sourceAvailMillis)} ${product.unit})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("From Branch") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sourceExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = sourceExpanded,
                        onDismissRequest = { sourceExpanded = false }
                    ) {
                        availableBranches.forEach { br ->
                            DropdownMenuItem(
                                text = { Text("${br.name} (${SmartInventoryEngine.formatUnits(product.stockForBranch(br.id))} ${product.unit})") },
                                onClick = {
                                    sourceId = br.id
                                    sourceExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = targetExpanded,
                    onExpandedChange = { targetExpanded = !targetExpanded }
                ) {
                    OutlinedTextField(
                        value = "${targetBranch.name} (${SmartInventoryEngine.formatUnits(product.stockForBranch(targetBranch.id))} ${product.unit})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("To Branch") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = targetExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = targetExpanded,
                        onDismissRequest = { targetExpanded = false }
                    ) {
                        availableBranches.forEach { br ->
                            DropdownMenuItem(
                                text = { Text("${br.name} (${SmartInventoryEngine.formatUnits(product.stockForBranch(br.id))} ${product.unit})") },
                                onClick = {
                                    targetId = br.id
                                    targetExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Transfer Quantity (${product.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Transfer Challan / Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qtyMillis = ((qtyText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * 1000.0).roundToLong()
                    when {
                        availableBranches.size < 2 -> errorMsg = "Create another branch first."
                        sourceBranch.id == targetBranch.id -> errorMsg = "Source and destination must differ."
                        qtyMillis <= 0L -> errorMsg = "Enter quantity greater than zero."
                        qtyMillis > sourceAvailMillis -> errorMsg = "Only ${SmartInventoryEngine.formatUnits(sourceAvailMillis)} ${product.unit} available in ${sourceBranch.name}."
                        else -> onSubmit(sourceBranch, targetBranch, qtyMillis, notes.trim().ifBlank { null })
                    }
                },
                enabled = availableBranches.size >= 2,
                modifier = Modifier.testTag("branch_transfer_submit_btn")
            ) {
                Text("Transfer")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ManageBranchesDialog(
    branches: List<BranchLocation>,
    canManage: Boolean,
    onDismiss: () -> Unit,
    onCreateBranch: (BranchLocation) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Branches & Godowns") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                branches.forEach { br ->
                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${br.name} (${br.code})" + if (br.isPrimary) " • Primary" else "",
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (!br.address.isNullOrBlank()) {
                            Text(
                                text = br.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (canManage) {
                    Text("Add New Branch / Warehouse", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Branch Name (e.g. Pune Godown)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.uppercase() },
                        label = { Text("Short Code (e.g. PUN-01)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Address (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (canManage) {
                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val trimmedCode = code.trim().uppercase().ifBlank {
                            trimmedName.uppercase().replace(Regex("[^A-Z0-9]"), "").take(6).ifBlank { "BR02" }
                        }
                        if (trimmedName.isEmpty()) {
                            errorMsg = "Branch name is required."
                            return@Button
                        }
                        onCreateBranch(
                            BranchLocation(
                                name = trimmedName,
                                code = trimmedCode,
                                address = address.trim().ifBlank { null },
                                isPrimary = false,
                                active = true
                            )
                        )
                        name = ""
                        code = ""
                        address = ""
                        errorMsg = null
                    },
                    modifier = Modifier.testTag("add_branch_submit_btn")
                ) {
                    Text("Add Branch")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
