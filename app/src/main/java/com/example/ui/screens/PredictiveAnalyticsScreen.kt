package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.analytics.ConfidenceIntervalPaise
import com.example.domain.analytics.CustomerAnalyticsResult
import com.example.domain.analytics.CustomerAnalyticsRow
import com.example.domain.analytics.ExpenseAnalyticsResult
import com.example.domain.analytics.ForecastMaturity
import com.example.domain.analytics.InventoryForecastResult
import com.example.domain.analytics.InventoryRiskLevel
import com.example.domain.analytics.LocalAnalyticsNarrator
import com.example.domain.analytics.LocalExplanation
import com.example.domain.analytics.LocalPredictiveEngine
import com.example.domain.analytics.PredictiveCustomerSegment
import com.example.domain.analytics.ProductInventoryForecast
import com.example.domain.analytics.SalesForecastResult
import com.example.domain.analytics.TrendDirection
import com.example.ui.components.BusinessHealthGaugeCard
import com.example.ui.components.SalesForecastBandChartCard
import com.example.ui.components.SegmentContributionBarCard
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PredictiveTab(val key: String, val label: String) {
    HEALTH("health", "Health"),
    SALES("sales", "Sales"),
    INVENTORY("inventory", "Inventory"),
    CUSTOMERS("customers", "Customers"),
    EXPENSES("expenses", "Expenses")
}

/**
 * 100% On-Device Predictive Business Analytics screen.
 * Performs all statistical forecasting and explanations strictly inside the device memory
 * with zero network calls or external AI services.
 */
@Composable
fun PredictiveAnalyticsScreen(
    snapshot: WorkspaceSnapshot,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = PredictiveTab.entries[selectedTabIndex.coerceIn(0, PredictiveTab.entries.lastIndex)]

    val analytics = remember(snapshot) {
        LocalPredictiveEngine.analyze(snapshot)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp)
        ) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 16.dp,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                PredictiveTab.entries.forEachIndexed { idx, tab ->
                    Tab(
                        selected = idx == selectedTabIndex,
                        onClick = { selectedTabIndex = idx },
                        text = { Text(tab.label, maxLines = 1) },
                        modifier = Modifier.testTag("predictive_tab_${tab.key}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("predictive_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "privacy_badge") {
                    OnDevicePrivacyBanner(bytesSent = analytics.cloudDataTransmittedBytes)
                }

                when (selectedTab) {
                    PredictiveTab.HEALTH -> {
                        val health = analytics.healthScore
                        val explanation = LocalAnalyticsNarrator.explainBusinessHealth(health)
                        item(key = "health_maturity") {
                            MaturityPeriodRow(
                                maturity = health.maturity,
                                periodLabel = health.historicalPeriodLabel
                            )
                        }
                        if (health.maturity == ForecastMaturity.UNAVAILABLE) {
                            item(key = "health_unavailable") {
                                LocalExplanationCard(explanation)
                            }
                        } else {
                            item(key = "health_gauge") {
                                BusinessHealthGaugeCard(health = health)
                            }
                            item(key = "health_explanation") {
                                LocalExplanationCard(explanation)
                            }
                            items(health.pillars, key = { "pillar_${it.id}" }) { pillar ->
                                VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = pillar.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatusPill(
                                            text = if (pillar.hasData) "${pillar.score}/100 · ${pillar.statusLabel}" else "No Data",
                                            color = when {
                                                !pillar.hasData -> MaterialTheme.colorScheme.onSurfaceVariant
                                                pillar.score >= 70 -> LocalVyaparColors.current.profit
                                                pillar.score >= 50 -> LocalVyaparColors.current.warning
                                                else -> LocalVyaparColors.current.loss
                                            },
                                            container = when {
                                                !pillar.hasData -> MaterialTheme.colorScheme.surfaceContainerHighest
                                                pillar.score >= 70 -> LocalVyaparColors.current.profitContainer
                                                pillar.score >= 50 -> LocalVyaparColors.current.warningContainer
                                                else -> LocalVyaparColors.current.lossContainer
                                            }
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = pillar.formulaNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = pillar.guidance,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    PredictiveTab.SALES -> {
                        val sales = analytics.salesForecast
                        val explanation = LocalAnalyticsNarrator.explainSalesForecast(sales)
                        item(key = "sales_maturity") {
                            MaturityPeriodRow(
                                maturity = sales.maturity,
                                periodLabel = sales.historicalPeriodLabel
                            )
                        }
                        if (sales.maturity == ForecastMaturity.UNAVAILABLE) {
                            item(key = "sales_unavailable") {
                                LocalExplanationCard(explanation)
                            }
                        } else {
                            item(key = "sales_kpis") {
                                SalesForecastKpiRow(sales = sales)
                            }
                            if (sales.series.isNotEmpty()) {
                                item(key = "sales_chart") {
                                    SalesForecastBandChartCard(series = sales.series)
                                }
                            }
                            item(key = "sales_explanation") {
                                LocalExplanationCard(explanation)
                            }
                            if (sales.productDemands.isNotEmpty()) {
                                item(key = "product_demand_header") {
                                    Text(
                                        text = "Product-Level 30-Day Demand",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                                items(sales.productDemands, key = { "demand_${it.productId}" }) { item ->
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.productName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.confidenceNote,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = "${formatQty(item.projectedNext30DaysMillis)} units",
                                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    val (icon, col) = trendIconAndColor(item.velocityTrend)
                                                    Icon(icon, contentDescription = item.velocityTrend.label, tint = col, modifier = Modifier.size(14.dp))
                                                    Text(
                                                        text = FinancialCalculator.formatInrCompact(item.projectedRevenuePaise),
                                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                                                        color = col
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PredictiveTab.INVENTORY -> {
                        val inv = analytics.inventoryForecast
                        val explanation = LocalAnalyticsNarrator.explainInventoryForecast(inv)
                        item(key = "inv_maturity") {
                            MaturityPeriodRow(
                                maturity = inv.maturity,
                                periodLabel = inv.historicalPeriodLabel
                            )
                        }
                        item(key = "inv_explanation") {
                            LocalExplanationCard(explanation)
                        }
                        if (inv.maturity != ForecastMaturity.UNAVAILABLE) {
                            item(key = "inv_summary_row") {
                                InventorySummaryStrip(inv = inv)
                            }
                            if (inv.stockoutAlerts.isNotEmpty()) {
                                item(key = "inv_alerts_hdr") {
                                    Text("Stockout Alerts & Reorder Priority", style = MaterialTheme.typography.titleMedium)
                                }
                                items(inv.stockoutAlerts, key = { "alert_${it.productId}" }) { row ->
                                    InventoryForecastRowCard(row)
                                }
                            }
                            if (inv.slowMovingItems.isNotEmpty() || inv.overstockItems.isNotEmpty()) {
                                item(key = "inv_excess_hdr") {
                                    Text("Slow-Moving & Overstock Watchlist", style = MaterialTheme.typography.titleMedium)
                                }
                                items(inv.slowMovingItems + inv.overstockItems, key = { "excess_${it.productId}" }) { row ->
                                    InventoryForecastRowCard(row)
                                }
                            }
                            val healthyItems = inv.allItems.filter { it.riskLevel == InventoryRiskLevel.HEALTHY }
                            if (healthyItems.isNotEmpty()) {
                                item(key = "inv_healthy_hdr") {
                                    Text("Healthy Stock (${healthyItems.size})", style = MaterialTheme.typography.titleMedium)
                                }
                                items(healthyItems.take(8), key = { "ok_${it.productId}" }) { row ->
                                    InventoryForecastRowCard(row)
                                }
                            }
                        }
                    }

                    PredictiveTab.CUSTOMERS -> {
                        val cust = analytics.customerAnalytics
                        val explanation = LocalAnalyticsNarrator.explainCustomerAnalytics(cust)
                        item(key = "cust_maturity") {
                            MaturityPeriodRow(
                                maturity = cust.maturity,
                                periodLabel = cust.historicalPeriodLabel
                            )
                        }
                        if (cust.maturity == ForecastMaturity.UNAVAILABLE) {
                            item(key = "cust_unavailable") {
                                LocalExplanationCard(explanation)
                            }
                        } else {
                            item(key = "cust_chart") {
                                SegmentContributionBarCard(
                                    contributions = cust.segmentContributions,
                                    totalRevenuePaise = cust.totalRevenuePaise
                                )
                            }
                            item(key = "cust_explanation") {
                                LocalExplanationCard(explanation)
                            }
                            if (cust.becomingInactiveCustomers.isNotEmpty()) {
                                item(key = "cust_inactive_hdr") {
                                    Text("Repeat Buyers Becoming Inactive", style = MaterialTheme.typography.titleMedium)
                                }
                                items(cust.becomingInactiveCustomers, key = { "inact_${it.partyId}" }) { row ->
                                    CustomerRowCard(row)
                                }
                            }
                            if (cust.highValueCustomers.isNotEmpty()) {
                                item(key = "cust_hv_hdr") {
                                    Text("High-Value Customers", style = MaterialTheme.typography.titleMedium)
                                }
                                items(cust.highValueCustomers, key = { "hv_${it.partyId}" }) { row ->
                                    CustomerRowCard(row)
                                }
                            }
                            item(key = "cust_all_hdr") {
                                Text("All Analyzed Customers (${cust.totalCustomersAnalyzed})", style = MaterialTheme.typography.titleMedium)
                            }
                            items(cust.allCustomers.take(15), key = { "cust_${it.partyId}" }) { row ->
                                CustomerRowCard(row)
                            }
                        }
                    }

                    PredictiveTab.EXPENSES -> {
                        val exp = analytics.expenseAnalytics
                        val explanation = LocalAnalyticsNarrator.explainExpenseAnalytics(exp)
                        item(key = "exp_maturity") {
                            MaturityPeriodRow(
                                maturity = exp.maturity,
                                periodLabel = exp.historicalPeriodLabel
                            )
                        }
                        item(key = "exp_explanation") {
                            LocalExplanationCard(explanation)
                        }
                        if (exp.maturity != ForecastMaturity.UNAVAILABLE) {
                            if (exp.costSavingOpportunities.isNotEmpty()) {
                                item(key = "exp_savings") {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Savings,
                                                contentDescription = "Cost saving opportunities",
                                                tint = LocalVyaparColors.current.profit
                                            )
                                            Column {
                                                Text("Potential Cost-Saving Opportunities", style = MaterialTheme.typography.titleSmall)
                                                if (exp.totalPotentialSavingPaise > 0L) {
                                                    Text(
                                                        text = "Up to ~${FinancialCalculator.formatInrCompact(exp.totalPotentialSavingPaise)} headroom",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = LocalVyaparColors.current.profit
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        exp.costSavingOpportunities.forEach { tip ->
                                            Text(
                                                text = "• $tip",
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (exp.increasingCategories.isNotEmpty()) {
                                item(key = "exp_inc_hdr") {
                                    Text("Increasing Categories", style = MaterialTheme.typography.titleMedium)
                                }
                                items(exp.increasingCategories, key = { "inc_${it.categoryLabel}" }) { trend ->
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(trend.categoryLabel, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = "${FinancialCalculator.formatInrCompact(trend.priorPeriodPaise)} → ${FinancialCalculator.formatInrCompact(trend.recentPeriodPaise)}",
                                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            StatusPill(
                                                text = "+${String.format(Locale.US, "%.0f%%", trend.changePercent)}",
                                                color = LocalVyaparColors.current.warning,
                                                container = LocalVyaparColors.current.warningContainer
                                            )
                                        }
                                    }
                                }
                            }
                            if (exp.unusualSpends.isNotEmpty()) {
                                item(key = "exp_anom_hdr") {
                                    Text("Unusual Spending (Z-Score ≥ 1.8σ)", style = MaterialTheme.typography.titleMedium)
                                }
                                items(exp.unusualSpends, key = { "anom_${it.expenseId}" }) { item ->
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    text = "${item.categoryLabel} · ${formatShortDate(item.dateMillis)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = item.reason,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = LocalVyaparColors.current.loss
                                                )
                                            }
                                            Text(
                                                text = FinancialCalculator.formatInrCompact(item.amountPaise),
                                                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                                color = LocalVyaparColors.current.loss
                                            )
                                        }
                                    }
                                }
                            }
                            if (exp.recurringExpenses.isNotEmpty()) {
                                item(key = "exp_rec_hdr") {
                                    Text("Detected Recurring Commitments", style = MaterialTheme.typography.titleMedium)
                                }
                                items(exp.recurringExpenses, key = { "rec_${it.categoryLabel}_${it.keyLabel}" }) { rec ->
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
                                                Icon(
                                                    imageVector = Icons.Outlined.Repeat,
                                                    contentDescription = "Recurring expense",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column {
                                                    Text(rec.keyLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        text = "${rec.cadenceLabel} · ${rec.occurrenceCount} entries · ${rec.categoryLabel}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${FinancialCalculator.formatInrCompact(rec.estimatedMonthlyCostPaise)}/mo",
                                                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                                            )
                                        }
                                    }
                                }
                            }
                            if (exp.increasingCategories.isEmpty() && exp.unusualSpends.isEmpty() && exp.recurringExpenses.isEmpty()) {
                                item(key = "exp_steady") {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Spending looks steady — no sharp spikes, anomalies, or recurring patterns crossed statistical thresholds yet.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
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

@Composable
private fun OnDevicePrivacyBanner(bytesSent: Long) {
    Surface(
        color = LocalVyaparColors.current.profitContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("predictive_privacy_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.VerifiedUser,
                contentDescription = "100 percent on-device privacy",
                tint = LocalVyaparColors.current.profit,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "100% On-Device Private AI",
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalVyaparColors.current.profit,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Runs strictly with local statistical models · $bytesSent bytes sent to cloud",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = LocalVyaparColors.current.profit,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MaturityPeriodRow(
    maturity: ForecastMaturity,
    periodLabel: String
) {
    val semantic = LocalVyaparColors.current
    val (fg, bg) = when (maturity) {
        ForecastMaturity.STRONG -> semantic.profit to semantic.profitContainer
        ForecastMaturity.MODERATE -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        ForecastMaturity.PRELIMINARY -> semantic.warning to semantic.warningContainer
        ForecastMaturity.UNAVAILABLE -> semantic.loss to semantic.lossContainer
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Basis: $periodLabel",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        StatusPill(text = maturity.badgeText, color = fg, container = bg)
    }
}

@Composable
private fun LocalExplanationCard(explanation: LocalExplanation) {
    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = "Local explanation",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = explanation.sectionTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = explanation.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (explanation.highlights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            explanation.highlights.forEach { bullet ->
                Text(
                    text = "• $bullet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
        if (explanation.cautionNote.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = explanation.cautionNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SalesForecastKpiRow(sales: SalesForecastResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ForecastMetricCard(
            title = "Next 7 Days",
            ci = sales.nextWeekForecast,
            modifier = Modifier.weight(1f)
        )
        ForecastMetricCard(
            title = "Next 30 Days",
            ci = sales.nextMonthForecast,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ForecastMetricCard(
    title: String,
    ci: ConfidenceIntervalPaise,
    modifier: Modifier = Modifier
) {
    VyaparCard(modifier = modifier) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = FinancialCalculator.formatInrCompact(ci.pointEstimatePaise),
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleLarge),
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${FinancialCalculator.formatInrCompact(ci.lowerBoundPaise)} – ${FinancialCalculator.formatInrCompact(ci.upperBoundPaise)}",
            style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "${ci.confidenceLevelLabel} (±${String.format(Locale.US, "%.0f%%", ci.marginPercent)})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InventorySummaryStrip(inv: InventoryForecastResult) {
    val semantic = LocalVyaparColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MiniStatCard(
            label = "Alerts",
            value = "${inv.stockoutAlerts.size}",
            color = if (inv.stockoutAlerts.isNotEmpty()) semantic.loss else semantic.profit,
            modifier = Modifier.weight(1f)
        )
        MiniStatCard(
            label = "Slow / Over",
            value = "${inv.slowMovingItems.size + inv.overstockItems.size}",
            color = semantic.warning,
            modifier = Modifier.weight(1f)
        )
        MiniStatCard(
            label = "Reorder Est.",
            value = FinancialCalculator.formatInrCompact(inv.totalSuggestedReorderBudgetPaise),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1.3f)
        )
    }
}

@Composable
private fun MiniStatCard(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    VyaparCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InventoryForecastRowCard(row: ProductInventoryForecast) {
    val semantic = LocalVyaparColors.current
    val (fg, bg) = when (row.riskLevel) {
        InventoryRiskLevel.CRITICAL -> semantic.loss to semantic.lossContainer
        InventoryRiskLevel.WARNING, InventoryRiskLevel.SLOW_MOVING, InventoryRiskLevel.OVERSTOCK ->
            semantic.warning to semantic.warningContainer
        InventoryRiskLevel.HEALTHY -> semantic.profit to semantic.profitContainer
        InventoryRiskLevel.NO_DATA -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainerHighest
    }
    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.productName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "Stock: ${formatQty(row.currentStockMillis)} · 30d demand: ${formatQty(row.projected30DayDemandMillis)}",
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = row.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            StatusPill(text = row.riskLevel.label, color = fg, container = bg)
        }
        if (row.suggestedReorderQtyMillis > 0L) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Suggested reorder: ${formatQty(row.suggestedReorderQtyMillis)} units (~${FinancialCalculator.formatInrCompact(row.estimatedReorderCostPaise)})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun CustomerRowCard(row: CustomerAnalyticsRow) {
    val semantic = LocalVyaparColors.current
    val (fg, bg) = when (row.segment) {
        PredictiveCustomerSegment.HIGH_VALUE -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        PredictiveCustomerSegment.REPEAT -> semantic.profit to semantic.profitContainer
        PredictiveCustomerSegment.BECOMING_INACTIVE -> semantic.warning to semantic.warningContainer
        PredictiveCustomerSegment.OCCASIONAL -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainerHighest
    }
    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${row.invoiceCount} orders · AOV ${FinancialCalculator.formatInrCompact(row.avgOrderValuePaise)}",
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = row.signalNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = FinancialCalculator.formatInrCompact(row.totalRevenuePaise),
                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                )
                StatusPill(text = row.segment.label, color = fg, container = bg)
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color, container: Color) {
    Surface(
        color = container,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun trendIconAndColor(trend: TrendDirection): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color> {
    val semantic = LocalVyaparColors.current
    return when (trend) {
        TrendDirection.GROWING -> Icons.AutoMirrored.Outlined.TrendingUp to semantic.profit
        TrendDirection.DECLINING -> Icons.AutoMirrored.Outlined.TrendingDown to semantic.loss
        TrendDirection.FLAT -> Icons.AutoMirrored.Outlined.TrendingFlat to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun formatQty(millis: Long): String {
    val whole = millis / 1000.0
    return if (whole == whole.toLong().toDouble()) "${whole.toLong()}" else String.format(Locale.US, "%.1f", whole)
}

private fun formatShortDate(millis: Long): String =
    SimpleDateFormat("dd MMM yy", Locale.US).format(Date(millis))
