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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.accounting.ProfitAndLossStatement
import com.example.domain.accounting.ReportChartPoint
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import kotlin.math.abs
import kotlin.math.max

/**
 * Waterfall bridge chart illustrating the complete Profit & Loss calculation:
 * Gross Revenue → Sales Returns → Net Revenue → COGS → Gross Profit → OpEx → Net Profit.
 */
@Composable
fun ProfitWaterfallChartCard(
    pnl: ProfitAndLossStatement,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    data class Step(val label: String, val start: Long, val end: Long, val color: Color, val isTotal: Boolean)

    val steps = listOf(
        Step("Gross", 0L, pnl.grossRevenuePaise, primary, true),
        Step("Ret.", pnl.grossRevenuePaise, pnl.netRevenuePaise, semantic.warning, false),
        Step("Net Rev", 0L, pnl.netRevenuePaise, primary, true),
        Step("COGS", pnl.netRevenuePaise, pnl.grossProfitPaise, semantic.loss, false),
        Step("Gross P", 0L, pnl.grossProfitPaise, if (pnl.grossProfitPaise >= 0L) semantic.profit else semantic.loss, true),
        Step("OpEx", pnl.grossProfitPaise, pnl.operatingProfitPaise, semantic.warning, false),
        Step("Net P", 0L, pnl.netProfitPaise, if (pnl.netProfitPaise >= 0L) semantic.profit else semantic.loss, true)
    )

    val allVals = steps.flatMap { listOf(it.start, it.end, 0L) }
    val minVal = allVals.minOrNull() ?: 0L
    val maxVal = allVals.maxOrNull() ?: 1L
    val span = (maxVal - minVal).coerceAtLeast(1L).toFloat()

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_pnl_waterfall")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Profit & Loss Waterfall", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Gross Revenue to Net Profit (${pnl.basis.shortLabel})",
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor
                )
            }
            Text(
                text = FinancialCalculator.formatInrCompact(pnl.netProfitPaise),
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                color = if (pnl.netProfitPaise >= 0L) semantic.profit else semantic.loss
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChartLegendItem(primary, "Revenue")
            ChartLegendItem(semantic.profit, "Profit")
            ChartLegendItem(semantic.loss, "COGS")
            ChartLegendItem(semantic.warning, "Returns/OpEx")
        }

        Spacer(Modifier.height(12.dp))

        if (maxVal == 0L && minVal == 0L) {
            Text(
                text = "Record finalized sales, returns, or expenses in this period to plot the profit bridge.",
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
            ) {
                val topPad = 8.dp.toPx()
                val usableH = size.height - topPad * 2f
                fun yFor(v: Long): Float {
                    val ratio = (v - minVal).toFloat() / span
                    return topPad + usableH * (1f - ratio)
                }

                // Baseline grid + zero line
                for (i in 0..3) {
                    val y = topPad + usableH * (i / 3f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 0.8.dp.toPx())
                }
                val zeroY = yFor(0L)
                drawLine(mutedColor.copy(alpha = 0.5f), Offset(0f, zeroY), Offset(size.width, zeroY), 1.2.dp.toPx())

                val slotW = size.width / steps.size.toFloat()
                val barW = (slotW * 0.58f).coerceIn(12f, 34.dp.toPx())
                val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                steps.forEachIndexed { i, step ->
                    val x = i * slotW + (slotW - barW) / 2f
                    val yStart = yFor(step.start)
                    val yEnd = yFor(step.end)
                    val topY = minOf(yStart, yEnd)
                    val h = max(abs(yEnd - yStart), 3.dp.toPx())
                    drawRoundRect(
                        color = step.color,
                        topLeft = Offset(x, topY),
                        size = Size(barW, h),
                        cornerRadius = corner
                    )
                    if (i < steps.lastIndex) {
                        val nextX = (i + 1) * slotW + (slotW - barW) / 2f
                        drawLine(
                            color = mutedColor.copy(alpha = 0.4f),
                            start = Offset(x + barW, yEnd),
                            end = Offset(nextX, yEnd),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                steps.forEach { step ->
                    Text(
                        text = step.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

/**
 * Versatile single- or dual-series bar chart for all 13 financial reports.
 */
@Composable
fun ReportMetricBarChartCard(
    title: String,
    subtitle: String,
    points: List<ReportChartPoint>,
    primaryLabel: String = "Value",
    secondaryLabel: String = "",
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = semantic.profit
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val hasSecondary = secondaryLabel.isNotBlank()

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_report_metric")
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = mutedColor)

        if (hasSecondary) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ChartLegendItem(primaryColor, primaryLabel)
                ChartLegendItem(secondaryColor, secondaryLabel)
            }
        }

        Spacer(Modifier.height(12.dp))

        val maxVal = points.maxOfOrNull { max(abs(it.valuePaise), abs(it.secondaryValuePaise)) } ?: 0L
        if (points.isEmpty() || maxVal <= 0L) {
            Text(
                text = "No matching records in the selected period and filters yet.",
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
            ) {
                for (i in 0..3) {
                    val y = size.height * (i / 3f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 0.9.dp.toPx())
                }
                val slotW = size.width / points.size.toFloat()
                val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                points.forEachIndexed { idx, pt ->
                    if (hasSecondary) {
                        val barW = (slotW * 0.34f).coerceIn(6f, 22.dp.toPx())
                        val gap = 3.dp.toPx()
                        val groupStart = idx * slotW + (slotW - (barW * 2f + gap)) / 2f
                        val h1 = if (pt.valuePaise != 0L) max((abs(pt.valuePaise).toFloat() / maxVal) * (size.height - 6.dp.toPx()), 3.dp.toPx()) else 0f
                        val h2 = if (pt.secondaryValuePaise != 0L) max((abs(pt.secondaryValuePaise).toFloat() / maxVal) * (size.height - 6.dp.toPx()), 3.dp.toPx()) else 0f
                        if (h1 > 0f) {
                            drawRoundRect(
                                color = if (pt.valuePaise >= 0L) primaryColor else semantic.loss,
                                topLeft = Offset(groupStart, size.height - h1),
                                size = Size(barW, h1),
                                cornerRadius = corner
                            )
                        }
                        if (h2 > 0f) {
                            drawRoundRect(
                                color = secondaryColor,
                                topLeft = Offset(groupStart + barW + gap, size.height - h2),
                                size = Size(barW, h2),
                                cornerRadius = corner
                            )
                        }
                    } else {
                        val barW = (slotW * 0.52f).coerceIn(8f, 34.dp.toPx())
                        val h = if (pt.valuePaise != 0L) max((abs(pt.valuePaise).toFloat() / maxVal) * (size.height - 6.dp.toPx()), 3.dp.toPx()) else 0f
                        val x = idx * slotW + (slotW - barW) / 2f
                        if (h > 0f) {
                            drawRoundRect(
                                color = if (pt.valuePaise >= 0L) primaryColor else semantic.loss,
                                topLeft = Offset(x, size.height - h),
                                size = Size(barW, h),
                                cornerRadius = corner
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val step = if (points.size > 7) 2 else 1
                points.forEachIndexed { idx, pt ->
                    Text(
                        text = if (idx % step == 0 || idx == points.lastIndex) pt.label else "",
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
private fun ChartLegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
