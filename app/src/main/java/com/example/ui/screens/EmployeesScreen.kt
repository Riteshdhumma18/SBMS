package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.BranchLocation
import com.example.data.model.Employee
import com.example.data.model.EmployeeAccountStatus
import com.example.data.model.EmployeeActivityCategory
import com.example.data.model.EmployeeActivityLog
import com.example.data.model.UserRole
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.PermissionModule
import com.example.domain.auth.RolePermissionMatrix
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

private val EMPLOYEE_TABS = listOf("Team", "Permissions", "Activity Log")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmployeesScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    mutationState: MutationState = MutationState.Idle,
    onSaveOrInviteEmployee: (Employee, Boolean, () -> Unit) -> Unit = { _, _, _ -> },
    onSetEmployeeEnabled: (Employee, Boolean, String, () -> Unit) -> Unit = { _, _, _, _ -> },
    onExitDemoMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableStateOf("ALL") }
    var activityCategoryFilter by rememberSaveable { mutableStateOf("ALL") }
    var activityTargetEmployeeId by remember { mutableStateOf<String?>(null) }

    var showEditorDialog by remember { mutableStateOf(false) }
    var editorInviteMode by remember { mutableStateOf(false) }
    var editingEmployee by remember { mutableStateOf<Employee?>(null) }
    var disablingEmployee by remember { mutableStateOf<Employee?>(null) }

    val data = (dashboardState as? UiState.Success)?.data
    val canManageTeam = data != null && RolePermissionMatrix.hasEffectivePermission(
        data.activeMembership,
        data.activeRole,
        ErpPermission.MANAGE_TEAM_MEMBERS
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (selectedTab == 0 && data != null && canManageTeam) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingEmployee = null
                        editorInviteMode = true
                        showEditorDialog = true
                    },
                    icon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                    text = { Text("Invite / Add") },
                    modifier = Modifier.testTag("emp_add_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (dashboardState) {
                is UiState.Loading -> VyaparLoadingState("Loading team & permissions...")
                is UiState.Error -> Box(Modifier.padding(16.dp)) { VyaparErrorState(message = dashboardState.message) }
                is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                    VyaparEmptyState(
                        icon = Icons.Outlined.Shield,
                        title = dashboardState.title,
                        message = dashboardState.message
                    )
                }
                is UiState.Success -> {
                    val ws = dashboardState.data
                    val employees = ws.snapshot.employees
                    val branches = ws.snapshot.branches.ifEmpty { listOf(BranchLocation.defaultMainBranch(ws.activeBusiness?.id.orEmpty())) }
                    val logs = ws.snapshot.activityLogs

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 920.dp)
                    ) {
                        PrimaryTabRow(
                            selectedTabIndex = selectedTab,
                            modifier = Modifier.testTag("employees_tab_row")
                        ) {
                            EMPLOYEE_TABS.forEachIndexed { idx, title ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("emp_tab_${title.lowercase(Locale.US).replace(' ', '_')}")
                                )
                            }
                        }

                        when (selectedTab) {
                            0 -> TeamAccountsTab(
                                isDemoMode = ws.isDemoMode,
                                canManageTeam = canManageTeam,
                                employees = employees,
                                branches = branches,
                                mutationState = mutationState,
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                statusFilter = statusFilter,
                                onStatusFilterChange = { statusFilter = it },
                                onExitDemoMode = onExitDemoMode,
                                onInviteClick = {
                                    editingEmployee = null
                                    editorInviteMode = true
                                    showEditorDialog = true
                                },
                                onCreateAccountClick = {
                                    editingEmployee = null
                                    editorInviteMode = false
                                    showEditorDialog = true
                                },
                                onEditEmployee = { emp ->
                                    editingEmployee = emp
                                    editorInviteMode = false
                                    showEditorDialog = true
                                },
                                onToggleEnabled = { emp ->
                                    if (emp.active) {
                                        disablingEmployee = emp
                                    } else {
                                        onSetEmployeeEnabled(emp, true, "Re-enabled by owner") {}
                                    }
                                },
                                onViewActivity = { emp ->
                                    activityTargetEmployeeId = emp.id
                                    activityCategoryFilter = "ALL"
                                    selectedTab = 2
                                }
                            )
                            1 -> PermissionsMatrixTab(
                                employees = employees,
                                activeRole = ws.activeRole
                            )
                            2 -> ActivityLogTab(
                                logs = logs,
                                employees = employees,
                                categoryFilter = activityCategoryFilter,
                                onCategoryFilterChange = { activityCategoryFilter = it },
                                targetEmployeeId = activityTargetEmployeeId,
                                onClearTargetEmployee = { activityTargetEmployeeId = null }
                            )
                        }
                    }

                    if (showEditorDialog) {
                        EmployeeEditorDialog(
                            initial = editingEmployee,
                            defaultInviteMode = editorInviteMode,
                            branches = branches,
                            isDemoMode = ws.isDemoMode,
                            onDismiss = { showEditorDialog = false },
                            onSave = { emp, isInvite ->
                                onSaveOrInviteEmployee(emp, isInvite) {
                                    showEditorDialog = false
                                }
                            }
                        )
                    }

                    disablingEmployee?.let { target ->
                        DisableEmployeeReasonDialog(
                            employee = target,
                            onDismiss = { disablingEmployee = null },
                            onConfirmDisable = { reason ->
                                onSetEmployeeEnabled(target, false, reason) {
                                    disablingEmployee = null
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeamAccountsTab(
    isDemoMode: Boolean,
    canManageTeam: Boolean,
    employees: List<Employee>,
    branches: List<BranchLocation>,
    mutationState: MutationState,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    statusFilter: String,
    onStatusFilterChange: (String) -> Unit,
    onExitDemoMode: () -> Unit,
    onInviteClick: () -> Unit,
    onCreateAccountClick: () -> Unit,
    onEditEmployee: (Employee) -> Unit,
    onToggleEnabled: (Employee) -> Unit,
    onViewActivity: (Employee) -> Unit
) {
    val semantic = LocalVyaparColors.current
    val branchMap = remember(branches) { branches.associateBy { it.id } }

    val activeCount = remember(employees) { employees.count { it.parsedAccountStatus == EmployeeAccountStatus.ACTIVE } }
    val invitedCount = remember(employees) { employees.count { it.parsedAccountStatus == EmployeeAccountStatus.INVITED } }
    val disabledCount = remember(employees) { employees.count { it.parsedAccountStatus == EmployeeAccountStatus.DISABLED } }

    val filtered = remember(employees, searchQuery, statusFilter) {
        val q = searchQuery.trim().lowercase(Locale.US)
        employees.filter { emp ->
            val matchesStatus = when (statusFilter) {
                "ACTIVE" -> emp.parsedAccountStatus == EmployeeAccountStatus.ACTIVE
                "INVITED" -> emp.parsedAccountStatus == EmployeeAccountStatus.INVITED
                "DISABLED" -> emp.parsedAccountStatus == EmployeeAccountStatus.DISABLED
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                emp.fullName.lowercase(Locale.US).contains(q) ||
                emp.email.orEmpty().lowercase(Locale.US).contains(q) ||
                emp.phone.orEmpty().lowercase(Locale.US).contains(q) ||
                emp.parsedRole.label.lowercase(Locale.US).contains(q) ||
                emp.assignedBranchName.orEmpty().lowercase(Locale.US).contains(q)
            matchesStatus && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("employees_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isDemoMode) {
            item(key = "demo_banner") { DemoModeBanner(onExitDemo = onExitDemoMode) }
        }

        if (mutationState is MutationState.Success) {
            item(key = "mut_ok") {
                Surface(color = semantic.profitContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(mutationState.message, color = semantic.profit, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
        } else if (mutationState is MutationState.Error) {
            item(key = "mut_err") {
                VyaparErrorState(title = "Could not save", message = mutationState.message)
            }
        }

        item(key = "summary_kpis") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactCountCard("Active", activeCount.toString(), semantic.profit, Modifier.weight(1f))
                CompactCountCard("Invited", invitedCount.toString(), semantic.warning, Modifier.weight(1f))
                CompactCountCard("Disabled", disabledCount.toString(), semantic.loss, Modifier.weight(1f))
                CompactCountCard("Total", employees.size.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
        }

        if (canManageTeam) {
            item(key = "quick_actions") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onInviteClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("emp_invite_btn")
                    ) {
                        Icon(Icons.Outlined.MailOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Invite Employee")
                    }
                    OutlinedButton(
                        onClick = onCreateAccountClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("emp_create_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Account")
                    }
                }
            }
        } else {
            item(key = "restricted_notice") {
                Surface(color = semantic.warningContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                        Text(
                            "Read-only view. Only Owner or Admin with Business Settings permission can modify employees.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        item(key = "search_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search name, email, role, or branch") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotBlank()) {
                        {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emp_search_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL" to "All", "ACTIVE" to "Active", "INVITED" to "Invited", "DISABLED" to "Disabled").forEach { (key, label) ->
                        FilterChip(
                            selected = statusFilter == key,
                            onClick = { onStatusFilterChange(key) },
                            label = { Text(label) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("emp_filter_${key.lowercase(Locale.US)}")
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty_emp") {
                VyaparEmptyState(
                    icon = Icons.Outlined.PersonAdd,
                    title = "No employees found",
                    message = "Invite staff or create employee accounts with branch-scoped permissions."
                )
            }
        } else {
            items(filtered, key = { it.id.ifBlank { it.fullName } }) { emp ->
                val status = emp.parsedAccountStatus
                val (pillBg, pillFg) = when (status) {
                    EmployeeAccountStatus.ACTIVE -> semantic.profitContainer to semantic.profit
                    EmployeeAccountStatus.INVITED -> semantic.warningContainer to semantic.warning
                    EmployeeAccountStatus.DISABLED -> semantic.lossContainer to semantic.loss
                }
                val initials = emp.fullName.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "E" }
                val moduleCount = if (emp.permissionOverridesEnabled) {
                    emp.grantedPermissions.count { PermissionModule.fromRaw(it) != null }
                } else {
                    PermissionModule.defaultModulesFor(emp.parsedRole.mappedUserRole).size
                }

                VyaparCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emp_card_${emp.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(initials, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(emp.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = listOfNotNull(emp.parsedRole.label, emp.email?.takeIf { it.isNotBlank() }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill(text = status.label, containerColor = pillBg, contentColor = pillFg)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(999.dp)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "$moduleCount/8 modules" + if (emp.permissionOverridesEnabled) " (custom)" else " (default)",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        if (emp.allBranchesAccess) {
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(999.dp)) {
                                Text(
                                    text = "All Branches Access",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (emp.effectiveBranchIds.isNotEmpty()) {
                            emp.effectiveBranchIds.forEach { bid ->
                                val bName = branchMap[bid]?.name ?: emp.assignedBranchName ?: bid
                                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(999.dp)) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Outlined.Storefront, contentDescription = null, modifier = Modifier.size(12.dp))
                                        Text(bName, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        } else {
                            Surface(color = semantic.warningContainer, shape = RoundedCornerShape(999.dp)) {
                                Text("No branch assigned", style = MaterialTheme.typography.labelSmall, color = semantic.warning, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }

                        emp.inviteToken?.takeIf { status == EmployeeAccountStatus.INVITED && it.isNotBlank() }?.let { token ->
                            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(999.dp)) {
                                Text(
                                    text = "Code: $token",
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canManageTeam && emp.parsedRole.mappedUserRole != UserRole.OWNER) {
                            OutlinedButton(
                                onClick = { onEditEmployee(emp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Access")
                            }
                            TextButton(
                                onClick = { onToggleEnabled(emp) },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = if (emp.active) semantic.loss else semantic.profit
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = if (emp.active) Icons.Outlined.Block else Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (emp.active) "Disable" else "Enable")
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { onViewActivity(emp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Activity")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsMatrixTab(
    employees: List<Employee>,
    activeRole: UserRole
) {
    val semantic = LocalVyaparColors.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("permissions_matrix_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "perm_intro") {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("8 Granular Permission Modules", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        "Branch employees never receive cross-branch financial access by default. Role defaults can be customized per employee in Team → Access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        "Your current role: ${activeRole.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        items(PermissionModule.entries, key = { it.name }) { mod ->
            val defaultRoles = UserRole.entries.filter { r ->
                mod in PermissionModule.defaultModulesFor(r)
            }
            val customStaffCount = employees.count { emp ->
                emp.active && emp.permissionOverridesEnabled && mod.name in emp.grantedPermissions
            }
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mod.label, style = MaterialTheme.typography.titleSmall)
                        Text(mod.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (customStaffCount > 0) {
                        StatusPill(
                            text = "$customStaffCount custom",
                            containerColor = semantic.profitContainer,
                            contentColor = semantic.profit
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UserRole.entries.forEach { role ->
                        val allowed = role in defaultRoles
                        Surface(
                            color = if (allowed) semantic.profitContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = (if (allowed) "✓ " else "— ") + role.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (allowed) semantic.profit else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityLogTab(
    logs: List<EmployeeActivityLog>,
    employees: List<Employee>,
    categoryFilter: String,
    onCategoryFilterChange: (String) -> Unit,
    targetEmployeeId: String?,
    onClearTargetEmployee: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM yy, hh:mm a", Locale.US) }
    val semantic = LocalVyaparColors.current
    val targetEmpName = remember(targetEmployeeId, employees) {
        targetEmployeeId?.let { id -> employees.firstOrNull { it.id == id }?.fullName }
    }
    val filtered = remember(logs, categoryFilter, targetEmployeeId) {
        logs.filter { log ->
            val okCat = categoryFilter == "ALL" || log.parsedCategory.name == categoryFilter
            val okEmp = targetEmployeeId == null || log.targetEmployeeId == targetEmployeeId || log.actorName == targetEmpName
            okCat && okEmp
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("employee_activity_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "activity_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = categoryFilter == "ALL",
                        onClick = { onCategoryFilterChange("ALL") },
                        label = { Text("All") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    EmployeeActivityCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = categoryFilter == cat.name,
                            onClick = { onCategoryFilterChange(cat.name) },
                            label = { Text(cat.label) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                if (targetEmpName != null) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(10.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Filtered by: $targetEmpName", style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = onClearTargetEmployee, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty_logs") {
                VyaparEmptyState(
                    icon = Icons.Outlined.History,
                    title = "No audit activity yet",
                    message = "Invites, role edits, branch updates, disabled accounts, and stock transfers are logged immutably here."
                )
            }
        } else {
            items(filtered, key = { it.id.ifBlank { "${it.eventDateMillis}_${it.action}" } }) { log ->
                val (pillBg, pillFg) = when (log.parsedCategory) {
                    EmployeeActivityCategory.SECURITY -> semantic.lossContainer to semantic.loss
                    EmployeeActivityCategory.PERMISSION -> semantic.warningContainer to semantic.warning
                    EmployeeActivityCategory.TRANSFER -> semantic.profitContainer to semantic.profit
                    else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                }
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(text = log.parsedAction.label, containerColor = pillBg, contentColor = pillFg)
                        Text(
                            text = if (log.effectiveDateMillis > 0L) dateFmt.format(Date(log.effectiveDateMillis)) else "Just now",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(log.summary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append("By ${log.actorName.ifBlank { "System" }}")
                            log.branchName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactCountCard(label: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = VyaparMonoStyle.merge(MaterialTheme.typography.titleLarge), color = accent, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun DisableEmployeeReasonDialog(
    employee: Employee,
    onDismiss: () -> Unit,
    onConfirmDisable: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Disable ${employee.fullName}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Disabling immediately revokes access to invoices, inventory, and financial reports. The action is permanently recorded in the audit log.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (optional)") },
                    placeholder = { Text("e.g., Resigned / Role ended") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDisable(reason.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Disable Account")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
