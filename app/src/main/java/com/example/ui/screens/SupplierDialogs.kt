package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.IndianStates
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.domain.tax.GstCalculator
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun rupeesToPaiseSafe(raw: String): Long {
    val clean = raw.trim().replace(",", "")
    if (clean.isEmpty()) return 0L
    val parsed = clean.toBigDecimalOrNull() ?: return 0L
    return parsed.coerceAtLeast(BigDecimal.ZERO)
        .movePointRight(2)
        .setScale(0, RoundingMode.HALF_UP)
        .toLong()
}

private fun paiseToRupeesInput(paise: Long): String {
    if (paise == 0L) return ""
    return BigDecimal(paise).movePointLeft(2).stripTrailingZeros().toPlainString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierEditorDialog(
    existingParty: Party? = null,
    defaultType: PartyType = PartyType.SUPPLIER,
    defaultStateCode: String = "27",
    onDismiss: () -> Unit,
    onSubmit: (Party) -> Unit
) {
    val isEditing = existingParty != null
    var name by remember(existingParty?.id) { mutableStateOf(existingParty?.name.orEmpty()) }
    var partyType by remember(existingParty?.id) {
        mutableStateOf(existingParty?.parsedPartyType ?: defaultType)
    }
    var contactPerson by remember(existingParty?.id) {
        mutableStateOf(existingParty?.contactPerson.orEmpty())
    }
    var phone by remember(existingParty?.id) { mutableStateOf(existingParty?.phone.orEmpty()) }
    var email by remember(existingParty?.id) { mutableStateOf(existingParty?.email.orEmpty()) }
    var address by remember(existingParty?.id) {
        mutableStateOf(existingParty?.billingAddress.orEmpty())
    }
    var gstin by remember(existingParty?.id) { mutableStateOf(existingParty?.gstin.orEmpty()) }
    var stateCode by remember(existingParty?.id) {
        mutableStateOf(existingParty?.stateCode ?: defaultStateCode)
    }
    var paymentTerms by remember(existingParty?.id) {
        mutableStateOf(existingParty?.paymentTerms ?: "Net 30 Days")
    }
    var openingBalanceInput by remember(existingParty?.id) {
        mutableStateOf(paiseToRupeesInput(existingParty?.openingBalancePaise ?: 0L))
    }
    var creditLimitInput by remember(existingParty?.id) {
        mutableStateOf(paiseToRupeesInput(existingParty?.creditLimitPaise ?: 0L))
    }
    var customerCategory by remember(existingParty?.id) {
        mutableStateOf(existingParty?.customerCategory.orEmpty().ifBlank { "Retail" })
    }
    var customerGroup by remember(existingParty?.id) {
        mutableStateOf(existingParty?.customerGroup.orEmpty().ifBlank { "General" })
    }
    var notes by remember(existingParty?.id) {
        mutableStateOf(existingParty?.notes.orEmpty())
    }
    var registrationDateMillis by remember(existingParty?.id) {
        mutableLongStateOf(
            existingParty?.effectiveRegistrationDateMillis?.takeIf { it > 0L }
                ?: System.currentTimeMillis()
        )
    }
    var showRegDatePicker by remember { mutableStateOf(false) }
    var categoryDropdownExpanded by remember { mutableStateOf(false) }
    var groupDropdownExpanded by remember { mutableStateOf(false) }
    var stateDropdownExpanded by remember { mutableStateOf(false) }
    var termsDropdownExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val showCustomerFields = partyType == PartyType.CUSTOMER || partyType == PartyType.BOTH
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
    val selectedState = IndianStates.findByCode(stateCode) ?: IndianStates.all.first()
    val gstinCheck = remember(gstin) { GstCalculator.validateGstin(gstin) }

    if (showRegDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = registrationDateMillis)
        DatePickerDialog(
            onDismissRequest = { showRegDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { registrationDateMillis = it }
                        showRegDatePicker = false
                    }
                ) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showRegDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    isEditing -> "Edit Party"
                    partyType == PartyType.SUPPLIER -> "Add Supplier"
                    partyType == PartyType.BOTH -> "Add Customer & Supplier"
                    else -> "Add Customer"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PartyType.entries.forEach { option ->
                        FilterChip(
                            selected = partyType == option,
                            onClick = { partyType = option },
                            label = {
                                Text(
                                    text = when (option) {
                                        PartyType.CUSTOMER -> "Customer"
                                        PartyType.SUPPLIER -> "Supplier"
                                        PartyType.BOTH -> "Both"
                                    }
                                )
                            },
                            modifier = Modifier.testTag("party_type_${option.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text("Business / Party Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_name_input")
                )

                OutlinedTextField(
                    value = contactPerson,
                    onValueChange = { contactPerson = it },
                    label = { Text("Contact Person") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_contact_person_input")
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Mobile Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_phone_input")
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email Address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_email_input")
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_address_input")
                )

                OutlinedTextField(
                    value = gstin,
                    onValueChange = {
                        gstin = it.uppercase().take(15)
                        val auto = GstCalculator.validateGstin(gstin)
                        if (auto.isValid && auto.stateCode != null) {
                            stateCode = auto.stateCode
                        }
                        errorMessage = null
                    },
                    label = { Text("GSTIN (15 chars, optional)") },
                    singleLine = true,
                    isError = gstin.isNotBlank() && !gstinCheck.isValid,
                    supportingText = {
                        when {
                            gstin.isNotBlank() && !gstinCheck.isValid -> {
                                Text(gstinCheck.errorMessage ?: "Invalid GSTIN format")
                            }
                            gstin.isNotBlank() && gstinCheck.checksumWarning != null -> {
                                Text(gstinCheck.checksumWarning)
                            }
                            gstin.isNotBlank() && gstinCheck.state != null -> {
                                Text("Valid GSTIN • ${gstinCheck.state.name} (${gstinCheck.stateCode})")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_gstin_input")
                )

                ExposedDropdownMenuBox(
                    expanded = stateDropdownExpanded,
                    onExpandedChange = { stateDropdownExpanded = !stateDropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedState.name} (${selectedState.code})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("State / UT *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateDropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("supplier_state_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = stateDropdownExpanded,
                        onDismissRequest = { stateDropdownExpanded = false }
                    ) {
                        IndianStates.all.forEach { state ->
                            DropdownMenuItem(
                                text = { Text("${state.name} (${state.code})") },
                                onClick = {
                                    stateCode = state.code
                                    stateDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = termsDropdownExpanded,
                    onExpandedChange = { termsDropdownExpanded = !termsDropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = paymentTerms,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Payment Terms") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = termsDropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("supplier_terms_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = termsDropdownExpanded,
                        onDismissRequest = { termsDropdownExpanded = false }
                    ) {
                        Party.PAYMENT_TERMS_OPTIONS.forEach { term ->
                            DropdownMenuItem(
                                text = { Text(term) },
                                onClick = {
                                    paymentTerms = term
                                    termsDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = openingBalanceInput,
                        onValueChange = { openingBalanceInput = it },
                        label = { Text("Opening Bal (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("supplier_opening_balance_input")
                    )
                    OutlinedTextField(
                        value = creditLimitInput,
                        onValueChange = { creditLimitInput = it },
                        label = { Text("Credit Limit (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("supplier_credit_limit_input")
                    )
                }

                if (showCustomerFields) {
                    ExposedDropdownMenuBox(
                        expanded = categoryDropdownExpanded,
                        onExpandedChange = { categoryDropdownExpanded = !categoryDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = customerCategory,
                            onValueChange = { customerCategory = it.take(64) },
                            label = { Text("Customer Category") },
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryDropdownExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                                .fillMaxWidth()
                                .testTag("customer_category_input")
                        )
                        ExposedDropdownMenu(
                            expanded = categoryDropdownExpanded,
                            onDismissRequest = { categoryDropdownExpanded = false }
                        ) {
                            Party.CUSTOMER_CATEGORIES.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        customerCategory = cat
                                        categoryDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = groupDropdownExpanded,
                        onExpandedChange = { groupDropdownExpanded = !groupDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = customerGroup,
                            onValueChange = { customerGroup = it.take(64) },
                            label = { Text("Customer Group") },
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = groupDropdownExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                                .fillMaxWidth()
                                .testTag("customer_group_input")
                        )
                        ExposedDropdownMenu(
                            expanded = groupDropdownExpanded,
                            onDismissRequest = { groupDropdownExpanded = false }
                        ) {
                            Party.CUSTOMER_GROUPS.forEach { grp ->
                                DropdownMenuItem(
                                    text = { Text(grp) },
                                    onClick = {
                                        customerGroup = grp
                                        groupDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showRegDatePicker = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_reg_date_btn")
                    ) {
                        Text("Registration Date: ${dateFmt.format(Date(registrationDateMillis))}")
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it.take(1000) },
                        label = { Text("Customer Notes Summary") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_notes_input")
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) {
                        errorMessage = "Enter a valid name."
                        return@TextButton
                    }
                    if (gstin.isNotBlank() && !gstinCheck.isValid) {
                        errorMessage = gstinCheck.errorMessage ?: "Invalid GSTIN format."
                        return@TextButton
                    }
                    val openingPaise = rupeesToPaiseSafe(openingBalanceInput)
                    val deltaOpening = if (existingParty != null) {
                        openingPaise - existingParty.openingBalancePaise
                    } else 0L
                    val nextCurrentBalance = if (existingParty != null) {
                        (existingParty.currentBalancePaise + deltaOpening).coerceAtLeast(0L)
                    } else {
                        openingPaise
                    }
                    val st = IndianStates.findByCode(stateCode) ?: IndianStates.all.first()
                    onSubmit(
                        (existingParty ?: Party()).copy(
                            name = trimmedName,
                            partyType = partyType.name,
                            contactPerson = contactPerson.trim().takeIf { it.isNotEmpty() },
                            phone = phone.trim().takeIf { it.isNotEmpty() },
                            email = email.trim().takeIf { it.isNotEmpty() },
                            billingAddress = address.trim().takeIf { it.isNotEmpty() },
                            gstin = gstin.trim().uppercase().takeIf { it.isNotEmpty() },
                            stateCode = st.code,
                            stateName = st.name,
                            paymentTerms = paymentTerms.trim().takeIf { it.isNotEmpty() },
                            customerCategory = if (showCustomerFields) {
                                customerCategory.trim().takeIf { it.isNotEmpty() }
                            } else existingParty?.customerCategory,
                            customerGroup = if (showCustomerFields) {
                                customerGroup.trim().takeIf { it.isNotEmpty() }
                            } else existingParty?.customerGroup,
                            notes = if (showCustomerFields) {
                                notes.trim().takeIf { it.isNotEmpty() }
                            } else existingParty?.notes,
                            registrationDateMillis = if (showCustomerFields) {
                                registrationDateMillis
                            } else existingParty?.registrationDateMillis,
                            openingBalancePaise = openingPaise,
                            currentBalancePaise = nextCurrentBalance,
                            creditLimitPaise = rupeesToPaiseSafe(creditLimitInput)
                        )
                    )
                },
                modifier = Modifier.testTag("supplier_save_btn")
            ) {
                Text(if (isEditing) "Save Changes" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ArchivePartyConfirmDialog(
    party: Party,
    onDismiss: () -> Unit,
    onConfirm: (Boolean) -> Unit
) {
    val targetArchived = !party.archived
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (targetArchived) "Archive Party?" else "Restore Party?") },
        text = {
            Text(
                if (targetArchived) {
                    "${party.name} will be hidden from active pickers while keeping all past invoices, payments, and ITC records intact."
                } else {
                    "${party.name} will reappear in active customer/supplier pickers."
                }
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(targetArchived) },
                modifier = Modifier.testTag("archive_party_confirm_btn")
            ) {
                Text(if (targetArchived) "Archive" else "Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
