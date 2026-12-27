package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.example.data.model.Employee
import com.example.data.model.EmployeeAccountStatus
import com.example.data.model.EmployeeRole
import com.example.domain.auth.PermissionModule
import com.example.ui.theme.LocalVyaparColors
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeEditorDialog(
    initial: Employee?,
    defaultInviteMode: Boolean,
    branches: List<BranchLocation>,
    isDemoMode: Boolean,
    onDismiss: () -> Unit,
    onSave: (Employee, Boolean) -> Unit
) {
    val isEditing = initial != null
    var fullName by remember { mutableStateOf(initial?.fullName.orEmpty()) }
    var email by remember { mutableStateOf(initial?.email.orEmpty()) }
    var phone by remember { mutableStateOf(initial?.phone.orEmpty()) }
    var linkedUid by remember { mutableStateOf(initial?.linkedUserId.orEmpty()) }
    var salaryInput by remember {
        mutableStateOf(
            if ((initial?.monthlySalaryPaise ?: 0L) > 0L) {
                BigDecimal(initial!!.monthlySalaryPaise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
            } else ""
        )
    }
    var selectedRole by remember { mutableStateOf(initial?.parsedRole ?: EmployeeRole.CASHIER) }
    var roleExpanded by remember { mutableStateOf(false) }

    // Default strictly OFF: branch employees never automatically receive all-branch financial access.
    var allBranchesAccess by remember { mutableStateOf(initial?.allBranchesAccess ?: false) }
    val selectedBranches = remember {
        mutableStateListOf<String>().apply {
            val existing = initial?.effectiveBranchIds.orEmpty()
            if (existing.isNotEmpty()) addAll(existing)
            else if (branches.isNotEmpty()) add(branches.first().id)
        }
    }

    var customPermissionsEnabled by remember { mutableStateOf(initial?.permissionOverridesEnabled ?: true) }
    val selectedModules = remember {
        mutableStateListOf<String>().apply {
            val existing = initial?.grantedPermissions.orEmpty().filter { PermissionModule.fromRaw(it) != null }
            if (existing.isNotEmpty()) addAll(existing)
            else addAll(PermissionModule.defaultModulesFor(selectedRole.mappedUserRole).map { it.name })
        }
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isEditing -> "Edit Employee & Access"
                    defaultInviteMode -> "Invite Employee"
                    else -> "Create Employee Account"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emp_dialog_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Work Email") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Mobile") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = salaryInput,
                        onValueChange = { salaryInput = it },
                        label = { Text("Salary (₹/mo)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = roleExpanded,
                    onExpandedChange = { roleExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedRole.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Assigned Role") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = roleExpanded,
                        onDismissRequest = { roleExpanded = false }
                    ) {
                        EmployeeRole.entries.filter { it != EmployeeRole.OWNER }.forEach { role ->
                            DropdownMenuItem(
                                text = { Text(role.label) },
                                onClick = {
                                    selectedRole = role
                                    selectedModules.clear()
                                    selectedModules.addAll(
                                        PermissionModule.defaultModulesFor(role.mappedUserRole).map { it.name }
                                    )
                                    roleExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = linkedUid,
                    onValueChange = { linkedUid = it.trim() },
                    label = { Text("Linked Auth UID (optional)") },
                    supportingText = { Text("Links employee to live Google Sign-In RBAC rules") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text("Branch Access Control", style = MaterialTheme.typography.titleSmall)
                Surface(
                    color = LocalVyaparColors.current.warningContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("All Branches Financial Access", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text("Off by default — restrict staff to assigned branches only.", style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(
                            checked = allBranchesAccess,
                            onCheckedChange = { allBranchesAccess = it },
                            modifier = Modifier.testTag("emp_all_branches_switch")
                        )
                    }
                }

                if (!allBranchesAccess) {
                    branches.forEach { branch ->
                        val checked = branch.id in selectedBranches
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    if (on) {
                                        if (branch.id !in selectedBranches) selectedBranches.add(branch.id)
                                    } else {
                                        selectedBranches.remove(branch.id)
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${branch.name} (${branch.code})", style = MaterialTheme.typography.bodySmall)
                                branch.city?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Granular Permissions (8 Modules)", style = MaterialTheme.typography.titleSmall)
                    Switch(
                        checked = customPermissionsEnabled,
                        onCheckedChange = { customPermissionsEnabled = it }
                    )
                }

                if (customPermissionsEnabled) {
                    PermissionModule.entries.forEach { mod ->
                        val checked = mod.name in selectedModules
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    if (on) {
                                        if (mod.name !in selectedModules) selectedModules.add(mod.name)
                                    } else {
                                        selectedModules.remove(mod.name)
                                    }
                                },
                                modifier = Modifier.testTag("emp_perm_${mod.name.lowercase()}")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mod.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(mod.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (errorMsg != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (isDemoMode) {
                    Text("Demo Mode: exit demo to persist employees to Firestore.", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = fullName.trim()
                    if (cleanName.isEmpty()) {
                        errorMsg = "Employee name is required."
                        return@Button
                    }
                    if (!allBranchesAccess && selectedBranches.isEmpty()) {
                        errorMsg = "Assign at least one branch or explicitly enable All Branches Access."
                        return@Button
                    }
                    val salaryPaise = salaryInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                        runCatching {
                            BigDecimal(raw).multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).longValueExact()
                        }.getOrNull()
                    } ?: 0L
                    val primaryBranchId = if (allBranchesAccess) {
                        branches.firstOrNull { it.isPrimary }?.id ?: branches.firstOrNull()?.id
                    } else {
                        selectedBranches.firstOrNull()
                    }
                    val primaryBranchName = branches.firstOrNull { it.id == primaryBranchId }?.name
                    val resultEmp = (initial ?: Employee()).copy(
                        fullName = cleanName,
                        email = email.trim().takeIf { it.isNotEmpty() },
                        phone = phone.trim().takeIf { it.isNotEmpty() },
                        linkedUserId = linkedUid.trim().takeIf { it.isNotEmpty() },
                        monthlySalaryPaise = salaryPaise.coerceAtLeast(0L),
                        role = selectedRole.name,
                        active = initial?.active ?: true,
                        assignedBranchId = primaryBranchId,
                        assignedBranchName = primaryBranchName,
                        assignedBranchIds = if (allBranchesAccess) branches.map { it.id } else selectedBranches.toList(),
                        allBranchesAccess = allBranchesAccess,
                        grantedPermissions = selectedModules.toList(),
                        permissionOverridesEnabled = customPermissionsEnabled,
                        inviteStatus = when {
                            initial != null -> initial.inviteStatus
                            defaultInviteMode -> EmployeeAccountStatus.INVITED.name
                            else -> EmployeeAccountStatus.ACTIVE.name
                        }
                    )
                    onSave(resultEmp, defaultInviteMode && !isEditing)
                },
                enabled = !isDemoMode,
                modifier = Modifier.testTag("emp_dialog_save_btn")
            ) {
                Text(if (isEditing) "Save Access" else if (defaultInviteMode) "Send Invite" else "Create Account")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
