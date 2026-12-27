package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.viewmodel.WorkspaceDashboardData

@Composable
fun MoreHubScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    onOpenPurchases: () -> Unit = {},
    onOpenCustomers: () -> Unit = {},
    onOpenExpenses: () -> Unit,
    onOpenAccounting: () -> Unit = {},
    onOpenParties: () -> Unit,
    onOpenGstSandbox: () -> Unit,
    onOpenAiAnalyst: () -> Unit,
    onOpenPredictiveAnalytics: () -> Unit = {},
    onOpenDocumentScanner: () -> Unit = {},
    onOpenVoiceAssistant: () -> Unit = {},
    onOpenModulesCatalog: () -> Unit,
    onOpenEmployees: () -> Unit = {},
    onOpenBranches: () -> Unit = {},
    onOpenBusinessSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeData = (dashboardState as? UiState.Success)?.data

    LazyColumn(
        modifier = modifier
            .widthIn(max = 840.dp)
            .fillMaxSize()
            .testTag("more_hub_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeData?.activeBusiness != null) {
            item {
                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeData.activeBusiness.name,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Signed-in role: ${activeData.activeRole.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = if (activeData.isDemoMode) "DEMO" else "LIVE CLOUD",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        item { SectionHeader(title = "Finance, Operations & People") }

        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.ShoppingCart,
                title = "Purchases & Suppliers",
                subtitle = "Purchase orders, bills, debit notes, payouts & ITC ledger",
                onClick = onOpenPurchases,
                testTag = "more_purchases"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.PersonSearch,
                title = "Customers & CRM",
                subtitle = "Segments, purchase frequency, top items, notes & receivables",
                onClick = onOpenCustomers,
                testTag = "more_customers"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Payments,
                title = "Expense Management",
                subtitle = "Log opex, scan receipts with AI OCR & separate GST ITC",
                onClick = onOpenExpenses,
                testTag = "more_expenses"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.AccountBalance,
                title = "Accounting & Ledger",
                subtitle = "Chart of Accounts, journals, general ledger & trial balance",
                onClick = onOpenAccounting,
                testTag = "more_accounting"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Groups,
                title = "Customers & Suppliers",
                subtitle = "Manage party GSTIN, state codes & balances",
                onClick = onOpenParties,
                testTag = "more_parties"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Calculate,
                title = "GST Engine & POS Sandbox",
                subtitle = "Intra-state CGST/SGST & IGST deterministic calculator",
                onClick = onOpenGstSandbox,
                testTag = "more_gst_sandbox"
            )
        }

        item { SectionHeader(title = "Intelligence & Administration") }

        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.DocumentScanner,
                title = "Document Scanner (OCR)",
                subtitle = "Scan invoices, receipts, supplier bills & product sheets with editable review",
                onClick = onOpenDocumentScanner,
                testTag = "more_document_scanner"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Mic,
                title = "Voice Business Assistant",
                subtitle = "Ask sales, stock & dues by voice — safe read-only answers",
                onClick = onOpenVoiceAssistant,
                testTag = "more_voice_assistant"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.AutoGraph,
                title = "Predictive Analytics (Local)",
                subtitle = "100% on-device forecasts, stockout alerts & health score — zero cloud",
                onClick = onOpenPredictiveAnalytics,
                testTag = "more_predictive_analytics"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.AutoAwesome,
                title = "AI Business Analyst",
                subtitle = "Gemini insights grounded in your verified Firestore KPIs",
                onClick = onOpenAiAnalyst,
                testTag = "more_ai_analyst"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Apps,
                title = "All 16 ERP Modules",
                subtitle = "Explore accounting, payroll, reporting & commerce directory",
                onClick = onOpenModulesCatalog,
                testTag = "more_modules_catalog"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Badge,
                title = "Employees & Permissions",
                subtitle = "Invite staff, 8-module permissions, disable accounts & audit log",
                onClick = onOpenEmployees,
                testTag = "more_employees"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Storefront,
                title = "Branches & Stock Transfers",
                subtitle = "Multi-branch reports, consolidated view & inter-branch transfers",
                onClick = onOpenBranches,
                testTag = "more_branches"
            )
        }
        item {
            MoreMenuRowCard(
                icon = Icons.Outlined.Settings,
                title = "Business Settings & RBAC",
                subtitle = "Switch businesses, FY settings, team roles & account profile",
                onClick = onOpenBusinessSettings,
                testTag = "more_business_settings"
            )
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun MoreMenuRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Open $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
