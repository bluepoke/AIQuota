package eu.schicht8.aiquota.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.schicht8.aiquota.core.Strings
import eu.schicht8.aiquota.core.UsageHistoryRecord
import eu.schicht8.aiquota.core.UsagePalette
import eu.schicht8.aiquota.core.UsageSnapshot
import eu.schicht8.aiquota.core.WeekBar
import eu.schicht8.aiquota.core.WeekBars
import eu.schicht8.aiquota.render.UsageBarPainter
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

private val CHART_RANGE: Duration = Duration.ofDays(7)

/** The chart is drawn once there are this many samples in range, spanning [MIN_CHART_DATA]. */
private const val MIN_CHART_POINTS = 2
private val MIN_CHART_DATA: Duration = Duration.ofHours(1)

/** The samples [WeekChart] draws: those of the last 7 days. */
private fun chartPoints(history: List<UsageHistoryRecord>, now: Instant): List<UsageHistoryRecord> {
    val rangeStart = now.minus(CHART_RANGE)
    return history.filter { it.time >= rangeStart && it.time <= now }
}

private fun span(points: List<UsageHistoryRecord>): Duration =
    if (points.size < 2) Duration.ZERO else Duration.between(points.first().time, points.last().time)

/** Whether [WeekChart] has enough history to draw - otherwise it's still collecting data. */
fun weekChartHasData(history: List<UsageHistoryRecord>, now: Instant): Boolean {
    val points = chartPoints(history, now)
    return points.size >= MIN_CHART_POINTS && span(points) >= MIN_CHART_DATA
}

private val PlotHeight = 150.dp
private val BarGap = 10.dp

/**
 * The "Last 7 days" card's content (REDESIGN.md 3.2): one bar per day with the week's
 * cumulative usage at its end - past days dimmed, today in its level's colour - and, when the
 * week's forecast rises above today's value, one more bar at the reset, hatched from today's
 * value up to the projected one. A dashed line for the even pace, day labels below, a legend.
 * Tapping a bar shows its value in the header's corner.
 */
@Composable
fun WeekChart(
    history: List<UsageHistoryRecord>,
    snapshot: UsageSnapshot,
    projectedPercent: Double?,
    now: Instant,
    strings: Strings,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val zone = ZoneId.systemDefault()
    val points = chartPoints(history, now)
    val enoughData = weekChartHasData(history, now)
    val bars = WeekBars.build(points, snapshot, projectedPercent, now, zone)
    var selected by remember(bars) { mutableStateOf<Int?>(null) }

    fun label(bar: WeekBar) = when {
        bar.isToday -> strings.today
        else -> strings.weekdayShort(bar.date.atStartOfDay(zone))
    }
    fun valueText(bar: WeekBar): String? {
        val time = bar.time ?: return null
        return if (bar.isForecast) strings.chartForecastPoint(time, bar.projectedPercent ?: 0.0)
        else strings.chartPoint(time, bar.percent ?: return null)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(strings.historyTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = t.text)
            if (enoughData) {
                Text(
                    selected?.let { bars.getOrNull(it) }?.let(::valueText) ?: strings.historySubtitle,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                )
            }
        }
        if (!enoughData) {
            CollectingData(points, now, strings)
            return@Column
        }

        val description = strings.historyTitle + ": " + bars.joinToString(", ") { bar ->
            val value = (if (bar.isForecast) bar.projectedPercent else bar.percent)?.roundToInt()?.let { "$it %" } ?: "–"
            (if (bar.isForecast) "${strings.legendForecast} " else "") + "${label(bar)} $value"
        }
        fun indexAt(x: Float, width: Float) = ((x / width) * bars.size).toInt().coerceIn(0, bars.lastIndex)
        Canvas(
            Modifier.fillMaxWidth().height(PlotHeight)
                .semantics { contentDescription = description }
                .pointerInput(bars) { detectTapGestures { selected = indexAt(it.x, size.width.toFloat()) } }
                .pointerInput(bars) {
                    detectHorizontalDragGestures { change, _ -> selected = indexAt(change.position.x, size.width.toFloat()) }
                },
        ) {
            val gap = BarGap.toPx()
            val barWidth = (size.width - gap * (bars.size - 1)) / bars.size
            fun left(i: Int) = i * (barWidth + gap)
            fun y(percent: Double) = size.height - (percent.coerceIn(0.0, 100.0) / 100.0).toFloat() * size.height

            bars.forEachIndexed { i, bar -> drawBar(bar, left(i), barWidth, ::y, colors, selected == i) }

            // Baseline
            drawLine(t.track, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx())

            // Even pace: through the bars' centres, broken where a window starts anew.
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            for (i in 1 until bars.size) {
                val a = bars[i - 1].pacePercent ?: continue
                val b = bars[i].pacePercent ?: continue
                if (b < a) continue
                drawLine(
                    t.textMuted, Offset(left(i - 1) + barWidth / 2, y(a)), Offset(left(i) + barWidth / 2, y(b)),
                    1.2.dp.toPx(), pathEffect = dash,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(BarGap)) {
            bars.forEach { bar ->
                Text(
                    label(bar),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = if (bar.isToday) t.text else t.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Legend(strings, Color(colors.usage.forPercent(snapshot.weeklyPercent)), t.textMuted, t.textSecondary)
    }
}

/** A day's bar: rounded 8dp on top, 3dp at the bottom. The forecast bar: today's value filled,
 * then hatched up to the projected value in the projected value's colour. The tapped bar gets
 * an outline. */
private fun DrawScope.drawBar(bar: WeekBar, left: Float, width: Float, y: (Double) -> Float, colors: AiQuotaColors, selected: Boolean) {
    val t = colors.tokens
    val top = 8.dp.toPx()
    val bottom = 3.dp.toPx()
    val percent = bar.percent ?: return
    val level = Color(colors.usage.forPercent(percent.roundToInt()))
    fun shape(from: Double, to: Double, topRadius: Float) = Path().apply {
        val upper = minOf(y(to), size.height - top - bottom)
        addRoundRect(
            RoundRect(
                left, upper, left + width, y(from),
                topLeftCornerRadius = CornerRadius(topRadius), topRightCornerRadius = CornerRadius(topRadius),
                bottomLeftCornerRadius = CornerRadius(bottom), bottomRightCornerRadius = CornerRadius(bottom),
            ),
        )
    }

    val projected = bar.projectedPercent
    if (projected != null) {
        val outer = shape(0.0, projected, top)
        clipPath(outer) {
            drawIntoCanvas { canvas ->
                val projectedLevel = colors.usage.forPercent(Math.rint(projected.coerceIn(0.0, 100.0)).toInt()).toInt()
                UsageBarPainter.drawStripes(canvas.nativeCanvas, Paint(Paint.ANTI_ALIAS_FLAG), left, left + width, 0f, size.height, projectedLevel, density)
            }
        }
        if (percent > 0) drawPath(shape(0.0, percent, bottom), level)
        if (selected) drawPath(outer, t.text, style = Stroke(1.5.dp.toPx()))
        return
    }
    val color = when {
        bar.isToday -> level
        percent <= UsagePalette.MEDIUM_THRESHOLD -> colors.chartPastDay
        else -> lerp(level, t.surface, 0.45f)
    }
    val path = shape(0.0, percent, top)
    drawPath(path, color)
    if (selected) drawPath(path, t.text, style = Stroke(1.5.dp.toPx()))
}

/** Usage ■ · Forecast ▨ · Even pace ┄. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(strings: Strings, usage: Color, pace: Color, text: Color) {
    val style = MaterialTheme.typography.bodySmall
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(usage))
            Text(strings.legendUsage, style = style, color = text)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HatchSwatch(usage, width = 10.dp, height = 10.dp, radius = 3.dp)
            Text(strings.legendForecast, style = style, color = text)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(Modifier.size(14.dp, 10.dp)) {
                drawLine(
                    pace, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())),
                )
            }
            Text(strings.legendPace, style = style, color = text)
        }
    }
}

/** Heights of [CollectingData]'s placeholder bars, as fractions of the plot. */
private val PlaceholderHeights = listOf(0.18f, 0.30f, 0.42f, 0.55f, 0.68f, 0.80f, 0.92f)

/**
 * Not enough history yet (REDESIGN.md 5): seven dashed outline bars, pulsing; "Collecting
 * data…" with how far it is - data points, or once there are enough, the time they span - and
 * a progress bar; what the chart needs and about how long that takes.
 */
@Composable
private fun CollectingData(points: List<UsageHistoryRecord>, now: Instant, strings: Strings) {
    val t = LocalAiQuotaColors.current.tokens
    val pulse = rememberPulse()
    Canvas(Modifier.fillMaxWidth().height(110.dp).pulsing(pulse)) {
        val gap = BarGap.toPx()
        val width = (size.width - gap * (PlaceholderHeights.size - 1)) / PlaceholderHeights.size
        val stroke = 1.5.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
        PlaceholderHeights.forEachIndexed { i, fraction ->
            val left = i * (width + gap) + stroke / 2
            val right = left + width - stroke
            val top = size.height * (1 - fraction) + stroke / 2
            val r = 8.dp.toPx()
            // Open at the bottom, where the baseline is.
            val outline = Path().apply {
                moveTo(left, size.height)
                lineTo(left, top + r)
                quadraticTo(left, top, left + r, top)
                lineTo(right - r, top)
                quadraticTo(right, top, right, top + r)
                lineTo(right, size.height)
            }
            drawPath(outline, t.outline, style = Stroke(stroke, pathEffect = dash))
        }
        drawLine(t.track, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx())
    }

    val pointsDone = points.size >= MIN_CHART_POINTS
    val span = span(points)
    val progress = if (pointsDone) {
        (span.toMillis().toFloat() / MIN_CHART_DATA.toMillis()).coerceIn(0f, 1f)
    } else {
        points.size.toFloat() / MIN_CHART_POINTS
    }
    val label = if (pointsDone) strings.collectingSpan(span, MIN_CHART_DATA) else strings.collectingProgress(points.size, MIN_CHART_POINTS)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(strings.collectingTitle, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = t.text)
            Text(label, style = AiQuotaText.number.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = t.textSecondary)
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = t.accent,
            trackColor = t.track,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
    // The span is measured from the oldest sample in range, and new ones keep coming - so it's
    // reached at oldest + MIN_CHART_DATA.
    val remaining = points.firstOrNull()?.let { Duration.between(now, it.time.plus(MIN_CHART_DATA)) } ?: MIN_CHART_DATA
    Text(
        strings.collectingDataHint(MIN_CHART_POINTS, MIN_CHART_DATA, remaining),
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
        color = t.textSecondary,
    )
}
