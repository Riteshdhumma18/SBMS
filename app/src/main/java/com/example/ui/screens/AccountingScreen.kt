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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.data.model.AccountType
import com.example.data.model.JournalEntry
import com.example.data.model.JournalLine
import com.example.data.model.JournalStatus
import com.example.data.model.LedgerAccount
import com.example.data.model.ReferenceType
import com.example.data.model.StandardChartOfAccounts
import com.example.domain.accounting.DoubleEntryEngine
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AccountingTab(val label: String) {
    TRIAL_BALANCE("Trial Balance"),
    CHART_OF_ACCOUNTS("Chart of Accounts"),
    JOURNALS("Journal Entries"),
    GENERAL_LEDGER("General Ledger");

    companion object {
        fun fromRaw(raw: String?): AccountingTab =
            entries.firstOrNull { it.name == raw } ?: TRIAL_BALANCE
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountingScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    initialTab: String = AccountingTab.TRIAL_BALANCE.name,
    onPostManualJournal: (JournalEntry) -> Unit,
    onReverseJournal: (JournalEntry, String) -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable(initialTab) { mutableStateOf(AccountingTab.fromRaw(initialTab)) }
    var selectedLedgerAccountCode by rememberSaveable { mutableStateOf(StandardChartOfAccounts.BANK.code) }
    var showNewJournalDialog by remember { mutableStateOf(false) }
    var pendingReversalEntry by remember { mutableStateOf<JournalEntry?>(null) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading double-entry books...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) { VyaparErrorState(message = dashboardState.message) }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(Icons.Outlined.AccountBalance, dashboardState.title, dashboardState.message)
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val businessId = data.activeBusiness?.id.orEmpty()
                val canEdit = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_EXPENSES)
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                val unifiedJournals = remember(
                    businessId,
                    data.snapshot.journalEntries,
                    data.snapshot.invoices,
                    data.snapshot.expenses,
                    data.snapshot.paymentTransactions
                ) {
                    DoubleEntryEngine.buildUnifiedJournalRegister(
                        businessId = businessId,
                        storedJournals = data.snapshot.journalEntries,
                        invoices = data.snapshot.invoices,
                        expenses = data.snapshot.expenses,
                        paymentTransactions = data.snapshot.paymentTransactions
                    )
                }

                val trialBalance = remember(businessId, unifiedJournals) {
                    DoubleEntryEngine.computeTrialBalance(businessId, unifiedJournals)
                }

                val selectedLedgerRows = remember(selectedLedgerAccountCode, unifiedJournals) {
                    DoubleEntryEngine.buildAccountLedger(selectedLedgerAccountCode, unifiedJournals)
                }

                Column(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize()
                ) {
                    ScrollableTabRow(
                        selectedTabIndex = selectedTab.ordinal,
                        edgePadding = 16.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AccountingTab.entries.forEach { tab ->
                            Tab(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                text = { Text(tab.label) },
                                modifier = Modifier.testTag("accounting_tab_${tab.name.lowercase()}")
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("accounting_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (data.isDemoMode) {
                            item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                        }

                        when (selectedTab) {
                            AccountingTab.TRIAL_BALANCE -> {
                                item {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Trial Balance Verification", style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    text = if (trialBalance.isBalanced) {
                                                        "Total Debits equal Total Credits across all posted entries"
                                                    } else {
                                                        "Mismatch detected — review unposted adjustments"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            StatusPill(
                                                text = if (trialBalance.isBalanced) "BALANCED" else "UNBALANCED",
                                                containerColor = if (trialBalance.isBalanced) semantic.profitContainer else semantic.lossContainer,
                                                contentColor = if (trialBalance.isBalanced) semantic.profit else semantic.loss
                                            )
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AccountingMetricChip(
                                                label = "Total Debits",
                                                value = FinancialCalculator.formatInrPaise(trialBalance.totalDebitsPaise),
                                                modifier = Modifier.weight(1f)
                                            )
                                            AccountingMetricChip(
                                                label = "Total Credits",
                                                value = FinancialCalculator.formatInrPaise(trialBalance.totalCreditsPaise),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // Separate GST Tax Control Summary
                                item {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("GST Tax Accounts (Separated from OpEx & Sales)", style = MaterialTheme.typography.titleSmall)
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AccountingMetricChip(
                                                label = "Output Liability (21xx)",
                                                value = FinancialCalculator.formatInrCompact(trialBalance.netGstOutputPaise),
                                                valueColor = semantic.warning,
                                                modifier = Modifier.weight(1f)
                                            )
                                            AccountingMetricChip(
                                                label = "Input Credit (13xx)",
                                                value = FinancialCalculator.formatInrCompact(trialBalance.netGstInputCreditPaise),
                                                valueColor = semantic.profit,
                                                modifier = Modifier.weight(1f)
                                            )
                                            AccountingMetricChip(
                                                label = "Net GST Payable",
                                                value = FinancialCalculator.formatInrCompact(trialBalance.netGstPayablePaise),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                item { SectionHeader(title = "Account Balances") }

                                if (trialBalance.accounts.isEmpty()) {
                                    item {
                                        VyaparEmptyState(
                                            icon = Icons.Outlined.AccountBalance,
                                            title = "No ledger activity yet",
                                            message = "Post an expense, invoice, or manual journal entry to populate your Trial Balance."
                                        )
                                    }
                                } else {
                                    items(trialBalance.accounts, key = { it.account.code }) { row ->
                                        VyaparCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = {
                                                selectedLedgerAccountCode = row.account.code
                                                selectedTab = AccountingTab.GENERAL_LEDGER
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("${row.account.code} · ${row.account.name}", style = MaterialTheme.typography.titleSmall)
                                                    Text(
                                                        text = "${row.account.type.label}  •  Dr ${FinancialCalculator.formatInrCompact(row.totalDebitPaise)}  •  Cr ${FinancialCalculator.formatInrCompact(row.totalCreditPaise)}",
                                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = FinancialCalculator.formatInrPaise(row.netBalancePaise),
                                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                                    color = if (row.netBalancePaise >= 0L) MaterialTheme.colorScheme.onSurface else semantic.loss
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AccountingTab.CHART_OF_ACCOUNTS -> {
                                AccountType.entries.forEach { groupType ->
                                    val groupAccounts = StandardChartOfAccounts.all.filter { it.type == groupType }
                                    item(key = "hdr_${groupType.name}") {
                                        SectionHeader(title = "${groupType.label} Accounts (${groupAccounts.size})")
                                    }
                                    items(groupAccounts, key = { it.code }) { acct ->
                                        VyaparCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = {
                                                selectedLedgerAccountCode = acct.code
                                                selectedTab = AccountingTab.GENERAL_LEDGER
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("${acct.code} · ${acct.name}", style = MaterialTheme.typography.titleSmall)
                                                    if (acct.description.isNotBlank()) {
                                                        Text(
                                                            text = acct.description,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                StatusPill(
                                                    text = "NORMAL ${acct.normalBalance.name}",
                                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AccountingTab.JOURNALS -> {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Journal Register", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                text = "${unifiedJournals.size} balanced entries • immutable audit trail",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (canEdit && data.activeBusiness != null) {
                                            Button(
                                                onClick = { showNewJournalDialog = true },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("accounting_new_journal_btn")
                                            ) {
                                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("New Journal")
                                            }
                                        }
                                    }
                                }

                                if (unifiedJournals.isEmpty()) {
                                    item {
                                        VyaparEmptyState(
                                            icon = Icons.Outlined.MenuBook,
                                            title = "No journal entries posted",
                                            message = "Expenses, invoices, purchases, and manual adjustments appear here as balanced Dr/Cr entries."
                                        )
                                    }
                                } else {
                                    items(unifiedJournals, key = { it.id.ifBlank { "${it.entryNumber}_${it.effectiveDateMillis}" } }) { jv ->
                                        val isStored = jv.id.isNotBlank() && !jv.id.startsWith("auto_")
                                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(jv.entryNumber, style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall))
                                                    Text(
                                                        text = "${jv.parsedReferenceType.name} • ${dateFmt.format(Date(jv.effectiveDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))} • ${jv.actorName.ifBlank { "System" }}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                StatusPill(
                                                    text = when {
                                                        jv.isReversed -> "REVERSED"
                                                        jv.isReversalEntry -> "REVERSAL"
                                                        else -> "POSTED"
                                                    },
                                                    containerColor = if (jv.isReversed) semantic.lossContainer else semantic.profitContainer,
                                                    contentColor = if (jv.isReversed) semantic.loss else semantic.profit
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(jv.narration, style = MaterialTheme.typography.bodySmall)
                                            Spacer(Modifier.height(8.dp))
                                            jv.lines.forEach { line ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 2.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "${line.accountCode} ${line.accountName}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = if (line.debitPaise > 0L) {
                                                            "Dr ${FinancialCalculator.formatInrPaise(line.debitPaise)}"
                                                        } else {
                                                            "Cr ${FinancialCalculator.formatInrPaise(line.creditPaise)}"
                                                        },
                                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                                        color = if (line.debitPaise > 0L) MaterialTheme.colorScheme.onSurface else semantic.profit
                                                    )
                                                }
                                            }
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Total Dr = Cr: ${FinancialCalculator.formatInrPaise(jv.totalDebitPaise)}",
                                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium),
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                if (canEdit && isStored && !jv.isReversed && !jv.isReversalEntry) {
                                                    OutlinedButton(
                                                        onClick = { pendingReversalEntry = jv },
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) {
                                                        Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Reverse")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            AccountingTab.GENERAL_LEDGER -> {
                                item {
                                    var expanded by remember { mutableStateOf(false) }
                                    val activeAcct = StandardChartOfAccounts.findByCode(selectedLedgerAccountCode)
                                        ?: StandardChartOfAccounts.BANK
                                    ExposedDropdownMenuBox(
                                        expanded = expanded,
                                        onExpandedChange = { expanded = !expanded }
                                    ) {
                                        OutlinedTextField(
                                            value = "${activeAcct.code} · ${activeAcct.name} (${activeAcct.type.label})",
                                            onValueChange = {},
                                            readOnly = true,
                                            label = { Text("Select Account Ledger") },
                                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                            modifier = Modifier
                                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                                .fillMaxWidth()
                                        )
                                        ExposedDropdownMenu(
                                            expanded = expanded,
                                            onDismissRequest = { expanded = false }
                                        ) {
                                            StandardChartOfAccounts.all.forEach { acct ->
                                                DropdownMenuItem(
                                                    text = { Text("${acct.code} · ${acct.name}") },
                                                    onClick = {
                                                        selectedLedgerAccountCode = acct.code
                                                        expanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (selectedLedgerRows.isEmpty()) {
                                    item {
                                        VyaparEmptyState(
                                            icon = Icons.Outlined.MenuBook,
                                            title = "No postings for this account",
                                            message = "Choose another account or record transactions affecting it."
                                        )
                                    }
                                } else {
                                    items(selectedLedgerRows, key = { "${it.journalId}_${it.entryNumber}_${it.debitPaise}_${it.creditPaise}" }) { post ->
                                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(post.entryNumber, style = VyaparMonoStyle.merge(MaterialTheme.typography.labelLarge))
                                                    Text(post.narration, style = MaterialTheme.typography.bodySmall)
                                                    Text(
                                                        text = dateFmt.format(Date(post.dateMillis.takeIf { it > 0L } ?: System.currentTimeMillis())),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        text = if (post.debitPaise > 0L) {
                                                            "Dr ${FinancialCalculator.formatInrPaise(post.debitPaise)}"
                                                        } else {
                                                            "Cr ${FinancialCalculator.formatInrPaise(post.creditPaise)}"
                                                        },
                                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                                        color = if (post.debitPaise > 0L) MaterialTheme.colorScheme.onSurface else semantic.profit
                                                    )
                                                    Text(
                                                        text = "Bal ${FinancialCalculator.formatInrCompact(post.runningBalancePaise)}",
                                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item { Spacer(modifier = Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    if (showNewJournalDialog) {
        ManualJournalDialog(
            onDismiss = { showNewJournalDialog = false },
            onSubmit = { entry ->
                showNewJournalDialog = false
                onPostManualJournal(entry)
            }
        )
    }

    pendingReversalEntry?.let { target ->
        ReverseJournalDialog(
            entry = target,
            onDismiss = { pendingReversalEntry = null },
            onConfirm = { reason ->
                pendingReversalEntry = null
                onReverseJournal(target, reason)
            }
        )
    }
}

@Composable
private fun AccountingMetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                color = valueColor
            )
        }
    }
}

private data class DraftJournalLine(
    val id: Int,
    val accountCode: String,
    val isDebit: Boolean,
    val amountText: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualJournalDialog(
    onDismiss: () -> Unit,
    onSubmit: (JournalEntry) -> Unit
) {
    val semantic = LocalVyaparColors.current
    var narration by remember { mutableStateOf("") }
    var nextLineId by remember { mutableIntStateOf(3) }
    val draftLines = remember {
        mutableStateListOf(
            DraftJournalLine(1, StandardChartOfAccounts.BANK.code, true, ""),
            DraftJournalLine(2, StandardChartOfAccounts.OWNER_CAPITAL.code, false, "")
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val totalDr = draftLines.filter { it.isDebit }.sumOf { parsePaiseSafe(it.amountText) }
    val totalCr = draftLines.filter { !it.isDebit }.sumOf { parsePaiseSafe(it.amountText) }
    val isBalanced = totalDr > 0L && totalDr == totalCr

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Post Manual Journal Entry") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = narration,
                    onValueChange = { narration = it },
                    label = { Text("Narration / Reason *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("journal_narration_input")
                )

                draftLines.forEachIndexed { idx, line ->
                    var acctExpanded by remember { mutableStateOf(false) }
                    val acct = StandardChartOfAccounts.findByCode(line.accountCode) ?: StandardChartOfAccounts.BANK
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ExposedDropdownMenuBox(
                                    expanded = acctExpanded,
                                    onExpandedChange = { acctExpanded = !acctExpanded },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    OutlinedTextField(
                                        value = "${acct.code} · ${acct.name}",
                                        onValueChange = {},
                                        readOnly = true,
                                        singleLine = true,
                                        label = { Text("Account #${idx + 1}") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = acctExpanded) },
                                        modifier = Modifier
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(
                                        expanded = acctExpanded,
                                        onDismissRequest = { acctExpanded = false }
                                    ) {
                                        StandardChartOfAccounts.all.forEach { option ->
                                            DropdownMenuItem(
                                                text = { Text("${option.code} · ${option.name}") },
                                                onClick = {
                                                    draftLines[idx] = line.copy(accountCode = option.code)
                                                    acctExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                                if (draftLines.size > 2) {
                                    IconButton(onClick = { draftLines.removeAt(idx) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove line")
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = line.isDebit,
                                    onClick = { draftLines[idx] = line.copy(isDebit = true) },
                                    label = { Text("Dr") }
                                )
                                FilterChip(
                                    selected = !line.isDebit,
                                    onClick = { draftLines[idx] = line.copy(isDebit = false) },
                                    label = { Text("Cr") }
                                )
                                OutlinedTextField(
                                    value = line.amountText,
                                    onValueChange = { draftLines[idx] = line.copy(amountText = it) },
                                    label = { Text("Amount (₹)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        draftLines.add(DraftJournalLine(nextLineId++, StandardChartOfAccounts.CASH.code, true, ""))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Line")
                }

                Surface(
                    color = if (isBalanced) semantic.profitContainer else semantic.warningContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Dr ${FinancialCalculator.formatInrPaise(totalDr)}  |  Cr ${FinancialCalculator.formatInrPaise(totalCr)}",
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                color = if (isBalanced) semantic.profit else semantic.warning
                            )
                            Text(
                                text = if (isBalanced) "Balanced — ready to post" else "Debits must equal Credits (> 0)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isBalanced) semantic.profit else semantic.warning
                            )
                        }
                        Icon(
                            imageVector = if (isBalanced) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
                            contentDescription = null,
                            tint = if (isBalanced) semantic.profit else semantic.warning
                        )
                    }
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (narration.trim().isEmpty()) {
                        errorMsg = "Enter a narration for this journal entry."
                        return@Button
                    }
                    val builtLines = draftLines.mapNotNull { dl ->
                        val amt = parsePaiseSafe(dl.amountText)
                        if (amt <= 0L) return@mapNotNull null
                        val acct = StandardChartOfAccounts.findByCode(dl.accountCode) ?: StandardChartOfAccounts.BANK
                        JournalLine(
                            accountCode = acct.code,
                            accountName = acct.name,
                            accountType = acct.type.name,
                            debitPaise = if (dl.isDebit) amt else 0L,
                            creditPaise = if (!dl.isDebit) amt else 0L
                        )
                    }
                    runCatching {
                        DoubleEntryEngine.validateBalanced(builtLines)
                    }.onFailure { err ->
                        errorMsg = err.message ?: "Journal lines must balance."
                        return@Button
                    }
                    onSubmit(
                        JournalEntry(
                            narration = narration.trim(),
                            referenceType = ReferenceType.MANUAL.name,
                            status = JournalStatus.POSTED.name,
                            totalDebitPaise = totalDr,
                            totalCreditPaise = totalCr,
                            lines = builtLines,
                            entryDateMillis = System.currentTimeMillis()
                        )
                    )
                },
                enabled = isBalanced,
                modifier = Modifier.testTag("journal_submit_btn")
            ) {
                Text("Post Entry")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ReverseJournalDialog(
    entry: JournalEntry,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reverse ${entry.entryNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Posted entries cannot be deleted. Confirming creates an exact mirrored Dr/Cr reversal entry for ${FinancialCalculator.formatInrPaise(entry.totalDebitPaise)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reversal Reason *") },
                    singleLine = false,
                    maxLines = 2,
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
                    if (reason.trim().length < 3) {
                        errorMsg = "Enter a reason (min 3 characters)."
                        return@Button
                    }
                    onConfirm(reason.trim())
                }
            ) {
                Text("Post Reversal")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun parsePaiseSafe(raw: String): Long {
    val clean = raw.trim().replace(",", "")
    if (clean.isEmpty()) return 0L
    return runCatching {
        BigDecimal(clean)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
            .coerceAtLeast(0L)
    }.getOrDefault(0L)
}
