package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.BranchLocation
import com.example.data.model.BusinessMembership
import com.example.data.model.Employee
import com.example.data.model.IndianStates
import com.example.data.model.Product
import com.example.data.model.UserRole
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.branch.MultiBranchEngine
import com.example.domain.branch.StockTransferValidation
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchEditorDialog(
    initial: BranchLocation?,
    employees: List<Employee>,
    defaultStateCode: String,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (BranchLocation) -> Unit
) {
    val isEdit = initial != null && initial.id.isNotBlank()
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var code by remember(initial) { mutableStateOf(initial?.code.orEmpty()) }
    var address by remember(initial) { mutableStateOf(initial?.address.orEmpty()) }
    var city by remember(initial) { mutableStateOf(initial?.city.orEmpty()) }
    var stateCode by remember(initial) {
        mutableStateOf(initial?.stateCode?.takeIf { it.length == 2 } ?: defaultStateCode.ifBlank { "27" })
    }
    var phone by remember(initial) { mutableStateOf(initial?.phone.orEmpty()) }
    var managerEmployeeId by remember(initial) { mutableStateOf(initial?.managerEmployeeId.orEmpty()) }
    var managerName by remember(initial) { mutableStateOf(initial?.managerName.orEmpty()) }
    var isPrimary by remember(initial) { mutableStateOf(initial?.isPrimary ?: false) }

    var stateExpanded by remember { mutableStateOf(false) }
    var managerExpanded by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val activeEmployees = remember(employees) { employees.filter { it.active } }
    val selectedState = IndianStates.findByCode(stateCode) ?: IndianStates.all.first()

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(if (isEdit) "Edit Branch" else "Add New Branch")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        localError = null
                    },
                    label = { Text("Branch Name *") },
                    placeholder = { Text("e.g., Pune Showroom") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("branch_name_input")
                )

                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.uppercase().take(20)
                        localError = null
                    },
                    label = { Text("Branch Code *") },
                    placeholder = { Text("e.g., PNQ-01") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("branch_code_input")
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Street Address") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("branch_address_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("City") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("branch_city_input")
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.take(15) },
                        label = { Text("Phone") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("branch_phone_input")
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = stateExpanded,
                    onExpandedChange = { stateExpanded = !stateExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedState.code} - ${selectedState.name}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("State") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .testTag("branch_state_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = stateExpanded,
                        onDismissRequest = { stateExpanded = false }
                    ) {
                        IndianStates.all.forEach { state ->
                            DropdownMenuItem(
                                text = { Text("${state.code} - ${state.name}") },
                                onClick = {
                                    stateCode = state.code
                                    stateExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = managerExpanded,
                    onExpandedChange = { managerExpanded = !managerExpanded }
                ) {
                    OutlinedTextField(
                        value = managerName.ifBlank { "Unassigned" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Branch Manager") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = managerExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .testTag("branch_manager_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = managerExpanded,
                        onDismissRequest = { managerExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Unassigned") },
                            onClick = {
                                managerEmployeeId = ""
                                managerName = ""
                                managerExpanded = false
                            }
                        )
                        activeEmployees.forEach { emp ->
                            DropdownMenuItem(
                                text = { Text("${emp.fullName} (${emp.parsedRole.label})") },
                                onClick = {
                                    managerEmployeeId = emp.id
                                    managerName = emp.fullName
                                    managerExpanded = false
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Primary Headquarters", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Default branch for legacy & unassigned transactions",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isPrimary,
                        onCheckedChange = { isPrimary = it },
                        modifier = Modifier.testTag("branch_primary_switch")
                    )
                }

                if (localError != null) {
                    Surface(
                        color = LocalVyaparColors.current.lossContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = localError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalVyaparColors.current.loss,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("branch_dialog_cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedCode = code.trim().uppercase()
                    when {
                        trimmedName.length < 2 -> localError = "Enter a branch name (at least 2 characters)."
                        trimmedCode.length < 2 -> localError = "Enter a short branch code (e.g., PNQ-01)."
                        else -> {
                            onSave(
                                (initial ?: BranchLocation()).copy(
                                    name = trimmedName,
                                    code = trimmedCode,
                                    address = address.trim().takeIf { it.isNotBlank() },
                                    city = city.trim().takeIf { it.isNotBlank() },
                                    stateCode = stateCode,
                                    phone = phone.trim().takeIf { it.isNotBlank() },
                                    managerEmployeeId = managerEmployeeId.takeIf { it.isNotBlank() },
                                    managerName = managerName.takeIf { it.isNotBlank() },
                                    isPrimary = isPrimary,
                                    active = true
                                )
                            )
                        }
                    }
                },
                enabled = !isSaving,
                modifier = Modifier.testTag("branch_dialog_save")
            ) {
                Text(if (isEdit) "Save Changes" else "Create Branch")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchStockTransferDialog(
    products: List<Product>,
    allBranches: List<BranchLocation>,
    initialSourceBranchId: String?,
    membership: BusinessMembership?,
    role: UserRole,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirmTransfer: (
        productId: String,
        sourceBranchId: String,
        sourceBranchName: String,
        targetBranchId: String,
        targetBranchName: String,
        quantityMillis: Long,
        notes: String?
    ) -> Unit
) {
    val activeProducts = remember(products) { products.filter { !it.archived } }
    val activeBranches = remember(allBranches) { allBranches.filter { it.active } }
    val accessibleSourceBranches = remember(activeBranches, membership, role) {
        activeBranches.filter { RolePermissionMatrix.canAccessBranch(membership, role, it.id) }
    }

    var selectedProductId by remember {
        mutableStateOf(activeProducts.firstOrNull()?.id.orEmpty())
    }
    var sourceBranchId by remember {
        mutableStateOf(
            initialSourceBranchId?.takeIf { id -> accessibleSourceBranches.any { it.id == id } }
                ?: accessibleSourceBranches.firstOrNull()?.id.orEmpty()
        )
    }
    var targetBranchId by remember {
        mutableStateOf(activeBranches.firstOrNull { it.id != sourceBranchId }?.id.orEmpty())
    }
    var quantityText by remember { mutableStateOf("1") }
    var notes by remember { mutableStateOf("") }

    var productExpanded by remember { mutableStateOf(false) }
    var sourceExpanded by remember { mutableStateOf(false) }
    var targetExpanded by remember { mutableStateOf(false) }

    val selectedProduct = activeProducts.firstOrNull { it.id == selectedProductId }
    val sourceBranch = accessibleSourceBranches.firstOrNull { it.id == sourceBranchId }
    val targetBranch = activeBranches.firstOrNull { it.id == targetBranchId }

    val qtyMillis = remember(quantityText) {
        runCatching {
            val cleaned = quantityText.trim()
            if (cleaned.isEmpty()) 0L
            else BigDecimal(cleaned)
                .multiply(BigDecimal(1000))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrDefault(0L)
    }

    val validation = remember(selectedProduct, sourceBranchId, targetBranchId, qtyMillis, membership, role) {
        if (selectedProduct == null) {
            StockTransferValidation.Invalid("Select a product to transfer.")
        } else {
            MultiBranchEngine.validateStockTransfer(
                product = selectedProduct,
                sourceBranchId = sourceBranchId,
                targetBranchId = targetBranchId,
                quantityMillis = qtyMillis,
                membership = membership,
                role = role
            )
        }
    }

    val availableAtSource = selectedProduct?.stockForBranch(sourceBranchId) ?: 0L
    val availableAtTarget = selectedProduct?.stockForBranch(targetBranchId) ?: 0L
    val estValuePaise = if (selectedProduct != null && qtyMillis > 0L) {
        BigDecimal(qtyMillis)
            .multiply(BigDecimal(selectedProduct.purchasePricePaise.coerceAtLeast(0L)))
            .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP)
            .toLong()
    } else {
        0L
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Outlined.SwapHoriz,
                contentDescription = "Inter-branch stock transfer",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Inter-Branch Stock Transfer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Transfers adjust branch inventory atomically and log TRANSFER_OUT / TRANSFER_IN movements without affecting sales or purchase revenue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = productExpanded,
                    onExpandedChange = { productExpanded = !productExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedProduct?.let { "${it.name} (${it.sku})" } ?: "Select Product",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Product *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .testTag("transfer_product_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = productExpanded,
                        onDismissRequest = { productExpanded = false }
                    ) {
                        activeProducts.forEach { prod ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(prod.name, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${prod.sku} • Source avail: ${formatQtyMillis(prod.stockForBranch(sourceBranchId))} ${prod.unit}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    selectedProductId = prod.id
                                    productExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = sourceExpanded,
                    onExpandedChange = { sourceExpanded = !sourceExpanded }
                ) {
                    OutlinedTextField(
                        value = sourceBranch?.name ?: "No accessible source branch",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("From Source Branch *") },
                        supportingText = {
                            if (selectedProduct != null && sourceBranch != null) {
                                Text("Available: ${formatQtyMillis(availableAtSource)} ${selectedProduct.unit}")
                            }
                        },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sourceExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .testTag("transfer_source_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = sourceExpanded,
                        onDismissRequest = { sourceExpanded = false }
                    ) {
                        accessibleSourceBranches.forEach { branch ->
                            DropdownMenuItem(
                                text = { Text("${branch.name} (${branch.code})") },
                                onClick = {
                                    sourceBranchId = branch.id
                                    if (targetBranchId == branch.id) {
                                        targetBranchId = activeBranches.firstOrNull { it.id != branch.id }?.id.orEmpty()
                                    }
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
                        value = targetBranch?.name ?: "Select Destination Branch",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("To Destination Branch *") },
                        supportingText = {
                            if (selectedProduct != null && targetBranch != null) {
                                Text("Current stock: ${formatQtyMillis(availableAtTarget)} ${selectedProduct.unit}")
                            }
                        },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = targetExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .testTag("transfer_target_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = targetExpanded,
                        onDismissRequest = { targetExpanded = false }
                    ) {
                        activeBranches.filter { it.id != sourceBranchId }.forEach { branch ->
                            DropdownMenuItem(
                                text = { Text("${branch.name} (${branch.code})") },
                                onClick = {
                                    targetBranchId = branch.id
                                    targetExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
                    label = { Text("Quantity (${selectedProduct?.unit ?: "PCS"}) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    supportingText = {
                        if (estValuePaise > 0L) {
                            Text(
                                "Internal transfer value at cost: ${FinancialCalculator.formatInrPaise(estValuePaise)}",
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall)
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transfer_qty_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    label = { Text("Transfer Notes / Vehicle Ref") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transfer_notes_input")
                )

                if (validation is StockTransferValidation.Invalid) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = LocalVyaparColors.current.lossContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "Validation error",
                                tint = LocalVyaparColors.current.loss,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = validation.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalVyaparColors.current.loss
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("transfer_dialog_cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val prod = selectedProduct ?: return@Button
                    val src = sourceBranch ?: return@Button
                    val dst = targetBranch ?: return@Button
                    onConfirmTransfer(
                        prod.id,
                        src.id,
                        src.name,
                        dst.id,
                        dst.name,
                        qtyMillis,
                        notes.trim().takeIf { it.isNotBlank() }
                    )
                },
                enabled = !isSaving && validation is StockTransferValidation.Valid,
                modifier = Modifier.testTag("transfer_dialog_confirm")
            ) {
                Text("Execute Transfer")
            }
        }
    )
}

internal fun formatQtyMillis(qtyMillis: Long): String =
    BigDecimal(qtyMillis)
        .divide(BigDecimal(1000), 2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
