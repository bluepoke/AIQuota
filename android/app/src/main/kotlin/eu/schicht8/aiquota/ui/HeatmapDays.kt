package eu.schicht8.aiquota.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** How a day's square is drawn, on the heatmap and in its preview. */
internal sealed interface HeatmapDayLook {
    /** The colour of the [level] (0-4); an outline without data (null). */
    data class Usage(val level: Int?) : HeatmapDayLook

    /** Not here yet: a faint outline. */
    data object Future : HeatmapDayLook

    /** The heatmap has no usage yet (REDESIGN.md 5): an outline in `skeleton` ... */
    data object Unused : HeatmapDayLook

    /** ... and today, where it starts: filled with level 1, outlined in the low colour. */
    data object UnusedToday : HeatmapDayLook

    companion object {
        /** A day up to today. [empty]: the heatmap has no usage yet. */
        fun of(level: Int?, isToday: Boolean, empty: Boolean): HeatmapDayLook = when {
            !empty -> Usage(level)
            isToday -> UnusedToday
            else -> Unused
        }
    }
}

/** A day's square, [size] pixels wide, at [topLeft]. */
internal fun DrawScope.drawHeatmapDay(look: HeatmapDayLook, topLeft: Offset, size: Float, radius: CornerRadius, colors: AiQuotaColors) {
    fun fill(level: Int) = drawRoundRect(colors.heatmapLevel(level), topLeft, Size(size, size), radius)
    fun outline(color: Color) {
        val stroke = 1.dp.toPx()
        drawRoundRect(color, topLeft + Offset(stroke / 2, stroke / 2), Size(size - stroke, size - stroke), radius, style = Stroke(stroke))
    }
    when (look) {
        is HeatmapDayLook.Usage -> look.level?.let(::fill) ?: outline(colors.heatmapNoData)
        HeatmapDayLook.Future -> outline(colors.tokens.surfaceBorder)
        HeatmapDayLook.Unused -> outline(colors.tokens.skeleton)
        HeatmapDayLook.UnusedToday -> {
            fill(1)
            outline(Color(colors.usage.low))
        }
    }
}
