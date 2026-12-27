package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.ui.MutationState
import com.example.core.util.LogoImageHelper
import com.example.data.model.BusinessCategories
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.BusinessType
import com.example.data.model.IndianStates
import com.example.data.model.UserProfile
import com.example.domain.tax.GstCalculator
import com.example.domain.validation.BusinessValidators
import com.example.domain.validation.ValidationResult
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparErrorState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private data class FinancialYearOption(
    val startMonth: Long,
    val title: String,
    val label: String
)

private val FINANCIAL_YEAR_OPTIONS = listOf(
    FinancialYearOption(4L, "Apr – Mar (Indian Standard FY)", "FY 2026-27"),
    FinancialYearOption(1L, "Jan – Dec (Calendar Year)", "CY 2026"),
    FinancialYearOption(7L, "Jul – Jun (Agri / Co-op FY)", "FY 2026-27 (Jul)"),
    FinancialYearOption(10L, "Oct – Sep (Festive Cycle)", "FY 2026-27 (Oct)")
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BusinessOnboardingScreen(
    userProfile: UserProfile?,
    mutationState: MutationState,
    hasExistingBusinesses: Boolean,
    onSubmitOnboarding: (BusinessProfile, BusinessSettings) -> Unit,
    onTryDemoMode: () -> Unit,
    onNavigateBack: () -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firebaseUser = Firebase.auth.currentUser

    var currentStep by rememberSaveable { mutableIntStateOf(0) }
    var stepValidationError by remember { mutableStateOf<String?>(null) }

    // Step 1: Business Identity
    var businessName by rememberSaveable { mutableStateOf("") }
    var ownerName by rememberSaveable {
        mutableStateOf(
            userProfile?.displayName?.takeIf { it.isNotBlank() }
                ?: firebaseUser?.displayName.orEmpty()
        )
    }
    var legalName by rememberSaveable { mutableStateOf("") }
    var businessType by rememberSaveable { mutableStateOf(BusinessType.RETAIL) }
    var businessCategory by rememberSaveable { mutableStateOf(BusinessCategories.suggestions.first()) }
    var categoryExpanded by remember { mutableStateOf(false) }

    // Step 2: Location & Contact
    var address by rememberSaveable { mutableStateOf("") }
    var stateCode by rememberSaveable { mutableStateOf("27") }
    var city by rememberSaveable { mutableStateOf("") }
    var pinCode by rememberSaveable { mutableStateOf("") }
    var contactNumber by rememberSaveable { mutableStateOf(userProfile?.phone.orEmpty()) }
    var businessEmail by rememberSaveable {
        mutableStateOf(
            userProfile?.email?.takeIf { it.isNotBlank() }
                ?: firebaseUser?.email.orEmpty()
        )
    }

    // Step 3: Tax & Compliance
    var gstRegistered by rememberSaveable { mutableStateOf(true) }
    var gstin by rememberSaveable { mutableStateOf("") }
    var pan by rememberSaveable { mutableStateOf("") }
    var compositionScheme by rememberSaveable { mutableStateOf(false) }

    // Step 4: Branding & Financial Year
    var logoBase64 by rememberSaveable { mutableStateOf<String?>(null) }
    var isProcessingLogo by remember { mutableStateOf(false) }
    var fyStartMonth by rememberSaveable { mutableLongStateOf(4L) }
    var fyLabel by rememberSaveable { mutableStateOf("FY 2026-27") }
    var invoicePrefix by rememberSaveable { mutableStateOf("INV") }

    val isSaving = mutationState is MutationState.InProgress
    val logoBitmap = remember(logoBase64) { LogoImageHelper.decodeBase64ToImageBitmap(logoBase64) }
    val gstinCheck = remember(gstin, gstRegistered) {
        if (gstRegistered && gstin.isNotBlank()) GstCalculator.validateGstin(gstin) else null
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingLogo = true
                val encoded = LogoImageHelper.encodeUriToBase64(context, uri)
                if (encoded != null) {
                    logoBase64 = encoded
                    stepValidationError = null
                } else {
                    stepValidationError = "Could not process selected image. Try a smaller PNG or JPG."
                }
                isProcessingLogo = false
            }
        }
    }

    BackHandler(enabled = !isSaving) {
        onClearError()
        stepValidationError = null
        if (currentStep > 0) {
            currentStep--
        } else {
            onNavigateBack()
        }
    }

    fun validateCurrentStep(): Boolean {
        val result: ValidationResult = when (currentStep) {
            0 -> BusinessValidators.validateIdentityStep(
                businessName = businessName,
                ownerName = ownerName,
                businessCategory = businessCategory
            )
            1 -> BusinessValidators.validateLocationContactStep(
                address = address,
                stateCode = stateCode,
                city = city,
                pinCode = pinCode,
                contactNumber = contactNumber,
                email = businessEmail
            )
            2 -> BusinessValidators.validateTaxStep(
                gstRegistered = gstRegistered,
                gstin = gstin,
                pan = pan
            )
            else -> BusinessValidators.validateFinancialYearStep(
                financialYearStartMonth = fyStartMonth,
                invoicePrefix = invoicePrefix
            )
        }
        return when (result) {
            is ValidationResult.Valid -> {
                stepValidationError = null
                true
            }
            is ValidationResult.Invalid -> {
                stepValidationError = result.message
                false
            }
        }
    }

    val stepTitles = listOf(
        "Business Identity",
        "Location & Contact",
        "GST & PAN Compliance",
        "Logo & Financial Year"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (!isSaving) {
                                onClearError()
                                if (currentStep > 0) currentStep-- else onNavigateBack()
                            }
                        },
                        modifier = Modifier.testTag("onboarding_header_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    Column {
                        Text(
                            text = "Business Onboarding",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Step ${currentStep + 1} of 4 • ${stepTitles[currentStep]}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!hasExistingBusinesses) {
                    TextButton(
                        onClick = onTryDemoMode,
                        modifier = Modifier.testTag("onboarding_skip_demo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Science,
                            contentDescription = "Try Demo",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Try Demo")
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { (currentStep + 1) / 4f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("onboarding_progress_indicator")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    stepTitles.forEachIndexed { idx, label ->
                        Text(
                            text = "${idx + 1}. ${label.substringBefore(" ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (idx <= currentStep) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            if (stepValidationError != null) {
                VyaparErrorState(
                    title = "Check step details",
                    message = stepValidationError.orEmpty()
                )
            }
            if (mutationState is MutationState.Error) {
                VyaparErrorState(
                    title = "Could not create workspace",
                    message = mutationState.message
                )
            }

            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                when (currentStep) {
                    0 -> {
                        Text("1. Business Identity", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tell us about your enterprise so VyaparOS isolates its ledger and permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = businessName,
                            onValueChange = {
                                businessName = it
                                if (invoicePrefix == "INV" && it.trim().length >= 2) {
                                    val letters = it.uppercase().filter { ch -> ch in 'A'..'Z' }.take(3)
                                    if (letters.length >= 2) invoicePrefix = letters
                                }
                            },
                            label = { Text("Business / Trade Name *") },
                            placeholder = { Text("e.g. Sharma Electronics") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_business_name_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = ownerName,
                            onValueChange = { ownerName = it },
                            label = { Text("Owner / Proprietor Name *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_owner_name_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = legalName,
                            onValueChange = { legalName = it },
                            label = { Text("Registered Legal Name (Optional)") },
                            placeholder = { Text("e.g. Sharma Retail Pvt Ltd") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Text("Business Type *", style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BusinessType.entries.forEach { type ->
                                FilterChip(
                                    selected = businessType == type,
                                    onClick = { businessType = type },
                                    label = { Text(type.label) },
                                    modifier = Modifier.testTag("onboarding_type_${type.name}")
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        ExposedDropdownMenuBox(
                            expanded = categoryExpanded,
                            onExpandedChange = { categoryExpanded = !categoryExpanded }
                        ) {
                            OutlinedTextField(
                                value = businessCategory,
                                onValueChange = { businessCategory = it },
                                label = { Text("Business Category *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryEditable)
                                    .fillMaxWidth()
                                    .testTag("onboarding_category_input")
                            )
                            ExposedDropdownMenu(
                                expanded = categoryExpanded,
                                onDismissRequest = { categoryExpanded = false }
                            ) {
                                BusinessCategories.suggestions.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat) },
                                        onClick = {
                                            businessCategory = cat
                                            categoryExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        Text("2. Location & Contact Details", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Your state code determines CGST+SGST vs IGST automatically on all invoices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Street / Shop / Office Address *") },
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_address_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        StateSelectorDropdown(
                            label = "State / Union Territory *",
                            selectedCode = stateCode,
                            onSelectCode = { stateCode = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = city,
                                onValueChange = { city = it },
                                label = { Text("City *") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("onboarding_city_input")
                            )
                            OutlinedTextField(
                                value = pinCode,
                                onValueChange = { value ->
                                    pinCode = value.filter { it.isDigit() }.take(6)
                                },
                                label = { Text("PIN Code *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(0.8f)
                                    .testTag("onboarding_pincode_input")
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = contactNumber,
                            onValueChange = { contactNumber = it.take(20) },
                            label = { Text("Business Contact Number *") },
                            placeholder = { Text("+91 98XXXXXXXX") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_phone_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = businessEmail,
                            onValueChange = { businessEmail = it },
                            label = { Text("Business Email *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_email_input")
                        )
                    }

                    2 -> {
                        Text("3. GST & PAN Compliance", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Configure GST registration status, GSTIN validation, and Permanent Account Number.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("GST Registered Business", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (gstRegistered) "Tax invoices with CGST / SGST / IGST" else "Regular unregistered / Bill of Supply",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = gstRegistered,
                                onCheckedChange = {
                                    gstRegistered = it
                                    if (!it) compositionScheme = false
                                },
                                modifier = Modifier.testTag("onboarding_gst_switch")
                            )
                        }

                        if (gstRegistered) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedTextField(
                                value = gstin,
                                onValueChange = { updated ->
                                    val clean = updated.uppercase().filter { it.isLetterOrDigit() }.take(15)
                                    gstin = clean
                                    val check = GstCalculator.validateGstin(clean)
                                    if (check.isValid && check.stateCode != null) {
                                        stateCode = check.stateCode
                                    }
                                    BusinessValidators.extractPanFromGstin(clean)?.let { derivedPan ->
                                        if (pan.isBlank() || pan.length == 10) pan = derivedPan
                                    }
                                },
                                label = { Text("15-Character GSTIN *") },
                                placeholder = { Text("27AABCS1429B1ZS") },
                                isError = gstinCheck != null && !gstinCheck.isValid,
                                supportingText = {
                                    if (gstinCheck != null && !gstinCheck.isValid) {
                                        Text(gstinCheck.errorMessage.orEmpty())
                                    } else if (gstinCheck?.state != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = "Valid GSTIN",
                                                tint = LocalVyaparColors.current.profit,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text("Verified State: ${gstinCheck.state.name}")
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onboarding_gstin_input")
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("GST Composition Scheme", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Flat turnover tax rate without Input Tax Credit",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = compositionScheme,
                                    onCheckedChange = { compositionScheme = it }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = pan,
                            onValueChange = { pan = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(10) },
                            label = { Text("PAN (Where Applicable)") },
                            placeholder = { Text("AABCS1429B") },
                            supportingText = { Text("Auto-filled from GSTIN or enter 10-character PAN.") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_pan_input")
                        )
                    }

                    else -> {
                        Text("4. Business Logo & Financial Year", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Upload your store logo for invoices and set your accounting financial year.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Text("Business Logo (Optional)", style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (logoBitmap != null) {
                                        Image(
                                            bitmap = logoBitmap,
                                            contentDescription = "Selected business logo",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.Storefront,
                                            contentDescription = "Default logo placeholder",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !isProcessingLogo && !isSaving,
                                        modifier = Modifier.testTag("onboarding_logo_picker_button")
                                    ) {
                                        if (isProcessingLogo) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                                contentDescription = "Pick business logo",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(if (logoBitmap == null) "Select Logo" else "Change Logo")
                                    }
                                    if (logoBase64 != null) {
                                        TextButton(
                                            onClick = { logoBase64 = null }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Remove logo",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.size(4.dp))
                                            Text("Remove")
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Financial Year Preference *", style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FINANCIAL_YEAR_OPTIONS.forEach { option ->
                                val selected = fyStartMonth == option.startMonth
                                Surface(
                                    onClick = {
                                        fyStartMonth = option.startMonth
                                        fyLabel = option.label
                                    },
                                    shape = MaterialTheme.shapes.small,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("onboarding_fy_month_${option.startMonth}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = option.title,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        StatusPill(
                                            text = option.label,
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = invoicePrefix,
                            onValueChange = { invoicePrefix = it.uppercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' }.take(12) },
                            label = { Text("Invoice Number Prefix *") },
                            placeholder = { Text("INV") },
                            supportingText = {
                                Text("Sample invoice: ${invoicePrefix.ifBlank { "INV" }}-0001")
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_prefix_input")
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val stateObj = IndianStates.findByCode(stateCode)
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Ready to Provision", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${businessName.trim()} (${businessType.label} • $businessCategory)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "$city, ${stateObj?.name ?: "Maharashtra"} - $pinCode",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (gstRegistered) "GSTIN: $gstin" else "Unregistered • FY: $fyLabel",
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onClearError()
                        stepValidationError = null
                        if (currentStep > 0) currentStep-- else onNavigateBack()
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("onboarding_back_button")
                ) {
                    Text(if (currentStep == 0) "Cancel" else "Previous")
                }

                if (currentStep < 3) {
                    Button(
                        onClick = {
                            onClearError()
                            if (validateCurrentStep()) {
                                currentStep++
                            }
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("onboarding_next_button")
                    ) {
                        Text("Continue")
                        Spacer(modifier = Modifier.size(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "Continue",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            onClearError()
                            if (validateCurrentStep()) {
                                val stateObj = IndianStates.findByCode(stateCode)
                                val normalizedPrefix = invoicePrefix.trim().uppercase().ifBlank { "INV" }
                                val profile = BusinessProfile(
                                    ownerName = ownerName.trim(),
                                    name = businessName.trim(),
                                    legalName = legalName.trim().takeIf { it.isNotEmpty() },
                                    businessType = businessType.name,
                                    businessCategory = businessCategory.trim(),
                                    address = address.trim(),
                                    stateCode = stateCode,
                                    stateName = stateObj?.name ?: "Maharashtra",
                                    city = city.trim(),
                                    pinCode = pinCode.trim(),
                                    contactNumber = contactNumber.trim(),
                                    email = businessEmail.trim(),
                                    gstRegistered = gstRegistered,
                                    gstin = if (gstRegistered) gstin.trim().uppercase() else null,
                                    pan = pan.trim().uppercase().takeIf { it.isNotEmpty() },
                                    logoBase64 = logoBase64,
                                    invoicePrefix = normalizedPrefix,
                                    financialYearStartMonth = fyStartMonth,
                                    currencyCode = "INR",
                                    compositionScheme = if (gstRegistered) compositionScheme else false
                                )
                                val settings = BusinessSettings(
                                    financialYearStartMonth = fyStartMonth,
                                    financialYearLabel = fyLabel,
                                    invoicePrefix = normalizedPrefix,
                                    currencyCode = "INR",
                                    gstRegistered = gstRegistered,
                                    compositionScheme = if (gstRegistered) compositionScheme else false
                                )
                                onSubmitOnboarding(profile, settings)
                            }
                        },
                        enabled = !isSaving && !isProcessingLogo,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("onboarding_submit_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Create Business")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
