package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.core.preferences.AppPreferences
import com.example.core.preferences.ThemePreference
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.core.util.LogoImageHelper
import com.example.data.model.BusinessMembership
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.MembershipStatus
import com.example.data.model.UserRole
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.ui.auth.signOutWithCleanup
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusinessSettingsScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    preferences: AppPreferences,
    mutationState: MutationState,
    onStartOnboarding: () -> Unit,
    onSelectBusiness: (String) -> Unit,
    onUpdateBusiness: (BusinessProfile, () -> Unit) -> Unit,
    onUpdateBusinessSettings: (String, BusinessSettings, () -> Unit) -> Unit,
    onUpdateUserProfile: (String, String?, String?, () -> Unit) -> Unit,
    onAddOrUpdateMember: (String, String, String, String, UserRole, MembershipStatus, () -> Unit) -> Unit,
    onRemoveMember: (String, String, () -> Unit) -> Unit,
    onClearMutationState: () -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currentUser = Firebase.auth.currentUser

    var editingBusiness by remember { mutableStateOf<BusinessProfile?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showFySettingsDialog by remember { mutableStateOf(false) }
    var showMemberDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<BusinessMembership?>(null) }

    val successData = (dashboardState as? UiState.Success)?.data
    val activeBusiness = successData?.activeBusiness
    val activeRole = successData?.activeRole ?: UserRole.OWNER
    val canEditBusiness = RolePermissionMatrix.hasPermission(activeRole, ErpPermission.EDIT_BUSINESS_SETTINGS)
    val canManageMembers = RolePermissionMatrix.hasPermission(activeRole, ErpPermission.MANAGE_TEAM_MEMBERS)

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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Account, Workspaces & RBAC",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Manage your user profile, multi-business isolation, financial year settings, and role-based team access.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (mutationState is MutationState.Error) {
                item {
                    VyaparErrorState(
                        title = "Action failed",
                        message = mutationState.message
                    )
                }
            } else if (mutationState is MutationState.Success) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = LocalVyaparColors.current.profitContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = mutationState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalVyaparColors.current.profit,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            item {
                val userProfile = successData?.userProfile
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PersonOutline,
                                    contentDescription = "Account profile",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column {
                                Text(
                                    text = userProfile?.displayName ?: currentUser?.displayName ?: "Signed-in User",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = currentUser?.email ?: userProfile?.email.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                onClearMutationState()
                                showProfileDialog = true
                            },
                            modifier = Modifier.testTag("edit_account_profile_button")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit account profile")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    val roleTitle = userProfile?.designation?.takeIf { it.isNotBlank() } ?: "Owner / Operator"
                    val phoneLabel = userProfile?.phone?.takeIf { it.isNotBlank() } ?: "Not set"
                    Text(
                        text = "$roleTitle • Mobile: $phoneLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "UID: ${currentUser?.uid.orEmpty()}",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            signOutWithCleanup(
                                credentialManager = credentialManager,
                                scope = scope
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = "Sign out",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Sign Out")
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Business Workspaces",
                    actionLabel = "+ Onboarding Wizard",
                    onActionClick = onStartOnboarding
                )
            }

            when (dashboardState) {
                is UiState.Loading -> {
                    item { VyaparLoadingState(message = "Loading businesses...") }
                }
                is UiState.Error -> {
                    item { VyaparErrorState(message = dashboardState.message) }
                }
                is UiState.Empty -> {
                    item {
                        VyaparEmptyState(
                            icon = Icons.Outlined.AddBusiness,
                            title = dashboardState.title,
                            message = dashboardState.message
                        )
                    }
                }
                is UiState.Success -> {
                    val businesses = dashboardState.data.businesses
                    val activeId = activeBusiness?.id
                    if (businesses.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.AddBusiness,
                                title = "No production businesses yet",
                                message = "Launch the 4-step Business Onboarding wizard to create your isolated Cloud Firestore workspace.",
                                actionLabel = "Start Business Onboarding",
                                onAction = onStartOnboarding,
                                actionTestTag = "settings_create_business_button"
                            )
                        }
                    } else {
                        items(businesses.size) { index ->
                            val biz = businesses[index]
                            val isSelected = !preferences.demoModeEnabled && biz.id == activeId
                            val logoBitmap = remember(biz.logoBase64) {
                                LogoImageHelper.decodeBase64ToImageBitmap(biz.logoBase64)
                            }
                            VyaparCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("business_item_${biz.id}"),
                                onClick = { onSelectBusiness(biz.id) }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(MaterialTheme.shapes.small)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (logoBitmap != null) {
                                                Image(
                                                    bitmap = logoBitmap,
                                                    contentDescription = "${biz.name} logo",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Outlined.Storefront,
                                                    contentDescription = biz.name,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                        Column {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = biz.name,
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                                if (isSelected) {
                                                    StatusPill(
                                                        text = "ACTIVE",
                                                        containerColor = LocalVyaparColors.current.profitContainer,
                                                        contentColor = LocalVyaparColors.current.profit
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${biz.parsedBusinessType.label} • ${biz.city.ifBlank { biz.stateName }} (${biz.stateCode})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (biz.gstRegistered && !biz.gstin.isNullOrBlank()) {
                                                Text(
                                                    text = "GSTIN: ${biz.gstin}",
                                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                    if (!isSelected || canEditBusiness || biz.ownerId == currentUser?.uid) {
                                        IconButton(
                                            onClick = {
                                                onClearMutationState()
                                                editingBusiness = biz
                                            },
                                            modifier = Modifier.testTag("edit_business_${biz.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Edit ${biz.name}"
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (activeBusiness != null && !preferences.demoModeEnabled) {
                            item {
                                val settings = dashboardState.data.businessSettings
                                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Business Settings & FY", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                text = "${settings?.financialYearLabel ?: "FY 2026-27"} • Prefix: ${settings?.invoicePrefix ?: activeBusiness.invoicePrefix}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (canEditBusiness) {
                                            IconButton(
                                                onClick = {
                                                    onClearMutationState()
                                                    showFySettingsDialog = true
                                                },
                                                modifier = Modifier.testTag("edit_fy_settings_button")
                                            ) {
                                                Icon(Icons.Outlined.Edit, contentDescription = "Edit financial year settings")
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                val members = dashboardState.data.businessMembers
                                val grantedPerms = RolePermissionMatrix.permissionsFor(activeRole)
                                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Security,
                                                contentDescription = "RBAC permissions",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Column {
                                                Text("Team & Role-Based Access", style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    text = "Your Role: ${activeRole.label} (${grantedPerms.size} permissions)",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        if (canManageMembers) {
                                            IconButton(
                                                onClick = {
                                                    onClearMutationState()
                                                    editingMember = null
                                                    showMemberDialog = true
                                                },
                                                modifier = Modifier.testTag("add_member_button")
                                            ) {
                                                Icon(Icons.Outlined.GroupAdd, contentDescription = "Add team member")
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = activeRole.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    if (members.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        members.forEach { member ->
                                            Surface(
                                                shape = MaterialTheme.shapes.small,
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(member.displayName, style = MaterialTheme.typography.titleSmall)
                                                        Text(
                                                            text = "${member.parsedRole.label} • ${member.parsedStatus.label}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        if (member.email.isNotBlank()) {
                                                            Text(
                                                                text = member.email,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                    if (canManageMembers && member.userId != activeBusiness.ownerId) {
                                                        Row {
                                                            IconButton(
                                                                onClick = {
                                                                    onClearMutationState()
                                                                    editingMember = member
                                                                    showMemberDialog = true
                                                                }
                                                            ) {
                                                                Icon(Icons.Outlined.Edit, contentDescription = "Edit ${member.displayName}")
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    onRemoveMember(activeBusiness.id, member.userId) {}
                                                                }
                                                            ) {
                                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${member.displayName}")
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Environment & Appearance", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Isolated Demo Mode", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Explore sample Indian SME data without writing to Cloud Firestore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.demoModeEnabled,
                            onCheckedChange = onToggleDemoMode,
                            modifier = Modifier.testTag("settings_demo_mode_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemePreference.entries.forEach { theme ->
                            FilterChip(
                                selected = preferences.themePreference == theme,
                                onClick = { onSelectTheme(theme) },
                                label = { Text(theme.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                modifier = Modifier.testTag("theme_chip_${theme.name}")
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showProfileDialog) {
        AccountProfileDialog(
            initialProfile = successData?.userProfile,
            fallbackName = currentUser?.displayName ?: "Business Owner",
            isSaving = mutationState is MutationState.InProgress,
            errorMessage = (mutationState as? MutationState.Error)?.message,
            onDismiss = {
                if (mutationState !is MutationState.InProgress) {
                    onClearMutationState()
                    showProfileDialog = false
                }
            },
            onSave = { displayName, phone, designation ->
                onUpdateUserProfile(displayName, phone, designation) {
                    showProfileDialog = false
                }
            }
        )
    }

    editingBusiness?.let { target ->
        EditBusinessProfileDialog(
            initial = target,
            isSaving = mutationState is MutationState.InProgress,
            errorMessage = (mutationState as? MutationState.Error)?.message,
            onDismiss = {
                if (mutationState !is MutationState.InProgress) {
                    onClearMutationState()
                    editingBusiness = null
                }
            },
            onSave = { updated ->
                onUpdateBusiness(updated) {
                    editingBusiness = null
                }
            }
        )
    }

    if (showFySettingsDialog && activeBusiness != null) {
        val currentSettings = successData?.businessSettings ?: BusinessSettings(
            businessId = activeBusiness.id,
            ownerId = activeBusiness.ownerId,
            financialYearStartMonth = activeBusiness.financialYearStartMonth,
            invoicePrefix = activeBusiness.invoicePrefix,
            gstRegistered = activeBusiness.gstRegistered,
            compositionScheme = activeBusiness.compositionScheme
        )
        BusinessSettingsEditorDialog(
            initial = currentSettings,
            isSaving = mutationState is MutationState.InProgress,
            errorMessage = (mutationState as? MutationState.Error)?.message,
            onDismiss = {
                if (mutationState !is MutationState.InProgress) {
                    onClearMutationState()
                    showFySettingsDialog = false
                }
            },
            onSave = { updated ->
                onUpdateBusinessSettings(activeBusiness.id, updated) {
                    showFySettingsDialog = false
                }
            }
        )
    }

    if (showMemberDialog && activeBusiness != null) {
        MemberRoleDialog(
            initial = editingMember,
            callerIsOwner = activeRole == UserRole.OWNER,
            isSaving = mutationState is MutationState.InProgress,
            errorMessage = (mutationState as? MutationState.Error)?.message,
            onDismiss = {
                if (mutationState !is MutationState.InProgress) {
                    onClearMutationState()
                    showMemberDialog = false
                    editingMember = null
                }
            },
            onSave = { uid, name, email, role, status ->
                onAddOrUpdateMember(activeBusiness.id, uid, name, email, role, status) {
                    showMemberDialog = false
                    editingMember = null
                }
            }
        )
    }
}
