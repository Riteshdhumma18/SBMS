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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.analytics.BusinessHealthScoreResult
import com.example.domain.analytics.ForecastSeriesPoint
import com.example.domain.analytics.PredictiveCustomerSegment
import com.example.domain.analytics.SegmentContribution
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import java.util.Locale

@Composable
fun BusinessHealthGaugeCard(
    health: BusinessHealthScoreResult,
    modifier: Modifier = Modifier
) {
    val semantic = LocalVyaparColors.current
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val accentColor = when {
        health.overallScore >= 70 -> semantic.profit
        health.overallScore >= 50 -> semantic.warning
        else -> semantic.loss
    }
    val containerColor = when {
        health.overallScore >= 70 -> semantic.profitContainer
        health.overallScore >= 50 -> semantic.warningContainer
        else -> semantic.lossContainer
    }

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_business_health_gauge")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(124.dp)) {
                    val strokeWidth = 14.dp.toPx()
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                    val startAngle = 140f
                    val sweepTotal = 260f

                    drawArc(
                        color = trackColor,
                        startAngle = startAngle,
                        sweepAngle = sweepTotal,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    val progressSweep = (health.overallScore.coerceIn(0, 100) / 100f) * sweepTotal
                    if (progressSweep > 0f) {
                        drawArc(
                            color = accentColor,
                            startAngle = startAngle,
                            sweepAngle = progressSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${health.overallScore}",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.headlineMedium),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "/ 100",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Business Health",
                    style = MaterialTheme.typography.titleMedium
                )
                Surface(
                    color = containerColor,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = health.gradeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "${health.pillars.count { it.hasData }} of ${health.pillars.size} pillars active",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = health.historicalPeriodLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            health.pillars.forEach { pillar ->
                val barColor = when {
                    !pillar.hasData -> MaterialTheme.colorScheme.outlineVariant
                    pillar.score >= 70 -> semantic.profit
                    pillar.score >= 50 -> semantic.warning
                    else -> semantic.loss
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${pillar.name} (${pillar.weightPercent}%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (pillar.hasData) "${pillar.score}/100 · ${pillar.metricValueText}" else "No data",
                            style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                            color = if (pillar.hasData) barColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { if (pillar.hasData) (pillar.score / 100f).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = barColor,
                        trackColor = trackColor
                    )
                }
            }
        }
    }
}

@Composable
fun SalesForecastBandChartCard(
    series: List<ForecastSeriesPoint>,
    modifier: Modifier = Modifier
) {
    if (series.isEmpty()) return

    val primary = MaterialTheme.colorScheme.primary
    val forecastColor = MaterialTheme.colorScheme.tertiary
    val bandFill = forecastColor.copy(alpha = 0.18f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val maxVal = series.maxOf { maxOf(it.valuePaise, it.upperBoundPaise) }.coerceAtLeast(1L).toFloat()

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_sales_forecast_band")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Monthly Trend & 80% Forecast Band", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Solid: historical actuals · Shaded: uncertainty range",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChartLegendDot(color = primary, label = "Actual")
            ChartLegendDot(color = forecastColor, label = "Projected*")
            ChartLegendDot(color = bandFill.copy(alpha = 0.45f), label = "80% Interval")
        }

        Spacer(modifier = Modifier.height(12.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
        ) {
            val padTop = 12.dp.toPx()
            val padBottom = 10.dp.toPx()
            val padH = 12.dp.toPx()
            val chartW = (size.width - padH * 2f).coerceAtLeast(1f)
            val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

            // 3 horizontal grid lines
            for (g in 0..2) {
                val y = padTop + chartH * (g / 2f)
                drawLine(
                    color = gridColor,
                    start = Offset(padH, y),
                    end = Offset(size.width - padH, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            fun xAt(index: Int): Float = if (series.size == 1) {
                padH + chartW / 2f
            } else {
                padH + (chartW * index.toFloat()) / (series.size - 1).toFloat()
            }

            fun yAt(paise: Long): Float =
                padTop + chartH * (1f - (paise.coerceAtLeast(0L).toFloat() / maxVal))

            // Draw shaded 80% CI polygon spanning from last actual through forecast points
            val firstForecastIdx = series.indexOfFirst { it.isForecast }
            if (firstForecastIdx >= 0) {
                val bandStartIdx = (firstForecastIdx - 1).coerceAtLeast(0)
                val bandPoints = series.subList(bandStartIdx, series.size)
                if (bandPoints.size >= 2) {
                    val bandPath = Path().apply {
                        bandPoints.forEachIndexed { offsetIdx, pt ->
                            val x = xAt(bandStartIdx + offsetIdx)
                            val y = yAt(pt.upperBoundPaise)
                            if (offsetIdx == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        for (offsetIdx in bandPoints.indices.reversed()) {
                            val pt = bandPoints[offsetIdx]
                            lineTo(xAt(bandStartIdx + offsetIdx), yAt(pt.lowerBoundPaise))
                        }
                        close()
                    }
                    drawPath(path = bandPath, color = bandFill)
                }
            }

            // Connect points (solid for historical, dashed into forecast)
            for (i in 0 until series.size - 1) {
                val a = series[i]
                val b = series[i + 1]
                val isProjSeg = b.isForecast
                drawLine(
                    color = if (isProjSeg) forecastColor else primary,
                    start = Offset(xAt(i), yAt(a.valuePaise)),
                    end = Offset(xAt(i + 1), yAt(b.valuePaise)),
                    strokeWidth = 2.5.dp.toPx(),
                    pathEffect = if (isProjSeg) dash else null,
                    cap = StrokeCap.Round
                )
            }

            // Data dots
            series.forEachIndexed { idx, pt ->
                val center = Offset(xAt(idx), yAt(pt.valuePaise))
                drawCircle(
                    color = if (pt.isForecast) forecastColor else primary,
                    radius = 4.5.dp.toPx(),
                    center = center
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val step = if (series.size > 6) 2 else 1
            series.forEachIndexed { idx, pt ->
                if (idx % step == 0 || idx == series.lastIndex) {
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pt.isForecast) forecastColor else muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SegmentContributionBarCard(
    contributions: List<SegmentContribution>,
    totalRevenuePaise: Long,
    modifier: Modifier = Modifier
) {
    if (contributions.isEmpty()) return

    val semantic = LocalVyaparColors.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    fun colorFor(seg: PredictiveCustomerSegment): Color = when (seg) {
        PredictiveCustomerSegment.HIGH_VALUE -> primary
        PredictiveCustomerSegment.REPEAT -> semantic.profit
        PredictiveCustomerSegment.BECOMING_INACTIVE -> semantic.warning
        PredictiveCustomerSegment.OCCASIONAL -> secondary
    }

    VyaparCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chart_segment_contribution")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Revenue by Segment", style = MaterialTheme.typography.titleMedium)
            Text(
                text = FinancialCalculator.formatInrCompact(totalRevenuePaise),
                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Proportional stacked horizontal bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(trackColor)
        ) {
            contributions.forEach { seg ->
                val weight = seg.sharePercent.toFloat().coerceAtLeast(1f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(14.dp)
                        .background(colorFor(seg.segment))
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            contributions.forEach { seg ->
                val col = colorFor(seg.segment)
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
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(col)
                        )
                        Text(
                            text = "${seg.segment.label} (${seg.customerCount})",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${FinancialCalculator.formatInrCompact(seg.revenuePaise)} · ${String.format(Locale.US, "%.1f%%", seg.sharePercent)}",
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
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
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
