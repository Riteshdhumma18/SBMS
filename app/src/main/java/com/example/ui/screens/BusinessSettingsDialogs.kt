package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.util.LogoImageHelper
import com.example.data.model.BusinessMembership
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.BusinessType
import com.example.data.model.IndianStates
import com.example.data.model.MembershipStatus
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.domain.tax.GstCalculator
import com.example.domain.validation.BusinessValidators
import com.example.ui.theme.LocalVyaparColors
import kotlinx.coroutines.launch

@Composable
fun AccountProfileDialog(
    initialProfile: UserProfile?,
    fallbackName: String,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (displayName: String, phone: String?, designation: String?) -> Unit
) {
    var displayName by remember(initialProfile) {
        mutableStateOf(initialProfile?.displayName?.ifBlank { fallbackName } ?: fallbackName)
    }
    var phone by remember(initialProfile) { mutableStateOf(initialProfile?.phone.orEmpty()) }
    var designation by remember(initialProfile) {
        mutableStateOf(initialProfile?.designation ?: "Business Owner")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account Profile") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Full Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.take(20) },
                    label = { Text("Mobile Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_phone_input")
                )
                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it.take(80) },
                    label = { Text("Designation") },
                    placeholder = { Text("Founder, Director, Accountant") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_designation_input")
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(displayName.trim(), phone.trim(), designation.trim()) },
                enabled = !isSaving && displayName.trim().isNotEmpty(),
                modifier = Modifier.testTag("save_profile_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditBusinessProfileDialog(
    initial: BusinessProfile,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (BusinessProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(initial) { mutableStateOf(initial.name) }
    var ownerName by remember(initial) { mutableStateOf(initial.ownerName) }
    var legalName by remember(initial) { mutableStateOf(initial.legalName.orEmpty()) }
    var businessType by remember(initial) { mutableStateOf(initial.parsedBusinessType) }
    var businessCategory by remember(initial) { mutableStateOf(initial.businessCategory) }
    var address by remember(initial) { mutableStateOf(initial.address) }
    var stateCode by remember(initial) { mutableStateOf(initial.stateCode) }
    var city by remember(initial) { mutableStateOf(initial.city) }
    var pinCode by remember(initial) { mutableStateOf(initial.pinCode) }
    var contactNumber by remember(initial) { mutableStateOf(initial.contactNumber) }
    var email by remember(initial) { mutableStateOf(initial.email) }
    var gstRegistered by remember(initial) { mutableStateOf(initial.gstRegistered) }
    var gstin by remember(initial) { mutableStateOf(initial.gstin.orEmpty()) }
    var pan by remember(initial) { mutableStateOf(initial.pan.orEmpty()) }
    var compositionScheme by remember(initial) { mutableStateOf(initial.compositionScheme) }
    var logoBase64 by remember(initial) { mutableStateOf(initial.logoBase64) }
    var typeExpanded by remember { mutableStateOf(false) }

    val logoBitmap = remember(logoBase64) { LogoImageHelper.decodeBase64ToImageBitmap(logoBase64) }
    val gstinCheck = remember(gstin, gstRegistered) {
        if (gstRegistered) GstCalculator.validateGstin(gstin) else null
    }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                LogoImageHelper.encodeUriToBase64(context, uri)?.let { logoBase64 = it }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Business Profile") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (logoBitmap != null) {
                            Image(
                                bitmap = logoBitmap,
                                contentDescription = "Business logo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Storefront,
                                contentDescription = "Default logo",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Change logo", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Update Logo")
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Trade / Business Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("business_name_input")
                )
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Owner Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = legalName,
                    onValueChange = { legalName = it },
                    label = { Text("Legal Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { typeExpanded = !typeExpanded }
                ) {
                    OutlinedTextField(
                        value = businessType.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Business Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        BusinessType.entries.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.label) },
                                onClick = {
                                    businessType = type
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = businessCategory,
                    onValueChange = { businessCategory = it },
                    label = { Text("Category *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address *") },
                    modifier = Modifier.fillMaxWidth()
                )
                StateSelectorDropdown(
                    label = "State",
                    selectedCode = stateCode,
                    onSelectCode = { stateCode = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("City *") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pinCode,
                        onValueChange = { pinCode = it.filter { ch -> ch.isDigit() }.take(6) },
                        label = { Text("PIN *") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                OutlinedTextField(
                    value = contactNumber,
                    onValueChange = { contactNumber = it.take(20) },
                    label = { Text("Contact Number *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Business Email *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GST Registered", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = gstRegistered, onCheckedChange = { gstRegistered = it })
                }

                if (gstRegistered) {
                    OutlinedTextField(
                        value = gstin,
                        onValueChange = { updated ->
                            val clean = updated.uppercase().take(15)
                            gstin = clean
                            val check = GstCalculator.validateGstin(clean)
                            if (check.isValid && check.stateCode != null) stateCode = check.stateCode
                            BusinessValidators.extractPanFromGstin(clean)?.let { if (pan.isBlank()) pan = it }
                        },
                        label = { Text("GSTIN (15 chars) *") },
                        isError = gstinCheck != null && !gstinCheck.isValid,
                        supportingText = {
                            if (gstinCheck != null && !gstinCheck.isValid) {
                                Text(gstinCheck.errorMessage.orEmpty())
                            } else if (gstinCheck?.state != null) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = LocalVyaparColors.current.profit, modifier = Modifier.size(14.dp))
                                    Text(gstinCheck.state.name)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("business_gstin_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Composition Scheme", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = compositionScheme, onCheckedChange = { compositionScheme = it })
                    }
                }
                OutlinedTextField(
                    value = pan,
                    onValueChange = { pan = it.uppercase().take(10) },
                    label = { Text("PAN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val stateObj = IndianStates.findByCode(stateCode)
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            ownerName = ownerName.trim(),
                            legalName = legalName.trim().takeIf { it.isNotEmpty() },
                            businessType = businessType.name,
                            businessCategory = businessCategory.trim(),
                            address = address.trim(),
                            stateCode = stateCode,
                            stateName = stateObj?.name ?: "Maharashtra",
                            city = city.trim(),
                            pinCode = pinCode.trim(),
                            contactNumber = contactNumber.trim(),
                            email = email.trim(),
                            gstRegistered = gstRegistered,
                            gstin = if (gstRegistered) gstin.trim().uppercase().takeIf { it.isNotEmpty() } else null,
                            pan = pan.trim().uppercase().takeIf { it.isNotEmpty() },
                            compositionScheme = if (gstRegistered) compositionScheme else false,
                            logoBase64 = logoBase64
                        )
                    )
                },
                enabled = !isSaving && name.trim().length >= 2,
                modifier = Modifier.testTag("save_business_button")
            ) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusinessSettingsEditorDialog(
    initial: BusinessSettings,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (BusinessSettings) -> Unit
) {
    var startMonth by remember(initial) { mutableLongStateOf(initial.financialYearStartMonth) }
    var fyLabel by remember(initial) { mutableStateOf(initial.financialYearLabel) }
    var invoicePrefix by remember(initial) { mutableStateOf(initial.invoicePrefix) }
    var gstRegistered by remember(initial) { mutableStateOf(initial.gstRegistered) }
    var compositionScheme by remember(initial) { mutableStateOf(initial.compositionScheme) }

    val monthChoices = listOf(4L to "April (Indian FY)", 1L to "January (Calendar)", 7L to "July", 10L to "October")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Financial Year & Billing Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Financial Year Start Month", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    monthChoices.forEach { (month, label) ->
                        FilterChip(
                            selected = startMonth == month,
                            onClick = { startMonth = month },
                            label = { Text(label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = fyLabel,
                    onValueChange = { fyLabel = it.take(24) },
                    label = { Text("Financial Year Label *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = invoicePrefix,
                    onValueChange = { invoicePrefix = it.uppercase().take(12) },
                    label = { Text("Invoice Prefix *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("settings_prefix_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GST Registered", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = gstRegistered, onCheckedChange = { gstRegistered = it })
                }
                if (gstRegistered) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Composition Scheme", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = compositionScheme, onCheckedChange = { compositionScheme = it })
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            financialYearStartMonth = startMonth,
                            financialYearLabel = fyLabel.trim().ifBlank { "FY 2026-27" },
                            invoicePrefix = invoicePrefix.trim().uppercase().ifBlank { "INV" },
                            gstRegistered = gstRegistered,
                            compositionScheme = if (gstRegistered) compositionScheme else false
                        )
                    )
                },
                enabled = !isSaving && invoicePrefix.trim().isNotEmpty(),
                modifier = Modifier.testTag("save_fy_settings_button")
            ) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Save Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberRoleDialog(
    initial: BusinessMembership?,
    callerIsOwner: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (uid: String, displayName: String, email: String, role: UserRole, status: MembershipStatus) -> Unit
) {
    var userId by remember(initial) { mutableStateOf(initial?.userId.orEmpty()) }
    var displayName by remember(initial) { mutableStateOf(initial?.displayName.orEmpty()) }
    var email by remember(initial) { mutableStateOf(initial?.email.orEmpty()) }
    var selectedRole by remember(initial) {
        mutableStateOf(initial?.parsedRole ?: UserRole.SALESPERSON)
    }
    var selectedStatus by remember(initial) {
        mutableStateOf(initial?.parsedStatus ?: MembershipStatus.ACTIVE)
    }
    var roleExpanded by remember { mutableStateOf(false) }

    val availableRoles = remember(callerIsOwner) {
        if (callerIsOwner) UserRole.entries else UserRole.entries.filter { it != UserRole.OWNER }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Team Member" else "Edit Member Role") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it.trim() },
                    enabled = initial == null,
                    label = { Text("Member Firebase UID *") },
                    supportingText = {
                        Text("Ask your teammate for their Account UID from Business Settings.")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("member_uid_input")
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Full Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("member_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = roleExpanded,
                    onExpandedChange = { roleExpanded = !roleExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedRole.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("RBAC Role") },
                        supportingText = { Text(selectedRole.summary) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = roleExpanded,
                        onDismissRequest = { roleExpanded = false }
                    ) {
                        availableRoles.forEach { role ->
                            DropdownMenuItem(
                                text = { Text("${role.label} — ${role.summary}") },
                                onClick = {
                                    selectedRole = role
                                    roleExpanded = false
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MembershipStatus.entries.forEach { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = { selectedStatus = status },
                            label = { Text(status.label) }
                        )
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(userId.trim(), displayName.trim(), email.trim(), selectedRole, selectedStatus) },
                enabled = !isSaving && userId.isNotBlank() && displayName.isNotBlank(),
                modifier = Modifier.testTag("save_member_button")
            ) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Save Member")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )
}
