package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.accounting.ChartBarPoint
import com.example.domain.accounting.ExpenseCategorySlice
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.accounting.ProfitTrendPoint
import com.example.domain.accounting.TopSellingProductStat
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@Composable
fun DailySalesBarChart(
    points: List<ChartBarPoint>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val total = points.sumOf { it.valuePaise }
    BarChartCard(
        title = "Daily Sales",
        headline = FinancialCalculator.formatInrCompact(total),
        subtitle = "Net taxable sales across ${points.size} days",
        points = points,
        barColor = MaterialTheme.colorScheme.primary,
        emptyText = "No sales recorded in this period.",
        onClick = onClick,
        modifier = modifier.testTag("chart_daily_sales")
    )
}

@Composable
fun MonthlyRevenueBarChart(
    points: List<ChartBarPoint>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    val total = points.sumOf { it.valuePaise }
    BarChartCard(
        title = "Monthly Revenue (6M)",
        headline = FinancialCalculator.formatInrCompact(total),
        subtitle = "Trailing 6-month taxable turnover",
        points = points,
        barColor = semantic.profit,
        emptyText = "Record tax invoices or POS bills to build monthly revenue trends.",
        onClick = onClick,
        modifier = modifier.testTag("chart_monthly_revenue")
    )
}

@Composable
private fun BarChartCard(
    title: String,
    headline: String,
    subtitle: String,
    points: List<ChartBarPoint>,
    barColor: Color,
    emptyText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    VyaparCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor
                )
            }
            Text(
                text = headline,
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                color = barColor
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        val maxVal = points.maxOfOrNull { it.valuePaise } ?: 0L
        if (points.isEmpty() || maxVal <= 0L) {
            ChartEmptyPlaceholder(message = emptyText)
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
            ) {
                val steps = 3
                for (i in 0..steps) {
                    val y = size.height * (i.toFloat() / steps.toFloat())
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val slotWidth = size.width / points.size.toFloat()
                val barWidth = (slotWidth * 0.52f).coerceIn(10f, 38.dp.toPx())
                val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                points.forEachIndexed { index, point ->
                    val ratio = (point.valuePaise.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                    val barHeight = if (point.valuePaise > 0L) {
                        max(ratio * (size.height - 6.dp.toPx()), 4.dp.toPx())
                    } else 0f
                    val x = index * slotWidth + (slotWidth - barWidth) / 2f
                    val y = size.height - barHeight
                    if (barHeight > 0f) {
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, y),
                            size = Size(barWidth, barHeight),
                            cornerRadius = corner
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val step = if (points.size > 7) 2 else 1
                points.forEachIndexed { index, point ->
                    val showLabel = index % step == 0 || index == points.lastIndex
                    Text(
                        text = if (showLabel) point.label else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun ProfitTrendLineChart(
    points: List<ProfitTrendPoint>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    val revenueColor = MaterialTheme.colorScheme.primary
    val profitColor = semantic.profit
    val lossColor = semantic.loss
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    val netTotal = points.sumOf { it.netProfitPaise }

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_profit_trend"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Profit Trend (7 Days)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Revenue vs deterministic net profit",
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor
                )
            }
            Text(
                text = FinancialCalculator.formatInrCompact(netTotal),
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                color = if (netTotal >= 0L) profitColor else lossColor
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(color = revenueColor, label = "Revenue")
            LegendDot(color = profitColor, label = "Net Profit")
        }

        Spacer(modifier = Modifier.height(12.dp))

        val hasData = points.any { it.revenuePaise != 0L || it.netProfitPaise != 0L }
        if (points.size < 2 || !hasData) {
            ChartEmptyPlaceholder("Insufficient transactions to plot a 7-day profit trend.")
        } else {
            val allValues = points.flatMap { listOf(it.revenuePaise, it.netProfitPaise, 0L) }
            val maxVal = allValues.maxOrNull() ?: 1L
            val minVal = allValues.minOrNull() ?: 0L
            val span = (maxVal - minVal).coerceAtLeast(1L).toFloat()

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                fun yFor(value: Long): Float {
                    val ratio = (value - minVal).toFloat() / span
                    return size.height - 8.dp.toPx() - ratio * (size.height - 16.dp.toPx())
                }

                // Zero baseline
                val zeroY = yFor(0L)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, zeroY),
                    end = Offset(size.width, zeroY),
                    strokeWidth = 1.5.dp.toPx()
                )

                val stepX = size.width / (points.size - 1).coerceAtLeast(1)
                val revPath = Path()
                val profitPath = Path()

                points.forEachIndexed { idx, pt ->
                    val x = idx * stepX
                    val ry = yFor(pt.revenuePaise)
                    val py = yFor(pt.netProfitPaise)
                    if (idx == 0) {
                        revPath.moveTo(x, ry)
                        profitPath.moveTo(x, py)
                    } else {
                        revPath.lineTo(x, ry)
                        profitPath.lineTo(x, py)
                    }
                }

                drawPath(
                    path = revPath,
                    color = revenueColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path = profitPath,
                    color = profitColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                points.forEachIndexed { idx, pt ->
                    val x = idx * stepX
                    drawCircle(
                        color = revenueColor,
                        radius = 3.5.dp.toPx(),
                        center = Offset(x, yFor(pt.revenuePaise))
                    )
                    drawCircle(
                        color = if (pt.netProfitPaise >= 0L) profitColor else lossColor,
                        radius = 4.dp.toPx(),
                        center = Offset(x, yFor(pt.netProfitPaise))
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEach { pt ->
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor
                    )
                }
            }
        }
    }
}

@Composable
fun ExpenseDonutChart(
    slices: List<ExpenseCategorySlice>,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        semantic.warning,
        semantic.profit,
        semantic.loss,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary
    )
    val totalExpenses = slices.sumOf { it.amountPaise }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_expense_breakdown"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Expense Breakdown", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Category allocation for selected range",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = FinancialCalculator.formatInrCompact(totalExpenses),
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                color = semantic.warning
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (slices.isEmpty() || totalExpenses <= 0L) {
            ChartEmptyPlaceholder("No operating expenses logged in the selected date window.")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier.size(116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(116.dp)) {
                        val stroke = 18.dp.toPx()
                        val diameter = min(size.width, size.height) - stroke
                        val topLeft = Offset(stroke / 2f, stroke / 2f)
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                            style = Stroke(width = stroke)
                        )
                        var startAngle = -90f
                        slices.forEachIndexed { idx, slice ->
                            val sweep = (slice.sharePercent / 100f) * 360f
                            if (sweep > 0.5f) {
                                drawArc(
                                    color = palette[idx % palette.size],
                                    startAngle = startAngle,
                                    sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = Size(diameter, diameter),
                                    style = Stroke(width = stroke, cap = StrokeCap.Butt)
                                )
                            }
                            startAngle += sweep
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${slices.size}",
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium)
                        )
                        Text(
                            text = "Categories",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    slices.take(5).forEachIndexed { idx, slice ->
                        val color = palette[idx % palette.size]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = slice.category.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${slice.sharePercent.toInt()}% • ${FinancialCalculator.formatInrCompact(slice.amountPaise)}",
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

@Composable
fun TopSellingProductsCard(
    products: List<TopSellingProductStat>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_top_selling_products"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Top-Selling Products", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Ranked by net taxable product revenue",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Inventory",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (products.isEmpty()) {
            ChartEmptyPlaceholder("Itemized sales from POS & Tax Invoices will appear here.")
        } else {
            val maxRev = products.maxOf { it.revenuePaise }.coerceAtLeast(1L)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                products.forEachIndexed { idx, stat ->
                    val ratio = (stat.revenuePaise.toFloat() / maxRev.toFloat()).coerceIn(0f, 1f)
                    val qtyFormatted = if (stat.quantityMillis % 1000L == 0L) {
                        "${stat.quantityMillis / 1000L} units"
                    } else {
                        String.format(Locale.US, "%.2f units", stat.quantityMillis / 1000.0)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${stat.productName}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$qtyFormatted • ${FinancialCalculator.formatInrCompact(stat.revenuePaise)}",
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.labelMedium),
                                color = semantic.profit
                            )
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(MaterialTheme.shapes.extraSmall),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChartEmptyPlaceholder(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.small
            )
            .padding(horizontal = 16.dp, vertical = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
