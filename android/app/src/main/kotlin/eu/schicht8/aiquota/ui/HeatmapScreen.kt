package eu.schicht8.aiquota.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.schicht8.aiquota.core.DailyUsageRecord
import eu.schicht8.aiquota.core.HeatmapDay
import eu.schicht8.aiquota.core.HeatmapMonth
import eu.schicht8.aiquota.core.HeatmapYear
import eu.schicht8.aiquota.core.Strings
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil

private val MonthGap = 14.dp
private val MonthRowGap = 16.dp
private val DayGap = 2.dp
private val MaxDay = 12.dp

/**
 * The yearly heatmap (#17, REDESIGN.md 3.3) of one account: three figures, the current month
 * and the 11 before it as small calendars (weeks from Monday), and the selected day's values.
 * The days are those recorded on this device; tapping a month picks its nearest day.
 */
@Composable
fun HeatmapScreen(app: AppContext, accountKey: String) {
    val viewModel = app.viewModel
    val strings = app.strings
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val state = accounts.firstOrNull { it.account.key == accountKey }
    if (state == null) {
        LaunchedEffect(Unit) { viewModel.back() }
        return
    }
    val days by produceState<List<DailyUsageRecord>?>(null, accountKey, state.snapshot?.fetchedAt) {
        value = viewModel.dailyUsage(accountKey)
    }
    val today = app.now.atZone(ZoneId.systemDefault()).toLocalDate()
    val year = remember(days, today) { HeatmapYear.build(days.orEmpty(), today) }
    var selectedDay by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedDay?.let(LocalDate::parse)?.takeIf { it >= year.first && it <= today } ?: today
    val t = LocalAiQuotaColors.current.tokens

    Scaffold(
        containerColor = t.background,
        topBar = { ScreenTopBar(strings.heatmapTitle, strings.heatmapSubtitle(strings.accountName(state.account)), strings, { viewModel.back() }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = AiQuotaSpacing.screen, end = AiQuotaSpacing.screen, top = 8.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AiQuotaSpacing.cardGap),
        ) {
            val width = Modifier.fillMaxWidth().widthIn(max = 640.dp)
            Figures(year, strings, width)
            DetailsCard(width, padding = PaddingValues(16.dp), spacing = 14.dp) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        strings.heatmapYears(year.first.year, today.year),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        color = t.text,
                    )
                    Text(strings.heatmapWeeksStartMonday, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = t.textSecondary)
                }
                // Loaded and no usage yet: outlines, today marked, and that it fills from today.
                val empty = days != null && year.activeDays == 0
                MonthGrid(year, today, selected, strings, empty) { selectedDay = it.toString() }
                if (empty) {
                    Text(strings.heatmapNoUsageYetText, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp), color = t.textSecondary)
                }
            }
            SelectedDay(year, selected, today, strings, width)
            Legend(strings, width)
            Text(
                strings.heatmapExplanation,
                width.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = t.textSecondary,
            )
        }
    }
}

/** Active days · busiest week · average active day, as three tiles. */
@Composable
private fun Figures(year: HeatmapYear, strings: Strings, modifier: Modifier) {
    val busiest = year.busiestWeekPoints
    val busiestStart = year.busiestWeekStart
    val average = year.averageActiveDay
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        FigureTile(strings.heatmapActiveDays, year.activeDays.toString(), strings.heatmapOfDays(year.totalDays), tile)
        FigureTile(
            strings.heatmapBusiestWeek,
            busiest?.let(strings::heatmapPercent) ?: "–",
            busiestStart?.let(strings::heatmapWeekRange),
            tile,
        )
        FigureTile(strings.heatmapAvgDay, average?.let(strings::heatmapPercent) ?: "–", strings.heatmapOfWeek, tile)
    }
}

@Composable
private fun FigureTile(label: String, value: String, caption: String?, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    val small = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp)
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(t.surface).border(BorderStroke(1.dp, t.surfaceBorder), RoundedCornerShape(18.dp))
            .padding(12.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = small, color = t.textSecondary)
        Text(value, style = AiQuotaText.number.copy(fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold), color = t.text)
        caption?.let { Text(it, style = small, color = t.textSecondary) }
    }
}

/** The 12 month blocks in 3 columns; the days shrink below 12dp only where the screen is too
 * narrow for that. */
@Composable
private fun MonthGrid(year: HeatmapYear, today: LocalDate, selected: LocalDate, strings: Strings, empty: Boolean, onSelect: (LocalDate) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val block = (maxWidth - MonthGap * 2) / 3
        val cell = minOf(MaxDay, (block - DayGap * 6) / 7)
        Column(verticalArrangement = Arrangement.spacedBy(MonthRowGap)) {
            year.months.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(MonthGap)) {
                    row.forEach { month ->
                        MonthBlock(month, cell, today, selected, strings, empty, onSelect, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** A month's name and its days in 7 columns, Monday first. A tap anywhere on the block picks
 * the nearest day up to today, so the hit area isn't limited to the small squares. */
@Composable
private fun MonthBlock(
    month: HeatmapMonth,
    cell: Dp,
    today: LocalDate,
    selected: LocalDate,
    strings: Strings,
    empty: Boolean,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val current = month.year == today.year && month.month == today.monthValue
    val rows = ceil((month.leadingBlanks + month.days.size) / 7.0).toInt()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            strings.monthName(month.month),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = if (current) t.text else t.textSecondary,
        )
        Canvas(
            Modifier.size(cell * 7 + DayGap * 6, cell * rows + DayGap * (rows - 1))
                .semantics { contentDescription = "${strings.monthName(month.month)} ${month.year}" }
                .pointerInput(month, cell) {
                    detectTapGestures { tap ->
                        val pitch = (cell + DayGap).toPx()
                        val half = cell.toPx() / 2
                        month.days.withIndex()
                            .filter { !it.value.future }
                            .minByOrNull { (i, _) ->
                                val index = month.leadingBlanks + i
                                val dx = tap.x - ((index % 7) * pitch + half)
                                val dy = tap.y - ((index / 7) * pitch + half)
                                dx * dx + dy * dy
                            }
                            ?.let { onSelect(it.value.date) }
                    }
                },
        ) {
            val size = cell.toPx()
            val pitch = (cell + DayGap).toPx()
            month.days.forEachIndexed { i, day ->
                val index = month.leadingBlanks + i
                drawDay(
                    Offset((index % 7) * pitch, (index / 7) * pitch), size, day, colors,
                    isSelected = day.date == selected, emptyToday = if (empty) today else null,
                )
            }
        }
    }
}

/** A day's square: its level's colour; an outline without data; a faint outline in the future;
 * a 2dp ring around the selected one. [emptyToday]: the heatmap has no usage yet - past days
 * are `skeleton` outlines and this day is filled with level 1, outlined in the low colour. */
private fun DrawScope.drawDay(topLeft: Offset, size: Float, day: HeatmapDay, colors: AiQuotaColors, isSelected: Boolean, emptyToday: LocalDate?) {
    val t = colors.tokens
    val radius = CornerRadius(3.dp.toPx())
    val level = day.level
    val stroke = 1.dp.toPx()
    when {
        day.future -> drawOutline(topLeft, size, t.surfaceBorder, stroke, radius)
        emptyToday != null && day.date == emptyToday -> {
            drawRoundRect(colors.heatmapLevel(1), topLeft, Size(size, size), radius)
            drawOutline(topLeft, size, Color(colors.usage.low), stroke, radius)
        }
        emptyToday != null -> drawOutline(topLeft, size, t.skeleton, stroke, radius)
        level == null -> drawOutline(topLeft, size, colors.heatmapNoData, stroke, radius)
        else -> drawRoundRect(colors.heatmapLevel(level), topLeft, Size(size, size), radius)
    }
    if (isSelected) {
        val ring = 2.dp.toPx()
        drawRoundRect(
            t.text, topLeft - Offset(ring / 2, ring / 2), Size(size + ring, size + ring),
            CornerRadius(radius.x + ring / 2), style = Stroke(ring),
        )
    }
}

private fun DrawScope.drawOutline(topLeft: Offset, size: Float, color: Color, stroke: Float, radius: CornerRadius) {
    drawRoundRect(color, topLeft + Offset(stroke / 2, stroke / 2), Size(size - stroke, size - stroke), radius, style = Stroke(stroke))
}

/** The selected day: its date, then its share of the week, session peak and active hours - or
 * that there's no data. Announced when it changes. */
@Composable
private fun SelectedDay(year: HeatmapYear, date: LocalDate, today: LocalDate, strings: Strings, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    val record = year.months.asSequence().flatMap { it.days }.firstOrNull { it.date == date }?.day
    DetailsCard(modifier.semantics { liveRegion = LiveRegionMode.Polite }, padding = PaddingValues(16.dp)) {
        Text(strings.heatmapSelectedDate(date, date == today), style = MaterialTheme.typography.titleSmall, color = t.text)
        if (record != null) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                DayValue(strings.heatmapPercent(record.weekPoints), strings.heatmapOfWeek, tile)
                DayValue(strings.heatmapPercent(record.sessionPeak), strings.heatmapSessionPeak, tile)
                DayValue("${record.activeHours} h", strings.heatmapActiveHours, tile)
            }
        } else {
            Text(strings.heatmapNoDataDay, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = t.textSecondary)
        }
        Text(strings.heatmapTapHint, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
    }
}

@Composable
private fun DayValue(value: String, label: String, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(t.surfaceTile).padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = AiQuotaText.number.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold), color = t.text)
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = t.textSecondary)
    }
}

/** "□ No data   Less ■■■■■ More". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(strings: Strings, modifier: Modifier) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val small = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp)
    FlowRow(
        modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(12.dp)) { drawOutline(Offset.Zero, size.width, colors.heatmapNoData, 1.dp.toPx(), CornerRadius(3.dp.toPx())) }
        Text(strings.heatmapNoData, Modifier.padding(end = 10.dp), style = small, color = t.textSecondary)
        Text(strings.heatmapLess, style = small, color = t.textSecondary)
        for (level in 0..4) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(colors.heatmapLevel(level)))
        }
        Text(strings.heatmapMore, style = small, color = t.textSecondary)
    }
}
