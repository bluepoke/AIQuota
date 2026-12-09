package eu.schicht8.aiquota.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import eu.schicht8.aiquota.core.CardPalette
import eu.schicht8.aiquota.core.UsagePalette
import eu.schicht8.aiquota.core.UsageSection
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a usage bar (android/design/REDESIGN.md 4.1, 4.2): track, the forecast's projection as
 * diagonal stripes from the current value to the projected one, the fill in the level's colour
 * (with a notch above 80% in the greyscale palette), segment gaps, and the pace marker. An
 * outline-only track while no session has started.
 *
 * One drawing code for the app's cards (on a Compose canvas) and the home screen widgets (as a
 * bitmap, #20), sized by the caller in pixels for the screen's density, so it stays sharp.
 */
object UsageBarPainter {
    /** The bar in the Details widget. */
    const val BAR_HEIGHT_DP = 8f

    /** The bar in the overview's tiles and the compact widgets. */
    const val COMPACT_BAR_HEIGHT_DP = 6f

    /** Room above and below the bar for the pace marker, which sticks out by 3dp plus its outline. */
    const val MARKER_MARGIN_DP = 4.5f

    /** The whole height of a [BAR_HEIGHT_DP] bar, marker included. */
    const val HEIGHT_DP = BAR_HEIGHT_DP + 2 * MARKER_MARGIN_DP

    /** The whole height of a bar [barHeightDp] high, marker included. */
    fun heightDp(barHeightDp: Float) = barHeightDp + 2 * MARKER_MARGIN_DP

    /** The projection's stripes, measured across them: 2dp stripe, 3dp gap. */
    const val STRIPE_DP = 2f
    const val STRIPE_PERIOD_DP = 5f

    /** The segment gaps' width. */
    private const val SEGMENT_GAP_DP = 2f

    /**
     * Draws [section] [width] pixels wide at the top of [canvas]. [background]: the colour
     * behind the bar, for the gaps of the scale ticks and around the pace marker; null cuts
     * those out instead (transparent) - for a bitmap whose background isn't known, like a
     * widget's. [barHeightDp]: [BAR_HEIGHT_DP] or [COMPACT_BAR_HEIGHT_DP]; the canvas needs
     * [heightDp] of it.
     */
    fun draw(
        canvas: Canvas,
        section: UsageSection,
        width: Float,
        density: Float,
        card: CardPalette,
        usage: UsagePalette,
        background: Int?,
        barHeightDp: Float = BAR_HEIGHT_DP,
    ) {
        fun dp(value: Float) = value * density
        val height = dp(barHeightDp)
        val top = dp(MARKER_MARGIN_DP)
        val radius = height / 2f
        val clamped = section.percent.coerceIn(0, 100)
        val trackColor = (usage.track ?: card.track).toInt()
        val outlineColor = (usage.notStarted ?: card.track).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Track
        if (section.outlineOnly) {
            val inset = dp(0.75f)
            paint.stroke(outlineColor, dp(1.5f))
            canvas.drawRoundRect(RectF(inset, top + inset, width - inset, top + height - inset), radius - inset, radius - inset, paint)
        } else {
            paint.fill(trackColor)
            canvas.drawRoundRect(RectF(0f, top, width, top + height), radius, radius, paint)
            usage.trackOutline?.let { outline ->
                val inset = dp(0.5f)
                paint.stroke(outline.toInt(), dp(1f))
                canvas.drawRoundRect(RectF(inset, top + inset, width - inset, top + height - inset), radius - inset, radius - inset, paint)
            }
        }

        // Projection: from the current value to the projected one, in the projected value's
        // colour (20% now, 85% forecast: green fill, red stripes) - diagonal stripes with the track showing between them, the right end rounded
        // like the track. The fill covers its rounded start.
        val fillWidth = if (clamped > 0) min(max(width * clamped / 100f, height), width) else 0f
        val projected = section.projectedPercent
        if (projected != null && projected > clamped) {
            val level = projected.coerceIn(0.0, 100.0)
            val projectionWidth = min(max(width * (level / 100).toFloat(), height), width)
            val start = max(0f, fillWidth - radius)
            if (projectionWidth > fillWidth) {
                canvas.withClip(roundRectPath(0f, top, projectionWidth, height, radius)) {
                    canvas.clipRect(start, top, projectionWidth, top + height)
                    drawStripes(canvas, paint, start, projectionWidth, top, height, usage.forPercent(Math.rint(level).toInt()).toInt(), density)
                }
            }
        }

        // Fill
        if (clamped > 0) {
            paint.fill(usage.forPercent(clamped).toInt())
            canvas.drawRoundRect(RectF(0f, top, fillWidth, top + height), radius, radius, paint)
            if (usage.marksHighLevel && UsagePalette.isHigh(clamped)) {
                canvas.withClip(roundRectPath(0f, top, fillWidth, height, radius)) {
                    val notch = dp(2f)
                    val left = fillWidth - dp(4f) - notch
                    paint.fill(usage.highNotch.toInt())
                    canvas.drawRect(left, top, left + notch, top + height, paint)
                }
            }
        }

        // Segments: gaps in the background colour (on an outline there's nothing to cut a gap
        // into, so they take the outline's colour).
        if (section.sections >= 2) {
            when {
                section.outlineOnly -> paint.fill(outlineColor)
                background != null -> paint.fill(background)
                else -> paint.cut(255)
            }
            val tickWidth = max(1f, dp(SEGMENT_GAP_DP).roundToInt().toFloat())
            for (i in 1 until section.sections) {
                val x = (width * i / section.sections - tickWidth / 2f).roundToInt().toFloat()
                canvas.drawRect(x, top, x + tickWidth, top + height, paint)
            }
        }

        // Pace marker: where even usage over the window would be by now.
        section.paceFraction?.let { pace ->
            val x = width * pace.coerceIn(0.0, 1.0).toFloat()
            val core = dp(2f)
            val outline = dp(1.5f)
            val markerTop = top - dp(3f)
            val markerHeight = height + dp(6f)
            if (background != null) paint.fill(background) else paint.cut(255)
            canvas.drawRect(x - core / 2 - outline, markerTop - outline, x + core / 2 + outline, markerTop + markerHeight + outline, paint)
            paint.fill(card.text.toInt())
            canvas.drawRect(x - core / 2, markerTop, x + core / 2, markerTop + markerHeight, paint)
        }
    }

    /**
     * Diagonal stripes at -45° (rising to the right) in [color], [STRIPE_DP] wide every
     * [STRIPE_PERIOD_DP], measured across them, between [left] and [right]; the caller clips.
     * Shared with the rings, which draw the same pattern along their projection arc.
     */
    fun drawStripes(canvas: Canvas, paint: Paint, left: Float, right: Float, top: Float, height: Float, color: Int, density: Float) {
        paint.stroke(color, STRIPE_DP * density)
        // Measured across the stripes; along the bar a 45° stripe repeats every period * √2.
        val spacing = STRIPE_PERIOD_DP * density * SQRT_2
        // Anchored at x = 0, so a bar's stripes don't shift as its value changes.
        var x = floor((left - height) / spacing) * spacing
        while (x < right) {
            canvas.drawLine(x, top + height, x + height, top, paint)
            x += spacing
        }
    }

    private const val SQRT_2 = 1.4142135f

    /** The bar as a bitmap [widthPx] wide, its background cut out. [dimmed]: faded, for stale
     * values. */
    fun bitmap(
        section: UsageSection,
        widthPx: Int,
        density: Float,
        card: CardPalette,
        usage: UsagePalette,
        dimmed: Boolean,
        barHeightDp: Float = BAR_HEIGHT_DP,
    ): Bitmap {
        val bitmap = createBitmap(max(widthPx, 1), ceil(heightDp(barHeightDp) * density).toInt())
        val canvas = Canvas(bitmap)
        if (dimmed) canvas.saveLayerAlpha(null, DIMMED_ALPHA)
        draw(canvas, section, bitmap.width.toFloat(), density, card, usage, background = null, barHeightDp = barHeightDp)
        if (dimmed) canvas.restore()
        return bitmap
    }

    /** How much of stale values remains visible. */
    const val DIMMED_ALPHA = 100

    private fun roundRectPath(left: Float, top: Float, width: Float, height: Float, radius: Float) = Path().apply {
        addRoundRect(RectF(left, top, left + width, top + height), radius, radius, Path.Direction.CW)
    }
}

internal fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

internal fun Paint.fill(color: Int) {
    xfermode = null
    style = Paint.Style.FILL
    this.color = color
}

internal fun Paint.stroke(color: Int, width: Float) {
    xfermode = null
    style = Paint.Style.STROKE
    strokeWidth = width
    this.color = color
}

/** Erases what's below, to [alpha] - a gap that shows whatever is behind the bitmap. */
internal fun Paint.cut(alpha: Int) {
    style = Paint.Style.FILL
    color = withAlpha(0, alpha)
    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
}
